package com.arlcraft.shop.service;

import com.arlcraft.core.api.ArlCoreProvider;
import com.arlcraft.core.network.ServerManager;
import com.arlcraft.shop.ArlShop;
import com.arlcraft.shop.economy.EconomyGateway;
import com.arlcraft.shop.model.CategoryDef;
import com.arlcraft.shop.model.ItemDef;
import com.arlcraft.shop.model.TxRecord;
import com.arlcraft.shop.model.TxStatus;
import com.arlcraft.shop.storage.ShopRepository;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Core shop logic: catalog visibility, price resolution, buy/sell orchestration,
 * stock, limits, transaction history access and crash recovery.
 *
 * Threading: Bukkit inventory access and messages run on the main thread.
 * ArlDatabase and ArlEconomy calls run on the IO executor only.
 * Transaction protocol (BUY): PENDING -> PAID -> COMPLETED, or FAILED / REFUNDED.
 * Transaction protocol (SELL): PENDING -> ITEMS_REMOVED -> COMPLETED, or FAILED.
 * Recovery is idempotent because every economy call uses a key derived from the transaction id.
 */
public final class ShopService {

    public record PendingBuy(String itemId, int amount, java.math.BigDecimal unitPrice, long total, long expiresAt) { }
    public record PendingSellHand(String itemId, int amount, java.math.BigDecimal unitPrice, long total, long expiresAt) { }
    public record SellEntry(int slot, String itemId, String itemTitle, String material, ItemStack stack, int amount, java.math.BigDecimal unitPrice, long total) { }
    public record SellAllPlan(List<SellEntry> entries, long total, int amount, long expiresAt) { }
    public record SellCheck(ItemDef item, String errorKey, String rank, int amount, java.math.BigDecimal unitPrice, long total) {
        public boolean ok() { return item != null && errorKey == null; }
    }

    private static final Set<String> STALE = Set.of(TxStatus.PENDING, TxStatus.PAID, TxStatus.ITEMS_REMOVED);

    private final ArlShop plugin;
    private final ExecutorService io;
    private final RankChecker ranks = new RankChecker();
    private final Map<UUID, Boolean> busy = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastAction = new ConcurrentHashMap<>();
    private final Map<UUID, PendingBuy> pendingBuy = new ConcurrentHashMap<>();
    private final Map<UUID, PendingSellHand> pendingSell = new ConcurrentHashMap<>();
    private final Map<UUID, SellAllPlan> pendingSellAll = new ConcurrentHashMap<>();
    private final Map<String, StockCache> stockCache = new ConcurrentHashMap<>();
    private volatile ShopRepository.Stats globalStats = new ShopRepository.Stats(0, 0, 0, 0, 0);
    private volatile long globalStatsAt = 0;
    private final Map<UUID, CachedPlayer> playerCache = new ConcurrentHashMap<>();
    private volatile boolean tablesReady = false;

    private record StockCache(int value, long at) { }
    private record CachedPlayer(ShopRepository.PlayerStats stats, long at) { }

    public ShopService(ArlShop plugin) {
        this.plugin = plugin;
        AtomicInteger n = new AtomicInteger();
        this.io = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "ArlShop-IO-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
    }

    private com.arlcraft.shop.config.ShopConfig cfg() { return plugin.config(); }
    public ShopRepository repo() { return plugin.repo(); }

    public <T> java.util.concurrent.CompletableFuture<T> future(java.util.function.Supplier<T> s) {
        java.util.concurrent.CompletableFuture<T> f = new java.util.concurrent.CompletableFuture<>();
        async(() -> {
            try { f.complete(s.get()); }
            catch (Throwable t) { f.completeExceptionally(t); }
        });
        return f;
    }
    public EconomyGateway economy() { return plugin.economy(); }
    public RankChecker ranks() { return ranks; }

    public void async(Runnable r) {
        try {
            io.execute(() -> {
                try {
                    r.run();
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.WARNING, "ArlShop async task failed: " + t.getMessage(), t);
                }
            });
        } catch (RejectedExecutionException e) {
            plugin.getLogger().warning("ArlShop IO executor is shut down; task skipped.");
        }
    }

    public void main(Runnable r) {
        if (!plugin.isEnabled()) return;
        try {
            Bukkit.getScheduler().runTask(plugin, r);
        } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------
    // Identity helpers
    // ------------------------------------------------------------------

    public String serverName() { return plugin.serverName(); }
    public String networkId() { return plugin.networkId(); }

    public String worldOf(Player p) {
        return p == null || p.getWorld() == null ? "" : p.getWorld().getName();
    }

    public String msg(String key, String... kv) { return cfg().prefixed(key, kv); }

    public void send(Player p, String key, String... kv) {
        if (p != null && p.isOnline()) p.sendMessage(msg(key, kv));
    }

    // ------------------------------------------------------------------
    // Catalog
    // ------------------------------------------------------------------

    public boolean isOpen() { return cfg().shopEnabled(); }

    public boolean categoryVisible(Player p, CategoryDef c) {
        if (c == null || !c.enabled) return false;
        if (!ScopeRules.categoryAvailable(c, serverName(), worldOf(p))) return false;
        return c.permission == null || c.permission.isBlank() || p.hasPermission(c.permission);
    }

    public List<CategoryDef> visibleCategories(Player p) {
        List<CategoryDef> out = new ArrayList<>();
        for (CategoryDef c : cfg().sortedCategories()) if (categoryVisible(p, c)) out.add(c);
        return out;
    }

    /** page (1-based) -> slot -> category, using explicit slot/page when set, auto placement otherwise. */
    public Map<Integer, Map<Integer, CategoryDef>> layoutCategories(Player p, int slotsPerPage) {
        Map<Integer, Map<Integer, CategoryDef>> out = new HashMap<>();
        if (slotsPerPage < 1) return out;
        int ordinal = 0;
        for (CategoryDef c : visibleCategories(p)) {
            int page = c.page > 0 ? c.page : (ordinal / slotsPerPage + 1);
            int slot = c.slot;
            if (slot < 0) slot = -1;
            Map<Integer, CategoryDef> pageMap = out.computeIfAbsent(page, k -> new LinkedHashMap<>());
            if (slot < 0 || pageMap.containsKey(slot)) {
                int auto = ordinal % slotsPerPage;
                for (int i = 0; i < slotsPerPage; i++) {
                    int candidate = (auto + i) % slotsPerPage;
                    if (!pageMap.containsKey(candidate)) { slot = candidate; break; }
                }
            }
            pageMap.putIfAbsent(slot, c);
            ordinal++;
        }
        return out;
    }

    public boolean itemVisible(Player p, ItemDef d) {
        if (d == null || !d.enabled) return false;
        if (!ScopeRules.itemAvailable(d, serverName(), worldOf(p))) return false;
        CategoryDef cat = cfg().category(d.category);
        if (cat != null && !cat.enabled) return false;
        return true;
    }

    public List<ItemDef> itemsInCategory(Player p, String categoryId) {
        List<ItemDef> out = new ArrayList<>();
        for (ItemDef d : cfg().itemsInCategory(categoryId)) if (itemVisible(p, d)) out.add(d);
        return out;
    }

    public List<ItemDef> search(Player p, String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<ItemDef> out = new ArrayList<>();
        for (ItemDef d : cfg().items().values()) {
            if (!itemVisible(p, d)) continue;
            if (q.isEmpty()
                    || d.id.toLowerCase(Locale.ROOT).contains(q)
                    || d.material.name().toLowerCase(Locale.ROOT).contains(q)
                    || stripColor(d.title).toLowerCase(Locale.ROOT).contains(q)) {
                out.add(d);
            }
            if (out.size() >= cfg().searchMaxResults()) break;
        }
        out.sort(Comparator.comparing(d -> d.id));
        return out;
    }

    public static String stripColor(String s) {
        return s == null ? "" : org.bukkit.ChatColor.stripColor(org.bukkit.ChatColor.translateAlternateColorCodes('&', s));
    }

    public java.math.BigDecimal buyPrice(ItemDef d) { return ScopeRules.buyPrice(d, serverName()); }
    public java.math.BigDecimal sellPrice(ItemDef d) { return ScopeRules.sellPrice(d, serverName()); }

    public int maxBuy(ItemDef d) { return Math.max(1, Math.min(d.maxPurchase, cfg().buyMaxQuantity())); }
    public int maxSell(ItemDef d) { return Math.max(1, Math.min(d.maxSell, Math.min(cfg().sellMaxQuantity(), cfg().sellAllMaxItems()))); }

    public long buyTotal(ItemDef d, int amount) {
        return PriceMath.total(buyPrice(d), amount, maxBuy(d), cfg().maxTotalPrice());
    }

    public long sellTotal(ItemDef d, int amount) {
        return PriceMath.total(sellPrice(d), amount, maxSell(d), cfg().maxTotalPrice());
    }

    public String currency(ItemDef d) {
        String c = d == null || d.currency == null || d.currency.isBlank() ? cfg().defaultCurrency() : d.currency;
        return c.toUpperCase(Locale.ROOT);
    }

    /** Checks item permission and ArlRanks rank requirement. Returns an error key or null. */
    public String accessError(Player p, ItemDef d) {
        if (d.permission != null && !d.permission.isBlank() && !p.hasPermission(d.permission)) return "item-permission";
        if (d.requiredRank != null && !d.requiredRank.isBlank() && !ranks.satisfies(p.getUniqueId(), d.requiredRank)) return "rank-required";
        return null;
    }

    public String stockKey(ItemDef d, Player p) {
        return ScopeRules.stockKey(d, serverName(), worldOf(p), cfg().stockSyncScope());
    }

    // ------------------------------------------------------------------
    // Stock display cache (DB is always the source of truth for purchases)
    // ------------------------------------------------------------------

    public boolean stockActive(ItemDef d) {
        return cfg().stockEnabled() && d != null && d.isStockLimited();
    }

    /** Cached stock value, or -1 when not loaded yet. */
    public int cachedStock(ItemDef d, Player p) {
        if (!stockActive(d)) return -1;
        StockCache c = stockCache.get(d.id + "|" + stockKey(d, p));
        return c == null ? -1 : c.value();
    }

    public void prefetchStocks(Collection<ItemDef> items, Player p, Runnable onMainDone) {
        List<ItemDef> limited = new ArrayList<>();
        if (cfg().stockEnabled()) for (ItemDef d : items) if (d.isStockLimited()) limited.add(d);
        if (limited.isEmpty()) {
            if (onMainDone != null) main(onMainDone);
            return;
        }
        String world = worldOf(p);
        String server = serverName();
        String sync = cfg().stockSyncScope();
        async(() -> {
            for (ItemDef d : limited) {
                String key = ScopeRules.stockKey(d, server, world, sync);
                repo().initStock(d.id, key, d.stock);
                Integer v = repo().getStock(d.id, key);
                if (v != null) stockCache.put(d.id + "|" + key, new StockCache(v, System.currentTimeMillis()));
            }
            if (onMainDone != null) main(onMainDone);
        });
    }

    public void setStockCache(String itemId, String scopeKey, int value) {
        stockCache.put(itemId + "|" + scopeKey, new StockCache(value, System.currentTimeMillis()));
    }

    public void invalidateStockCache() { stockCache.clear(); }
    public void invalidateStats() {
        globalStatsAt = 0;
        playerCache.clear();
    }

    // ------------------------------------------------------------------
    // Stats cache (placeholders)
    // ------------------------------------------------------------------

    public ShopRepository.Stats cachedGlobalStats() {
        long now = System.currentTimeMillis();
        if (now - globalStatsAt > 15_000L) {
            globalStatsAt = now;
            async(() -> globalStats = repo().stats());
        }
        return globalStats;
    }

    /** Never blocks: returns cached values and refreshes in the background when stale. */
    public ShopRepository.PlayerStats cachedPlayerStats(UUID uuid) {
        if (uuid == null) return ShopRepository.PlayerStats.EMPTY;
        CachedPlayer cp = playerCache.get(uuid);
        long now = System.currentTimeMillis();
        if (cp == null || now - cp.at() > 30_000L) {
            playerCache.put(uuid, new CachedPlayer(cp == null ? ShopRepository.PlayerStats.EMPTY : cp.stats(), now));
            async(() -> {
                ShopRepository.PlayerStats fresh = repo().playerStats(uuid.toString());
                playerCache.put(uuid, new CachedPlayer(fresh, System.currentTimeMillis()));
            });
        }
        return cp == null ? ShopRepository.PlayerStats.EMPTY : cp.stats();
    }

    // ------------------------------------------------------------------
    // Locks and cooldown
    // ------------------------------------------------------------------

    public boolean isBusy(UUID uuid) { return busy.containsKey(uuid); }

    private boolean acquire(UUID uuid) {
        return busy.putIfAbsent(uuid, Boolean.TRUE) == null;
    }

    private void release(UUID uuid) { busy.remove(uuid); }

    /** Returns remaining cooldown seconds, or 0. */
    public int cooldownRemaining(UUID uuid) {
        int cd = cfg().cooldownSeconds();
        if (cd <= 0) return 0;
        Long last = lastAction.get(uuid);
        if (last == null) return 0;
        long elapsed = System.currentTimeMillis() - last;
        long wait = cd * 1000L - elapsed;
        return wait <= 0 ? 0 : (int) ((wait + 999) / 1000);
    }

    private void markAction(UUID uuid) { lastAction.put(uuid, System.currentTimeMillis()); }

    public void clearPending(UUID uuid) {
        pendingBuy.remove(uuid);
        pendingSell.remove(uuid);
        pendingSellAll.remove(uuid);
    }

    // ------------------------------------------------------------------
    // Inventory helpers (main thread)
    // ------------------------------------------------------------------

    public ItemStack protoOf(ItemDef d) {
        ItemStack s = new ItemStack(d.material);
        if (d.customModelData >= 0) {
            ItemMeta meta = s.getItemMeta();
            if (meta != null) {
                meta.setCustomModelData(d.customModelData);
                s.setItemMeta(meta);
            }
        }
        return s;
    }

    public static int capacity(Inventory inv, ItemStack proto, int wanted) {
        int max = Math.max(1, proto.getMaxStackSize());
        long cap = 0;
        for (ItemStack it : inv.getStorageContents()) {
            if (it == null || it.getType().isAir()) cap += max;
            else if (it.isSimilar(proto)) cap += Math.max(0, max - it.getAmount());
            if (cap >= wanted) return wanted;
        }
        return (int) Math.min(cap, Integer.MAX_VALUE);
    }

    private int addStacks(Inventory inv, ItemStack proto, int amount) {
        int max = Math.max(1, proto.getMaxStackSize());
        int remaining = amount;
        while (remaining > 0) {
            int give = Math.min(remaining, max);
            ItemStack stack = proto.clone();
            stack.setAmount(give);
            Map<Integer, ItemStack> left = inv.addItem(stack);
            int leftover = 0;
            for (ItemStack l : left.values()) leftover += l.getAmount();
            remaining -= (give - leftover);
            if (leftover > 0) break;
        }
        return remaining; // 0 = all given
    }

    private void removeMatching(Inventory inv, ItemStack proto, int amount) {
        int left = amount;
        ItemStack[] contents = inv.getStorageContents();
        for (int i = 0; i < contents.length && left > 0; i++) {
            ItemStack it = contents[i];
            if (it == null || !it.isSimilar(proto)) continue;
            int take = Math.min(left, it.getAmount());
            left -= take;
            if (take >= it.getAmount()) inv.setItem(i, null);
            else { ItemStack copy = it.clone(); copy.setAmount(it.getAmount() - take); inv.setItem(i, copy); }
        }
    }

    public SellMatcher.ItemSnap snapshot(ItemStack it) {
        if (it == null) return null;
        ItemMeta meta = it.getItemMeta();
        boolean customName = meta != null && meta.hasDisplayName();
        boolean lore = meta != null && meta.hasLore() && meta.getLore() != null && !meta.getLore().isEmpty();
        boolean pdc = meta != null && !meta.getPersistentDataContainer().getKeys().isEmpty();
        boolean ench = !it.getEnchantments().isEmpty();
        Integer cmd = null;
        if (meta != null && meta.hasCustomModelData()) cmd = meta.getCustomModelData();
        return new SellMatcher.ItemSnap(it.getType(), it.getAmount(), customName, lore, pdc, ench, cmd);
    }

    /** Checks one stack for selling: returns matched item or an error key. */
    public SellMatcher.Match matchSell(Player p, ItemStack stack) {
        String server = serverName();
        String world = worldOf(p);
        List<ItemDef> candidates = new ArrayList<>();
        for (ItemDef d : cfg().sellCandidates()) {
            if (!ScopeRules.itemAvailable(d, server, world)) continue;
            candidates.add(d);
        }
        ItemDef only = null;
        if (candidates.isEmpty()) return new SellMatcher.Match(null, "not-sellable");
        SellMatcher.Match m = SellMatcher.match(snapshot(stack), candidates);
        if (!m.ok()) return m;
        String access = accessError(p, m.item());
        if (access != null) return new SellMatcher.Match(null, access.equals("rank-required") ? "rank-required" : "item-permission");
        CategoryDef cat = cfg().category(m.item().category);
        if (cat != null && !cat.enabled) return new SellMatcher.Match(null, "disabled");
        only = m.item();
        return new SellMatcher.Match(only, "ok");
    }

    public String restrictionMessageKey(String reason) {
        return switch (reason == null ? "" : reason) {
            case "protected" -> "protected-item";
            case "enchanted" -> "restricted-enchanted";
            case "renamed" -> "restricted-renamed";
            case "lore" -> "restricted-lore";
            case "custom-model-data" -> "restricted-custom-model-data";
            case "custom-pdc" -> "restricted-custom-pdc";
            case "custom-model-data-mismatch" -> "restricted-custom-model-data-mismatch";
            case "disabled" -> "restricted-disabled";
            case "no-price" -> "restricted-no-price";
            case "rank-required" -> "rank-required";
            case "item-permission" -> "item-permission";
            default -> "not-sellable";
        };
    }

    // ------------------------------------------------------------------
    // BUY
    // ------------------------------------------------------------------

    /** Validates and starts a purchase. expectedTotal >= 0 rejects price changes since the preview. */
    public void buy(Player p, String itemId, int amount, long expectedTotal) {
        if (!isOpen()) { send(p, "shop-disabled"); return; }
        if (!cfg().buyEnabled()) { send(p, "buy-disabled"); return; }
        if (!p.hasPermission("arlshop.use")) { send(p, "no-permission"); return; }
        String extra = cfg().buyPermission();
        if (extra != null && !extra.isBlank() && !p.hasPermission(extra)) { send(p, "no-permission"); return; }
        ItemDef d = cfg().item(itemId);
        if (d == null) { send(p, "unknown-item", "item", itemId); return; }
        if (!itemVisible(p, d)) { send(p, ScopeRules.itemAvailable(d, serverName(), worldOf(p)) ? "item-disabled" : "item-unavailable"); return; }
        if (!d.purchasable) { send(p, "not-purchasable"); return; }
        String access = accessError(p, d);
        if (access != null) {
            if (access.equals("rank-required")) send(p, "rank-required", "rank", d.requiredRank);
            else send(p, "item-permission");
            return;
        }
        String cur = currency(d);
        if (!cfg().allowedBuyCurrencies().contains(cur)) { send(p, "buy-disabled"); return; }
        int max = maxBuy(d);
        if (!PriceMath.validAmount(amount, max)) { send(p, "invalid-amount", "max", String.valueOf(max)); return; }
        long total = buyTotal(d, amount);
        if (total <= 0) { send(p, "invalid-amount", "max", String.valueOf(max)); return; }
        if (expectedTotal >= 0 && expectedTotal != total) { send(p, "price-changed"); return; }
        if (busy.containsKey(p.getUniqueId())) { send(p, "busy"); return; }
        int cd = cooldownRemaining(p.getUniqueId());
        if (cd > 0) { send(p, "cooldown", "seconds", String.valueOf(cd)); return; }
        ItemStack proto = protoOf(d);
        if (capacity(p.getInventory(), proto, amount) < amount) { send(p, "inventory-full"); return; }
        if (!acquire(p.getUniqueId())) { send(p, "busy"); return; }
        markAction(p.getUniqueId());
        pendingBuy.remove(p.getUniqueId());

        String uuidStr = p.getUniqueId().toString();
        String server = serverName();
        String world = worldOf(p);
        String stockKey = stockActive(d) ? ScopeRules.stockKey(d, server, world, cfg().stockSyncScope()) : "";
        TxRecord rec = new TxRecord();
        rec.txnId = UUID.randomUUID().toString();
        rec.idempotencyKey = "arlshop-buy-" + rec.txnId;
        rec.playerUuid = uuidStr;
        rec.playerName = p.getName();
        rec.type = TxStatus.TYPE_BUY;
        rec.itemId = d.id;
        rec.material = d.material.name();
        rec.amount = amount;
        rec.unitPrice = buyPrice(d).longValue();
        rec.total = total;
        rec.currency = cur;
        rec.status = TxStatus.PENDING;
        rec.serverId = plugin.networkId();
        rec.worldName = world;
        rec.details = stockKey.isEmpty() ? "" : "stock:" + stockKey;
        final String finalStockKey = stockKey;
        final int initialStock = d.stock;

        async(() -> {
            boolean stockReserved = false;
            if (!finalStockKey.isEmpty()) {
                if (!repo().reserveStock(d.id, finalStockKey, amount, initialStock)) {
                    main(() -> { send(p, "out-of-stock"); release(p.getUniqueId()); });
                    return;
                }
                stockReserved = true;
            }
            if (!repo().insertTx(rec)) {
                if (stockReserved) repo().releaseStock(d.id, finalStockKey, amount);
                main(() -> { send(p, "transaction-failed", "txn", rec.txnId); release(p.getUniqueId()); });
                return;
            }
            EconomyGateway.Result pay = economy().withdraw(p.getUniqueId(), cur, total, "ArlShop buy " + d.id + " x" + amount, rec.idempotencyKey + ":pay");
            if (pay == null || !pay.success()) {
                repo().updateTx(rec.txnId, TxStatus.FAILED, "");
                if (stockReserved) repo().releaseStock(d.id, finalStockKey, amount);
                String key = pay == null || "SERVICE_UNAVAILABLE".equals(pay.status()) ? "economy-unavailable"
                        : ("LOCKED".equals(pay.status()) ? "economy-locked"
                        : ("INSUFFICIENT_FUNDS".equals(pay.status()) ? "insufficient-funds" : "transaction-failed"));
                main(() -> {
                    if (key.equals("insufficient-funds")) send(p, "insufficient-funds", "total", String.valueOf(total), "currency", cur);
                    else if (key.equals("transaction-failed")) send(p, "transaction-failed", "txn", rec.txnId);
                    else send(p, key);
                    release(p.getUniqueId());
                });
                invalidateStats();
                return;
            }
            rec.economyTxnId = pay.txnId() == null ? "" : pay.txnId();
            repo().updateTx(rec.txnId, TxStatus.PAID, rec.economyTxnId);
            main(() -> deliverBought(p, rec, d, amount, proto));
        });
    }

    // ------------------------------------------------------------------
    // Resolve an item definition from config, falling back to the database-backed store.
    // ------------------------------------------------------------------

    public ItemDef resolveItemDef(String itemId) {
        ItemDef d = cfg().item(itemId);
        if (d != null) return d;
        try {
            if (repo().ready()) {
                com.arlcraft.shop.api.ItemInfo info = repo().getItem(itemId);
                if (info != null) {
                    ItemDef x = new ItemDef();
                    x.id = info.itemId();
                    try { x.material = Material.valueOf(info.material()); } catch (Exception ignored) { }
                    x.title = info.displayName();
                    x.category = info.categoryId() == null ? "" : info.categoryId();
                    x.buyPrice = info.buyPrice() == null ? java.math.BigDecimal.ZERO : info.buyPrice();
                    x.sellPrice = info.sellPrice() == null ? java.math.BigDecimal.ZERO : info.sellPrice();
                    x.currency = info.currency() == null || info.currency().isBlank() ? "MONEY" : info.currency();
                    x.enabled = info.enabled();
                    x.stock = info.stock();
                    return x;
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    // ------------------------------------------------------------------
    // SELL by item id (API-level): removes matching stacks from inventory and credits economy.
    // ------------------------------------------------------------------

    public void sell(Player p, String itemId, int quantity) {
        if (!isOpen()) { send(p, "shop-disabled"); return; }
        if (!cfg().sellEnabled()) { send(p, "sell-disabled"); return; }
        if (!p.hasPermission("arlshop.use")) { send(p, "no-permission"); return; }
        if (!p.hasPermission("arlshop.sell")) { send(p, "no-permission"); return; }
        String extra = cfg().sellPermission();
        if (extra != null && !extra.isBlank() && !p.hasPermission(extra)) { send(p, "no-permission"); return; }
        ItemDef d = resolveItemDef(itemId);
        if (d == null) { send(p, "unknown-item", "item", itemId); return; }
        String cur = currency(d);
        java.math.BigDecimal sp = sellPrice(d);
        if (sp.compareTo(java.math.BigDecimal.ZERO) <= 0) { send(p, "restricted-no-price"); return; }
        if (!d.sellable) { send(p, "not-sellable"); return; }
        int max = maxSell(d);
        if (!PriceMath.validAmount(quantity, max)) { send(p, "invalid-amount", "max", String.valueOf(max)); return; }
        long total = PriceMath.total(sp, quantity, max, cfg().maxTotalPrice());
        if (total <= 0) { send(p, "invalid-amount", "max", String.valueOf(max)); return; }
        if (busy.containsKey(p.getUniqueId())) { send(p, "busy"); return; }
        int cd = cooldownRemaining(p.getUniqueId());
        if (cd > 0) { send(p, "cooldown", "seconds", String.valueOf(cd)); return; }
        java.util.List<SellEntry> entries = new java.util.ArrayList<>();
        int remaining = quantity;
        ItemStack[] contents = p.getInventory().getStorageContents();
        for (int slot = 0; slot < contents.length && remaining > 0; slot++) {
            ItemStack it = contents[slot];
            if (it == null || it.getType().isAir()) continue;
            if (it.getType() != d.material) continue;
            if (d.customModelData >= 0) {
                ItemMeta meta = it.getItemMeta();
                if (meta == null || !meta.hasCustomModelData() || meta.getCustomModelData() != d.customModelData) continue;
            }
            SellMatcher.ItemSnap snap = snapshot(it);
            if (snap.customName() && !d.allowRenamed) continue;
            if (snap.lore() && !d.allowLore) continue;
            if (snap.pdc() && !d.allowCustomPdc) continue;
            if (snap.enchanted() && !d.allowEnchanted) continue;
            if (snap.customModelData() != null && !d.allowCustomModelData) continue;
            if (d.protectedItem) continue;
            int take = Math.min(remaining, it.getAmount());
            ItemStack taken = it.clone();
            taken.setAmount(take);
            long takeTotal = PriceMath.total(sp, take, max, cfg().maxTotalPrice());
            if (takeTotal <= 0) continue;
            entries.add(new SellEntry(slot, d.id, d.title == null || d.title.isBlank() ? d.id : d.title, d.material.name(), taken, take, sp, takeTotal));
            remaining -= take;
        }
        if (remaining > 0) { send(p, "inventory-changed"); return; }
        long actualTotal = 0; int actualAmount = 0;
        for (SellEntry e : entries) { actualTotal += e.total(); actualAmount += e.amount(); }
        if (actualTotal <= 0) { send(p, "invalid-amount", "max", String.valueOf(max)); return; }
        if (!acquire(p.getUniqueId())) { send(p, "busy"); return; }
        markAction(p.getUniqueId());
        beginSell(p, TxStatus.TYPE_SELL, d.id, d.material.name(), d.id + ":" + quantity, actualAmount, actualTotal, cur, entries);
    }

    private void deliverBought(Player p, TxRecord rec, ItemDef d, int amount, ItemStack proto) {
        Player online = Bukkit.getPlayer(UUID.fromString(rec.playerUuid));
        if (online == null || !online.isOnline()) {
            refundAsync(online, rec, d, amount, "player offline", "transaction-failed");
            return;
        }
        if (capacity(online.getInventory(), proto, amount) < amount) {
            refundAsync(online, rec, d, amount, "inventory full", "inventory-full");
            return;
        }
        int leftover = addStacks(online.getInventory(), proto, amount);
        if (leftover > 0) {
            removeMatching(online.getInventory(), proto, amount - leftover);
            refundAsync(online, rec, d, amount, "inventory full rollback", "inventory-full");
            return;
        }
        async(() -> {
            repo().updateTx(rec.txnId, TxStatus.COMPLETED, rec.economyTxnId);
            invalidateStats();
            if (!rec.stockScopeKey().isEmpty()) {
                setStockCache(d.id, rec.stockScopeKey(), Math.max(0, cachedStockValue(d, rec) - 0));
            }
            stockCache.remove(d.id + "|" + rec.stockScopeKey());
            plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.STOCK_UPDATED, Map.of("item", d.id));
            plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.TRANSACTION, Map.of("txn", rec.txnId, "type", rec.type, "item", d.id));
            main(() -> {
                Player pl = Bukkit.getPlayer(UUID.fromString(rec.playerUuid));
                if (pl != null && pl.isOnline()) {
                    pl.sendMessage(msg("purchased", "amount", String.valueOf(amount), "item", cfg().itemTitle(d), "total", String.valueOf(rec.total), "currency", rec.currency, "txn", rec.txnId));
                }
                plugin.getLogger().info("TX " + rec.txnId + " BUY COMPLETED player=" + rec.playerName + " item=" + d.id + " amount=" + amount + " total=" + rec.total + " " + rec.currency);
                release(UUID.fromString(rec.playerUuid));
            });
        });
    }

    private int cachedStockValue(ItemDef d, TxRecord rec) {
        StockCache c = stockCache.get(d.id + "|" + rec.stockScopeKey());
        return c == null ? 0 : c.value();
    }

    /** Refunds a PAID (or possibly charged PENDING) buy and releases reserved stock. Idempotent. */
    private void refundAsync(Player online, TxRecord rec, ItemDef d, int amount, String reason, String messageKey) {
        async(() -> {
            UUID uuid = UUID.fromString(rec.playerUuid);
            EconomyGateway.Result r = economy().deposit(uuid, rec.currency, rec.total, "ArlShop refund " + reason, rec.idempotencyKey + ":refund");
            if (r != null && r.alreadyDone()) {
                String sk = rec.stockScopeKey();
                if (!sk.isEmpty() && d != null) repo().releaseStock(d.id, sk, amount);
                repo().updateTx(rec.txnId, TxStatus.REFUNDED, r.txnId() == null ? rec.economyTxnId : r.txnId());
                invalidateStats();
                if (!sk.isEmpty()) plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.STOCK_UPDATED, Map.of("item", rec.itemId));
                plugin.getLogger().info("TX " + rec.txnId + " BUY REFUNDED player=" + rec.playerName + " reason=" + reason);
                main(() -> {
                    Player pl = online != null ? online : Bukkit.getPlayer(uuid);
                    if (pl != null && pl.isOnline()) {
                        if ("inventory-full".equals(messageKey)) pl.sendMessage(msg("inventory-full"));
                        else pl.sendMessage(msg("transaction-failed", "txn", rec.txnId));
                    }
                    release(uuid);
                });
            } else {
                // Economy unavailable: keep PAID so recovery retries the refund later.
                plugin.getLogger().warning("TX " + rec.txnId + " refund failed (" + reason + "); recovery will retry.");
                main(() -> {
                    Player pl = online != null ? online : Bukkit.getPlayer(uuid);
                    if (pl != null && pl.isOnline()) pl.sendMessage(msg("transaction-failed", "txn", rec.txnId));
                    release(uuid);
                });
            }
        });
    }

    // ------------------------------------------------------------------
    // BUY command preview/confirm
    // ------------------------------------------------------------------

    public void buyPreviewCommand(Player p, String itemId, int amount) {
        if (!isOpen()) { send(p, "shop-disabled"); return; }
        if (!cfg().buyEnabled()) { send(p, "buy-disabled"); return; }
        if (!p.hasPermission("arlshop.use")) { send(p, "no-permission"); return; }
        ItemDef d = cfg().item(itemId);
        if (d == null) { send(p, "unknown-item", "item", itemId); return; }
        if (!itemVisible(p, d)) { send(p, ScopeRules.itemAvailable(d, serverName(), worldOf(p)) ? "item-disabled" : "item-unavailable"); return; }
        if (!d.purchasable) { send(p, "not-purchasable"); return; }
        String access = accessError(p, d);
        if (access != null) { send(p, access.equals("rank-required") ? "rank-required" : "item-permission", "rank", d.requiredRank); return; }
        int max = maxBuy(d);
        if (!PriceMath.validAmount(amount, max)) { send(p, "invalid-amount", "max", String.valueOf(max)); return; }
        long total = buyTotal(d, amount);
        if (total <= 0) { send(p, "invalid-amount", "max", String.valueOf(max)); return; }
        if (!cfg().requireBuyConfirm()) {
            buy(p, itemId, amount, total);
            return;
        }
        String cur = currency(d);
        pendingBuy.put(p.getUniqueId(), new PendingBuy(d.id, amount, buyPrice(d), total,
                System.currentTimeMillis() + cfg().buyConfirmTimeout() * 1000L));
        send(p, "buy-preview", "amount", String.valueOf(amount), "item", cfg().itemTitle(d), "total", String.valueOf(total), "currency", cur,
                "command", "/shop buy " + d.id + " " + amount + " confirm");
        send(p, "confirm-prompt", "command", "/shop buy " + d.id + " " + amount + " confirm", "seconds", String.valueOf(cfg().buyConfirmTimeout()));
    }

    public void buyConfirmCommand(Player p, String itemId, int amount) {
        PendingBuy pb = pendingBuy.get(p.getUniqueId());
        if (pb == null) { send(p, "confirm-expired"); return; }
        if (System.currentTimeMillis() > pb.expiresAt()) { pendingBuy.remove(p.getUniqueId()); send(p, "confirm-expired"); return; }
        if (!pb.itemId().equalsIgnoreCase(itemId) || pb.amount() != amount) { send(p, "confirm-expired"); return; }
        pendingBuy.remove(p.getUniqueId());
        buy(p, pb.itemId(), pb.amount(), pb.total());
    }

    // ------------------------------------------------------------------
    // SELL HAND
    // ------------------------------------------------------------------

    public SellCheck evaluateStack(Player p, ItemStack stack, int maxOverride) {
        if (stack == null || stack.getType().isAir()) return new SellCheck(null, "sell-hand-empty", null, 0, java.math.BigDecimal.ZERO, 0);
        SellMatcher.Match m = matchSell(p, stack);
        if (!m.ok()) return new SellCheck(null, restrictionMessageKey(m.reason()), null, stack.getAmount(), java.math.BigDecimal.ZERO, 0);
        ItemDef d = m.item();
        int amount = stack.getAmount();
        int max = maxOverride > 0 ? Math.min(maxSell(d), maxOverride) : maxSell(d);
        if (!PriceMath.validAmount(amount, max)) return new SellCheck(null, "max-sell", null, amount, sellPrice(d), 0);
        long total = PriceMath.total(sellPrice(d), amount, max, cfg().maxTotalPrice());
        if (total <= 0) return new SellCheck(null, "invalid-amount", null, amount, sellPrice(d), 0);
        return new SellCheck(d, null, null, amount, sellPrice(d), total);
    }

    public void sellHandPreview(Player p) {
        if (!sellAllowed(p, true)) return;
        ItemStack hand = p.getInventory().getItemInMainHand();
        SellCheck chk = evaluateStack(p, hand, 0);
        if (!chk.ok()) { send(p, chk.errorKey(), "max", String.valueOf(maxSell(chk.item() != null ? chk.item() : cfg().sellCandidates().get(0)))); return; }
        if (busy.containsKey(p.getUniqueId())) { send(p, "busy"); return; }
        int cd = cooldownRemaining(p.getUniqueId());
        if (cd > 0) { send(p, "cooldown", "seconds", String.valueOf(cd)); return; }
        ItemDef d = chk.item();
        String cur = currency(d);
        if (!cfg().requireSellConfirm()) {
            executeSellHand(p, d, chk);
            return;
        }
        pendingSell.put(p.getUniqueId(), new PendingSellHand(d.id, chk.amount(), chk.unitPrice(), chk.total(),
                System.currentTimeMillis() + cfg().sellConfirmTimeout() * 1000L));
        send(p, "sell-preview", "amount", String.valueOf(chk.amount()), "item", cfg().itemTitle(d), "total", String.valueOf(chk.total()), "currency", cur,
                "command", "/shop sell confirm");
        send(p, "confirm-prompt", "command", "/shop sell confirm", "seconds", String.valueOf(cfg().sellConfirmTimeout()));
    }

    public void sellHandConfirm(Player p) {
        if (!sellAllowed(p, true)) return;
        PendingSellHand ps = pendingSell.get(p.getUniqueId());
        if (ps == null) { send(p, "confirm-expired"); return; }
        if (System.currentTimeMillis() > ps.expiresAt()) { pendingSell.remove(p.getUniqueId()); send(p, "confirm-expired"); return; }
        ItemStack hand = p.getInventory().getItemInMainHand();
        SellCheck chk = evaluateStack(p, hand, 0);
        if (!chk.ok()) { send(p, chk.errorKey()); return; }
        if (!chk.item().id.equals(ps.itemId()) || chk.amount() != ps.amount()) { send(p, "inventory-changed"); return; }
        if (chk.unitPrice().compareTo(ps.unitPrice()) != 0) { send(p, "price-changed"); return; }
        pendingSell.remove(p.getUniqueId());
        executeSellHand(p, chk.item(), chk);
    }

    private void executeSellHand(Player p, ItemDef d, SellCheck chk) {
        if (busy.containsKey(p.getUniqueId())) { send(p, "busy"); return; }
        int cd = cooldownRemaining(p.getUniqueId());
        if (cd > 0) { send(p, "cooldown", "seconds", String.valueOf(cd)); return; }
        if (!acquire(p.getUniqueId())) { send(p, "busy"); return; }
        markAction(p.getUniqueId());
        ItemStack hand = p.getInventory().getItemInMainHand();
        int slot = p.getInventory().getHeldItemSlot();
        // Main hand maps to storage slot = held slot (0..8).
        SellEntry entry = new SellEntry(slot, d.id, cfg().itemTitle(d), d.material.name(), hand.clone(), chk.amount(), chk.unitPrice(), chk.total());
        List<SellEntry> entries = List.of(entry);
        beginSell(p, TxStatus.TYPE_SELL, d.id, d.material.name(), d.id + ":" + chk.amount(), chk.amount(), chk.total(), currency(d), entries);
    }

    // ------------------------------------------------------------------
    // SELL ALL
    // ------------------------------------------------------------------

    public void sellAllPreview(Player p) {
        if (!sellAllowed(p, false)) return;
        List<SellEntry> entries = scanSellAll(p);
        if (entries.isEmpty()) { send(p, "sell-nothing"); return; }
        long total = 0;
        int amount = 0;
        for (SellEntry e : entries) { total += e.total(); amount += e.amount(); }
        if (total > cfg().maxTotalPrice()) { send(p, "invalid-amount", "max", String.valueOf(cfg().sellAllMaxItems())); return; }
        if (busy.containsKey(p.getUniqueId())) { send(p, "busy"); return; }
        int cd = cooldownRemaining(p.getUniqueId());
        if (cd > 0) { send(p, "cooldown", "seconds", String.valueOf(cd)); return; }
        SellAllPlan plan = new SellAllPlan(entries, total, amount, System.currentTimeMillis() + cfg().sellConfirmTimeout() * 1000L);
        if (!cfg().requireSellConfirm()) {
            executeSellAll(p, plan);
            return;
        }
        pendingSellAll.put(p.getUniqueId(), plan);
        send(p, "sellall-preview", "amount", String.valueOf(amount), "total", String.valueOf(total), "currency", cfg().defaultCurrency(),
                "command", "/shop sellall confirm");
        send(p, "confirm-prompt", "command", "/shop sellall confirm", "seconds", String.valueOf(cfg().sellConfirmTimeout()));
    }

    public List<SellEntry> scanSellAll(Player p) {
        List<SellEntry> entries = new ArrayList<>();
        ItemStack[] contents = p.getInventory().getStorageContents();
        int max = cfg().sellAllMaxItems();
        int count = 0;
        long totalAll = 0;
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack it = contents[slot];
            if (it == null || it.getType().isAir()) continue;
            int remaining = max - count;
            if (remaining <= 0) break;
            SellCheck chk = evaluateStack(p, it, remaining);
            if (!chk.ok()) continue;
            if (totalAll + chk.total() > cfg().maxTotalPrice()) break;
            entries.add(new SellEntry(slot, chk.item().id, cfg().itemTitle(chk.item()), chk.item().material.name(), it.clone(), chk.amount(), chk.unitPrice(), chk.total()));
            count += chk.amount();
            totalAll += chk.total();
        }
        return entries;
    }

    public SellAllPlan pendingSellAll(UUID uuid) { return pendingSellAll.get(uuid); }

    public void sellAllConfirm(Player p) {
        if (!sellAllowed(p, false)) return;
        SellAllPlan plan = pendingSellAll.get(p.getUniqueId());
        if (plan == null) { send(p, "confirm-expired"); return; }
        if (System.currentTimeMillis() > plan.expiresAt()) { pendingSellAll.remove(p.getUniqueId()); send(p, "confirm-expired"); return; }
        List<SellEntry> fresh = scanSellAll(p);
        long freshTotal = 0;
        int freshAmount = 0;
        for (SellEntry e : fresh) { freshTotal += e.total(); freshAmount += e.amount(); }
        if (freshTotal != plan.total()) {
            pendingSellAll.remove(p.getUniqueId());
            send(p, freshAmount == 0 ? "sell-nothing" : "price-changed");
            return;
        }
        if (freshAmount != plan.amount() || !sameEntries(plan.entries(), fresh)) {
            pendingSellAll.remove(p.getUniqueId());
            send(p, "inventory-changed");
            return;
        }
        pendingSellAll.remove(p.getUniqueId());
        executeSellAll(p, plan);
    }

    private static boolean sameEntries(List<SellEntry> a, List<SellEntry> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            SellEntry x = a.get(i), y = b.get(i);
            if (x.slot() != y.slot() || x.amount() != y.amount() || !x.itemId().equals(y.itemId()) || !x.stack().equals(y.stack())) return false;
        }
        return true;
    }

    private void executeSellAll(Player p, SellAllPlan plan) {
        if (busy.containsKey(p.getUniqueId())) { send(p, "busy"); return; }
        int cd = cooldownRemaining(p.getUniqueId());
        if (cd > 0) { send(p, "cooldown", "seconds", String.valueOf(cd)); return; }
        if (!acquire(p.getUniqueId())) { send(p, "busy"); return; }
        markAction(p.getUniqueId());
        StringBuilder details = new StringBuilder();
        for (SellEntry e : plan.entries()) {
            if (details.length() > 0) details.append(',');
            details.append(e.itemId()).append(':').append(e.amount());
        }
        beginSell(p, TxStatus.TYPE_SELL_ALL, "MULTI", "MULTI", details.toString(), plan.amount(), plan.total(), cfg().defaultCurrency(), plan.entries());
    }

    // ------------------------------------------------------------------
    // SELL shared execution: PENDING -> ITEMS_REMOVED -> COMPLETED
    // ------------------------------------------------------------------

    private boolean sellAllowed(Player p, boolean hand) {
        if (!isOpen()) { send(p, "shop-disabled"); return false; }
        if (!cfg().sellEnabled()) { send(p, "sell-disabled"); return false; }
        if (hand) {
            if (!cfg().sellHandEnabled()) { send(p, "sell-hand-disabled"); return false; }
            if (!p.hasPermission("arlshop.sell")) { send(p, "no-permission"); return false; }
        } else {
            if (!cfg().sellAllEnabled()) { send(p, "sell-all-disabled"); return false; }
            if (!p.hasPermission("arlshop.sellall")) { send(p, "no-permission"); return false; }
        }
        String extra = cfg().sellPermission();
        if (extra != null && !extra.isBlank() && !p.hasPermission(extra)) { send(p, "no-permission"); return false; }
        return true;
    }

    private void beginSell(Player p, String type, String itemId, String material, String details, int amount, long total, String currency, List<SellEntry> entries) {
        String uuidStr = p.getUniqueId().toString();
        TxRecord rec = new TxRecord();
        rec.txnId = UUID.randomUUID().toString();
        rec.idempotencyKey = "arlshop-sell-" + rec.txnId;
        rec.playerUuid = uuidStr;
        rec.playerName = p.getName();
        rec.type = type;
        rec.itemId = itemId;
        rec.material = material;
        rec.amount = amount;
        rec.unitPrice = amount > 0 ? (total / amount) : 0;
        rec.total = total;
        rec.currency = currency;
        rec.status = TxStatus.PENDING;
        rec.serverId = plugin.networkId();
        rec.worldName = worldOf(p);
        rec.details = details == null ? "" : details;
        UUID uuid = p.getUniqueId();

        async(() -> {
            if (!repo().insertTx(rec)) {
                main(() -> { send(p, "transaction-failed", "txn", rec.txnId); release(uuid); });
                return;
            }
            main(() -> {
                Player pl = Bukkit.getPlayer(uuid);
                if (pl == null || !pl.isOnline()) {
                    async(() -> { repo().updateTx(rec.txnId, TxStatus.FAILED, ""); main(() -> release(uuid)); });
                    return;
                }
                Inventory inv = pl.getInventory();
                for (SellEntry e : entries) {
                    ItemStack cur = inv.getItem(e.slot());
                    if (cur == null || !cur.isSimilar(e.stack()) || cur.getAmount() < e.amount()) {
                        async(() -> repo().updateTx(rec.txnId, TxStatus.FAILED, ""));
                        send(pl, "inventory-changed");
                        release(uuid);
                        return;
                    }
                }
                for (SellEntry e : entries) {
                    ItemStack cur = inv.getItem(e.slot());
                    int left = cur.getAmount() - e.amount();
                    if (left <= 0) inv.setItem(e.slot(), null);
                    else { ItemStack c = cur.clone(); c.setAmount(left); inv.setItem(e.slot(), c); }
                }
                async(() -> creditSell(pl, rec, entries));
            });
        });
    }

    private void creditSell(Player pl, TxRecord rec, List<SellEntry> entries) {
        repo().updateTx(rec.txnId, TxStatus.ITEMS_REMOVED, "");
        UUID uuid = UUID.fromString(rec.playerUuid);
        EconomyGateway.Result credit = economy().deposit(uuid, rec.currency, rec.total,
                "ArlShop " + rec.type + " " + rec.itemId + " x" + rec.amount, rec.idempotencyKey + ":credit");
        if (credit != null && credit.alreadyDone()) {
            repo().updateTx(rec.txnId, TxStatus.COMPLETED, credit.txnId() == null ? "" : credit.txnId());
            invalidateStats();
            plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.TRANSACTION, Map.of("txn", rec.txnId, "type", rec.type, "item", rec.itemId));
            plugin.getLogger().info("TX " + rec.txnId + " " + rec.type + " COMPLETED player=" + rec.playerName + " items=" + rec.amount + " total=" + rec.total + " " + rec.currency);
            main(() -> {
                Player online = Bukkit.getPlayer(uuid);
                if (online != null && online.isOnline()) {
                    String itemName = entries.size() == 1 ? entries.get(0).itemTitle() : cfg().msg("history-all-items");
                    String key = TxStatus.TYPE_SELL_ALL.equals(rec.type) ? "sellall-sold" : "sold";
                    online.sendMessage(msg(key, "amount", String.valueOf(rec.amount), "item", itemName, "total", String.valueOf(rec.total), "currency", rec.currency, "txn", rec.txnId));
                }
                release(uuid);
                main(() -> plugin.playerGui().openMain(online == null ? pl : online));
            });
        } else {
            repo().updateTx(rec.txnId, TxStatus.FAILED, "");
            plugin.getLogger().warning("TX " + rec.txnId + " sell payout failed; restoring items.");
            main(() -> {
                Player online = Bukkit.getPlayer(uuid);
                if (online != null && online.isOnline()) {
                    restoreItems(online, entries);
                    online.sendMessage(msg("transaction-failed", "txn", rec.txnId));
                }
                release(uuid);
            });
        }
    }

    private void restoreItems(Player p, List<SellEntry> entries) {
        Inventory inv = p.getInventory();
        for (SellEntry e : entries) {
            ItemStack toRestore = e.stack().clone();
            Map<Integer, ItemStack> left = inv.addItem(toRestore);
            for (ItemStack l : left.values()) p.getWorld().dropItemNaturally(p.getLocation(), l);
        }
    }

    // ------------------------------------------------------------------
    // Start, recovery and shutdown
    // ------------------------------------------------------------------

    public void start() {
        async(() -> {
            tablesReady = repo().ensureTables();
            if (!tablesReady) {
                plugin.getLogger().severe("ArlShop database tables are not ready. Transactions are disabled until the database works.");
                return;
            }
            try {
                com.arlcraft.shop.migration.ConfigToDatabaseMigration m = new com.arlcraft.shop.migration.ConfigToDatabaseMigration(plugin, repo());
                com.arlcraft.shop.migration.ConfigToDatabaseMigration.MigrationReport r = m.run();
                plugin.getLogger().info("ArlShop migration report: shops=" + r.shops() + " categories=" + r.categories() + " items=" + r.items() + " skipped=" + r.skipped() + " failures=" + r.failures().size());
            } catch (Throwable t) {
                plugin.getLogger().warning("ArlShop config migration failed: " + t.getMessage());
            }
            recover();
            globalStats = repo().stats();
            globalStatsAt = System.currentTimeMillis();
        });
    }

    /** Recovers transactions that were interrupted by a crash or restart. Idempotent. */
    public void recover() {
        long cutoff = System.currentTimeMillis() - cfg().recoveryMinAgeSeconds() * 1000L;
        List<TxRecord> stale = repo().staleTx(cutoff, STALE, cfg().recoveryBatchSize());
        if (stale.isEmpty()) return;
        int refunded = 0, completed = 0, failed = 0;
        for (TxRecord rec : stale) {
            try {
                UUID uuid = UUID.fromString(rec.playerUuid);
                if (rec.isBuy()) {
                    if (TxStatus.PENDING.equals(rec.status)) {
                        EconomyGateway.Result probe = economy().withdraw(uuid, rec.currency, rec.total, "ArlShop recovery probe", rec.idempotencyKey + ":pay");
                        if (probe == null || "DATABASE_ERROR".equals(probe.status()) || "SERVICE_UNAVAILABLE".equals(probe.status())) continue; // retry next start
                        if (probe.alreadyDone()) {
                            EconomyGateway.Result r = economy().deposit(uuid, rec.currency, rec.total, "ArlShop recovery refund", rec.idempotencyKey + ":refund");
                            if (r == null || !r.alreadyDone()) continue;
                            String sk = rec.stockScopeKey();
                            if (!sk.isEmpty()) repo().releaseStock(rec.itemId, sk, rec.amount);
                            repo().updateTx(rec.txnId, TxStatus.REFUNDED, r.txnId() == null ? "" : r.txnId());
                            refunded++;
                        } else {
                            String sk = rec.stockScopeKey();
                            if (!sk.isEmpty()) repo().releaseStock(rec.itemId, sk, rec.amount);
                            repo().updateTx(rec.txnId, TxStatus.FAILED, "");
                            failed++;
                        }
                    } else if (TxStatus.PAID.equals(rec.status)) {
                        EconomyGateway.Result r = economy().deposit(uuid, rec.currency, rec.total, "ArlShop recovery refund", rec.idempotencyKey + ":refund");
                        if (r == null || !r.alreadyDone()) continue;
                        String sk = rec.stockScopeKey();
                        if (!sk.isEmpty()) repo().releaseStock(rec.itemId, sk, rec.amount);
                        repo().updateTx(rec.txnId, TxStatus.REFUNDED, r.txnId() == null ? "" : r.txnId());
                        refunded++;
                    }
                } else if (rec.isSell()) {
                    if (TxStatus.PENDING.equals(rec.status)) {
                        // Items were still in the inventory when the row was written; no money moved.
                        repo().updateTx(rec.txnId, TxStatus.FAILED, "");
                        failed++;
                        plugin.getLogger().warning("Recovery: sell " + rec.txnId + " was PENDING; verify player " + rec.playerName + " inventory (items were not removed).");
                    } else if (TxStatus.ITEMS_REMOVED.equals(rec.status)) {
                        EconomyGateway.Result r = economy().deposit(uuid, rec.currency, rec.total, "ArlShop recovery payout " + rec.itemId, rec.idempotencyKey + ":credit");
                        if (r == null || !r.alreadyDone()) continue;
                        repo().updateTx(rec.txnId, TxStatus.COMPLETED, r.txnId() == null ? "" : r.txnId());
                        completed++;
                    }
                }
            } catch (Exception e) {
                plugin.getLogger().warning("Recovery failed for " + rec.txnId + ": " + e.getMessage());
            }
        }
        invalidateStats();
        plugin.getLogger().info("ArlShop recovery finished. refunded=" + refunded + " completed=" + completed + " failed=" + failed);
    }

    public void shutdown() {
        io.shutdown();
        try {
            if (!io.awaitTermination(3, TimeUnit.SECONDS)) io.shutdownNow();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            io.shutdownNow();
        }
    }

    // ------------------------------------------------------------------
    // History queries (async, callback on main thread)
    // ------------------------------------------------------------------

    public void history(ShopRepository.Filter filter, int page, int pageSize, Consumer<List<TxRecord>> onMain, Consumer<Integer> totalPages) {
        int size = Math.max(1, Math.min(pageSize, cfg().dbMaxPageSize()));
        int p = Math.max(1, page);
        async(() -> {
            int total = repo().countTx(filter);
            int pages = Math.max(1, (total + size - 1) / size);
            int realPage = Math.min(p, pages);
            List<TxRecord> rows = repo().listTx(filter, size, (realPage - 1) * size);
            main(() -> {
                if (totalPages != null) totalPages.accept(pages);
                onMain.accept(rows);
            });
        });
    }

    public void statsAsync(Consumer<ShopRepository.Stats> onMain) {
        async(() -> {
            ShopRepository.Stats s = repo().stats();
            main(() -> onMain.accept(s));
        });
    }

    public void playerInfoAsync(String uuid, String name, Consumer<ShopRepository.PlayerStats> onMain) {
        async(() -> {
            ShopRepository.PlayerStats s = repo().playerStats(uuid);
            main(() -> onMain.accept(s));
        });
    }

    public boolean tablesReady() { return tablesReady; }
}

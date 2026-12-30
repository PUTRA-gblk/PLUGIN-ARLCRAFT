package com.arlcraft.shop.gui;

import com.arlcraft.gui.api.ArlGUIAPI;
import com.arlcraft.gui.core.GuiInstance;
import com.arlcraft.shop.ArlShop;
import com.arlcraft.shop.config.ShopConfig;
import com.arlcraft.shop.model.CategoryDef;
import com.arlcraft.shop.model.ItemDef;
import com.arlcraft.shop.model.TxRecord;
import com.arlcraft.shop.model.TxStatus;
import com.arlcraft.shop.service.ShopService.SellEntry;
import com.arlcraft.shop.service.ShopService.SellAllPlan;
import com.arlcraft.shop.service.ShopService;
import com.arlcraft.shop.storage.ShopRepository;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Player shop screens built with ArlGUI (no second GUI system). */
public final class PlayerShopGui {

    private record DetailState(String itemId, int amount, java.math.BigDecimal unitPrice) { }

    private final ArlShop plugin;
    private final AtomicLong seq = new AtomicLong();
    private final Map<UUID, DetailState> detail = new HashMap<>();

    public PlayerShopGui(ArlShop plugin) { this.plugin = plugin; }

    private ShopService service() { return plugin.service(); }
    private ShopConfig cfg() { return plugin.config(); }

    private ArlGUIAPI api(Player p) {
        ArlGUIAPI api = ArlGUIAPI.get();
        if (api == null || !api.isReady()) {
            p.sendMessage(ShopConfig.color("&cArlGUI is not available. Install ArlGUI to use the shop GUI."));
            return null;
        }
        return api;
    }

    private GuiInstance create(ArlGUIAPI api, Player p, String screen, String... kv) {
        ShopConfig.Screen sc = cfg().screen(screen);
        String title = ShopConfig.fill(ShopConfig.color(sc.title()), kv);
        GuiInstance gui = api.createGui("arlshop:" + screen + ":" + p.getUniqueId() + ":" + seq.incrementAndGet(), sc.size(), title);
        if (sc.fill()) {
            ItemStack fill = cfg().borderItem();
            for (int s = 0; s < sc.size(); s++) gui.setItem(s, fill);
        }
        return gui;
    }

    private void open(Player p, GuiInstance gui) {
        ArlGUIAPI api = api(p);
        if (api == null) return;
        gui.setCloseHandler(s -> {
            ArlGUIAPI a = ArlGUIAPI.get();
            if (a != null) a.unregister(gui.getId());
        });
        api.open(p, gui);
    }

    private void button(GuiInstance gui, int slot, String key, Consumer<Player> action, String... kv) {
        ItemStack item = cfg().button(key, kv);
        gui.setItem(slot, item, (p, e) -> {
            e.setCancelled(true);
            if (action != null) action.accept(p);
        });
    }

    private void iconButton(GuiInstance gui, int slot, ItemStack item, Consumer<Player> action) {
        gui.setItem(slot, item, (p, e) -> {
            e.setCancelled(true);
            if (action != null) action.accept(p);
        });
    }

    private static int clampSlot(int slot, int size) {
        return slot < 0 || slot >= size ? -1 : slot;
    }

    private void nav(GuiInstance gui, Player p, int size, Runnable back, Runnable refresh, boolean prev, boolean next, int page, int pages) {
        int b = clampSlot(cfg().nav("back-slot", 45), size);
        if (b >= 0 && back != null) button(gui, b, "back", pl -> back.run());
        int c = clampSlot(cfg().nav("close-slot", 49), size);
        if (c >= 0) button(gui, c, "close", pl -> pl.closeInventory());
        int r = clampSlot(cfg().nav("refresh-slot", 53), size);
        if (r >= 0 && refresh != null) button(gui, r, "refresh", pl -> refresh.run());
        if (prev) {
            int ps = clampSlot(cfg().nav("prev-slot", 48), size);
            if (ps >= 0) button(gui, ps, "prev", pl -> {
                if (pl instanceof Player pp) backPage(pp, page - 1);
            }, "page", String.valueOf(Math.max(1, page - 1)), "pages", String.valueOf(pages));
        }
        if (next) {
            int ns = clampSlot(cfg().nav("next-slot", 50), size);
            if (ns >= 0) button(gui, ns, "next", pl -> backPage(pl, page + 1), "page", String.valueOf(page + 1), "pages", String.valueOf(pages));
        }
    }

    /** Overridden per screen by storing the page callback; default no-op. */
    private void backPage(Player p, int page) { }

    // ------------------------------------------------------------------
    // Main menu
    // ------------------------------------------------------------------

    public void openMain(Player p) {
        if (p == null || !p.isOnline()) return;
        if (api(p) == null) return;
        if (!service().isOpen()) { service().send(p, "shop-disabled"); return; }
        UUID uuid = p.getUniqueId();
        service().async(() -> {
            long[] bal = service().economy().balances(uuid);
            service().main(() -> buildMain(p, bal));
        });
    }

    private void buildMain(Player p, long[] bal) {
        ArlGUIAPI api = api(p);
        if (api == null) return;
        ShopConfig.Screen sc = cfg().screen("main");
        GuiInstance gui = create(api, p, "main");
        int size = sc.size();

        int bslot = clampSlot(cfg().nav("balance-slot", 4), size);
        if (bslot >= 0) {
            ItemStack item = cfg().button("balance");
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                List<String> lore = new ArrayList<>();
                if (bal == null) lore.add(cfg().msg("economy-unavailable"));
                else {
                    String[] cur = {"MONEY", "COIN", "CREDIT"};
                    for (int i = 0; i < cur.length; i++) {
                        lore.add(cfg().msg("balance-line", "currency", cur[i], "amount", String.valueOf(i < bal.length ? bal[i] : 0)));
                    }
                }
                meta.setLore(lore);
                item.setItemMeta(meta);
            }
            gui.setItem(bslot, item);
        }

        List<Integer> slots = sc.slots();
        Map<Integer, Map<Integer, CategoryDef>> layout = service().layoutCategories(p, slots.size());
        int pages = 1;
        for (Integer pg : layout.keySet()) pages = Math.max(pages, pg);
        for (Map.Entry<Integer, CategoryDef> e : layout.getOrDefault(1, Map.of()).entrySet()) {
            int idx = e.getKey();
            if (idx < 0 || idx >= slots.size()) continue;
            CategoryDef c = e.getValue();
            List<String> lore = new ArrayList<>(c.lore);
            for (String line : cfg().msgList("category-lore")) lore.add(ShopConfig.fill(line, "items", String.valueOf(service().itemsInCategory(p, c.id).size())));
            ItemStack icon = ShopConfig.icon(c.icon, c.title, lore);
            iconButton(gui, slots.get(idx), icon, pl -> openCategory(pl, c.id, 1));
        }

        int sslot = clampSlot(cfg().nav("search-slot", 46), size);
        if (sslot >= 0 && p.hasPermission("arlshop.search")) button(gui, sslot, "search", this::askSearch);
        int hslot = clampSlot(cfg().nav("history-slot", 47), size);
        if (hslot >= 0 && p.hasPermission("arlshop.history")) button(gui, hslot, "history", pl -> openHistory(pl, 1));
        int sellSlot = clampSlot(cfg().nav("sellhand-slot", 51), size);
        if (sellSlot >= 0 && cfg().sellEnabled() && cfg().sellHandEnabled() && p.hasPermission("arlshop.sell")) {
            button(gui, sellSlot, "sell-hand", pl -> { pl.closeInventory(); service().sellHandPreview(pl); });
        }
        int allSlot = clampSlot(cfg().nav("sellall-slot", 52), size);
        if (allSlot >= 0 && cfg().sellEnabled() && cfg().sellAllEnabled() && p.hasPermission("arlshop.sellall")) {
            button(gui, allSlot, "sell-all", pl -> { pl.closeInventory(); service().sellAllPreview(pl); if (service().pendingSellAll(pl.getUniqueId()) != null) openSellAll(pl, 1); });
        }

        int b = clampSlot(cfg().nav("back-slot", 45), size);
        if (b >= 0) gui.clear(b);
        nav(gui, p, size, null, () -> openMain(p), false, false, 1, pages);
        open(p, gui);
    }

    private void askSearch(Player p) {
        p.closeInventory();
        p.sendMessage(cfg().prefixed("prompt-search"));
        plugin.chatInput().request(p, text -> {
            if (text == null || text.trim().equalsIgnoreCase("cancel")) { p.sendMessage(cfg().prefixed("input-cancelled")); return; }
            if (!p.hasPermission("arlshop.search")) { service().send(p, "no-permission"); return; }
            openSearch(p, text.trim(), 1);
        });
    }

    // ------------------------------------------------------------------
    // Category / search
    // ------------------------------------------------------------------

    public void openCategory(Player p, String catId, int page) {
        CategoryDef c = cfg().category(catId);
        if (c == null || !service().categoryVisible(p, c)) { service().send(p, "unknown-item", "item", String.valueOf(catId)); return; }
        List<ItemDef> items = service().itemsInCategory(p, c.id);
        service().prefetchStocks(items, p, () -> buildItemList(p, "category", c.title, items, page, new String[]{"category", c.title}, catId));
    }

    public void openSearch(Player p, String query, int page) {
        List<ItemDef> items = service().search(p, query);
        if (items.isEmpty()) { service().send(p, "search-empty"); return; }
        service().prefetchStocks(items, p, () -> buildItemList(p, "search", query, items, page, new String[]{"query", query}, null));
    }

    private void buildItemList(Player p, String screen, String label, List<ItemDef> items, int page, String[] titleKv, String catId) {
        ArlGUIAPI api = api(p);
        if (api == null) return;
        ShopConfig.Screen sc = cfg().screen(screen);
        GuiInstance gui = create(api, p, screen, titleKv);
        List<Integer> slots = sc.slots();
        int pages = Math.max(1, (items.size() + slots.size() - 1) / slots.size());
        int pg = Math.max(1, Math.min(page, pages));
        int start = (pg - 1) * slots.size();
        for (int i = 0; i < slots.size(); i++) {
            int idx = start + i;
            if (idx >= items.size()) break;
            ItemDef d = items.get(idx);
            List<String> lore = new ArrayList<>(d.lore);
            String cur = service().currency(d);
            lore.add(cfg().msg("item-lore-buy", "buy", fmt(service().buyPrice(d)), "currency", cur));
            lore.add(cfg().msg("item-lore-sell", "sell", fmt(service().sellPrice(d)), "currency", cur));
            lore.add(cfg().msg("item-lore-stock", "stock", stockText(p, d)));
            iconButton(gui, slots.get(i), ShopConfig.icon(d.material, cfg().itemTitle(d), lore), pl -> openDetail(pl, d.id));
        }
        final int fpg = pg, fpages = pages;
        int backSlot = clampSlot(cfg().nav("back-slot", 45), sc.size());
        if (backSlot >= 0) {
            if (catId != null) {
                button(gui, backSlot, "back", pl -> openCategory(pl, catId, 1));
                gui.setItem(backSlot, cfg().button("back"), (pl, e) -> {
                    e.setCancelled(true);
                    if (fpg > 1) openCategory(pl, catId, fpg - 1);
                    else openMain(pl);
                });
            } else {
                button(gui, backSlot, "back", this::openMain);
            }
        }
        int close = clampSlot(cfg().nav("close-slot", 49), sc.size());
        if (close >= 0) button(gui, close, "close", Player::closeInventory);
        int refresh = clampSlot(cfg().nav("refresh-slot", 53), sc.size());
        if (refresh >= 0) button(gui, refresh, "refresh", pl -> {
            if (catId != null) openCategory(pl, catId, fpg);
            else openSearch(pl, label, fpg);
        });
        if (fpg > 1) {
            int ps = clampSlot(cfg().nav("prev-slot", 48), sc.size());
            if (ps >= 0) button(gui, ps, "prev", pl -> { if (catId != null) openCategory(pl, catId, fpg - 1); else openSearch(pl, label, fpg - 1); },
                    "page", String.valueOf(fpg - 1), "pages", String.valueOf(fpages));
        }
        if (fpg < fpages) {
            int ns = clampSlot(cfg().nav("next-slot", 50), sc.size());
            if (ns >= 0) button(gui, ns, "next", pl -> { if (catId != null) openCategory(pl, catId, fpg + 1); else openSearch(pl, label, fpg + 1); },
                    "page", String.valueOf(fpg + 1), "pages", String.valueOf(fpages));
        }
        open(p, gui);
    }

    private String stockText(Player p, ItemDef d) {
        if (!service().stockActive(d)) return cfg().msg("stock-unlimited");
        int v = service().cachedStock(d, p);
        return v < 0 ? "..." : String.valueOf(v);
    }

    // ------------------------------------------------------------------
    // Item detail and buy
    // ------------------------------------------------------------------

    public void openDetail(Player p, String itemId) {
        ItemDef d = cfg().item(itemId);
        if (d == null || !service().itemVisible(p, d)) { service().send(p, "unknown-item", "item", String.valueOf(itemId)); return; }
        UUID uuid = p.getUniqueId();
        DetailState existing = detail.get(uuid);
        int amount = existing != null && existing.itemId().equals(d.id) ? existing.amount() : 1;
        DetailState cur = new DetailState(d.id, amount, service().buyPrice(d));
        detail.put(uuid, cur);
        if (!service().stockActive(d)) { buildDetail(p, cur); return; }
        service().prefetchStocks(List.of(d), p, () -> buildDetail(p, cur));
    }

    private void buildDetail(Player p, DetailState st) {
        ArlGUIAPI api = api(p);
        if (api == null) return;
        ItemDef d = cfg().item(st.itemId());
        if (d == null) return;
        ShopConfig.Screen sc = cfg().screen("detail");
        GuiInstance gui = create(api, p, "detail", "item", cfg().itemTitle(d));
        int size = sc.size();
        int max = service().maxBuy(d);
        int amount = Math.max(1, Math.min(st.amount(), max));
        long total = service().buyTotal(d, amount);
        String cur = service().currency(d);
        if (total <= 0) total = service().buyTotal(d, amount);
        DetailState now = new DetailState(d.id, amount, st.unitPrice());
        detail.put(p.getUniqueId(), now);

        int itemSlot = clampSlot(cfg().guiInt("gui.detail.item-slot", 13), size);
        List<String> lore = new ArrayList<>(d.lore);
        for (String line : cfg().msgList("detail-lore")) {
            lore.add(ShopConfig.fill(line, "buy", fmt(service().buyPrice(d)), "sell", fmt(service().sellPrice(d)),
                    "currency", cur, "stock", stockText(p, d), "category", catTitle(d.category),
                    "amount", String.valueOf(amount), "total", String.valueOf(total)));
        }
        if (itemSlot >= 0) gui.setItem(itemSlot, ShopConfig.icon(d.material, cfg().itemTitle(d), lore));

        addAmount(gui, size, "gui.detail.minus-64-slot", 10, "minus-64", -64, d, now);
        addAmount(gui, size, "gui.detail.minus-8-slot", 11, "minus-8", -8, d, now);
        addAmount(gui, size, "gui.detail.minus-1-slot", 12, "minus-1", -1, d, now);
        addAmount(gui, size, "gui.detail.plus-1-slot", 14, "plus-1", 1, d, now);
        addAmount(gui, size, "gui.detail.plus-8-slot", 15, "plus-8", 8, d, now);
        addAmount(gui, size, "gui.detail.plus-64-slot", 16, "plus-64", 64, d, now);

        int confirm = clampSlot(cfg().guiInt("gui.detail.confirm-slot", 21), size);
        if (confirm >= 0) {
            long shown = total;
            button(gui, confirm, "confirm-buy", pl -> {
                if (!pl.hasPermission("arlshop.use")) { service().send(pl, "no-permission"); return; }
                DetailState s = detail.get(pl.getUniqueId());
                if (s == null) return;
                long expected = service().buyTotal(d, s.amount());
                if (expected <= 0) { service().send(pl, "invalid-amount", "max", String.valueOf(service().maxBuy(d))); return; }
                if (service().buyPrice(d).compareTo(s.unitPrice()) != 0) {
                    service().send(pl, "price-changed");
                    detail.remove(pl.getUniqueId());
                    openDetail(pl, d.id);
                    return;
                }
                service().buy(pl, d.id, s.amount(), expected);
            }, "item", cfg().itemTitle(d), "amount", String.valueOf(amount), "total", String.valueOf(shown), "currency", cur);
        }
        int cancel = clampSlot(cfg().guiInt("gui.detail.cancel-slot", 23), size);
        if (cancel >= 0) button(gui, cancel, "cancel", pl -> { detail.remove(pl.getUniqueId()); openCategory(pl, d.category, 1); });
        int back = clampSlot(cfg().nav("back-slot", 18), size);
        if (back >= 0) button(gui, back, "back", pl -> openCategory(pl, d.category, 1));
        int close = clampSlot(cfg().nav("close-slot", 22), size);
        if (close >= 0) button(gui, close, "close", Player::closeInventory);
        open(p, gui);
    }

    private void addAmount(GuiInstance gui, int size, String path, int fallback, String key, int delta, ItemDef d, DetailState st) {
        int slot = clampSlot(cfg().guiInt(path, fallback), size);
        if (slot < 0) return;
        int max = service().maxBuy(d);
        button(gui, slot, key, pl -> {
            UUID uuid = pl.getUniqueId();
            DetailState cur = detail.get(uuid);
            if (cur == null || !cur.itemId().equals(d.id)) return;
            int next = Math.max(1, Math.min(max, cur.amount() + delta));
            DetailState upd = new DetailState(d.id, next, cur.unitPrice());
            detail.put(uuid, upd);
            buildDetail(pl, upd);
        });
    }

    private String catTitle(String catId) {
        CategoryDef c = cfg().category(catId);
        return c == null ? catId : c.title;
    }

    // ------------------------------------------------------------------
    // Sell all preview
    // ------------------------------------------------------------------

    public void openSellAll(Player p, int page) {
        SellAllPlan plan = service().pendingSellAll(p.getUniqueId());
        if (plan == null) { openMain(p); return; }
        ArlGUIAPI api = api(p);
        if (api == null) return;
        ShopConfig.Screen sc = cfg().screen("sellall");
        GuiInstance gui = create(api, p, "sellall");
        List<Integer> slots = sc.slots();
        List<SellEntry> entries = plan.entries();
        int pages = Math.max(1, (entries.size() + slots.size() - 1) / slots.size());
        int pg = Math.max(1, Math.min(page, pages));
        int start = (pg - 1) * slots.size();
        for (int i = 0; i < slots.size(); i++) {
            int idx = start + i;
            if (idx >= entries.size()) break;
            SellEntry e = entries.get(idx);
            ItemStack icon = cfg().button("sellall-entry", "item", e.itemTitle(), "amount", String.valueOf(e.amount()),
                    "unit", String.valueOf(e.unitPrice()), "total", String.valueOf(e.total()), "currency", cfg().defaultCurrency());
            iconButton(gui, slots.get(i), icon, null);
        }
        int totalSlot = clampSlot(cfg().guiInt("gui.sellall.total-slot", 47), sc.size());
        if (totalSlot >= 0) {
            ItemStack totalItem = cfg().button("sellall-total", "total", String.valueOf(plan.total()), "amount", String.valueOf(plan.amount()), "currency", cfg().defaultCurrency());
            ItemMeta meta = totalItem.getItemMeta();
            if (meta != null) {
                List<String> lore = new ArrayList<>();
                for (String line : cfg().msgList("sellall-total-lore")) lore.add(ShopConfig.fill(line, "amount", String.valueOf(plan.amount()), "total", String.valueOf(plan.total())));
                meta.setLore(lore);
                totalItem.setItemMeta(meta);
            }
            gui.setItem(totalSlot, totalItem);
        }
        int confirm = clampSlot(cfg().guiInt("gui.sellall.confirm-slot", 50), sc.size());
        if (confirm >= 0) button(gui, confirm, "confirm-sell", pl -> {
            if (!pl.hasPermission("arlshop.sellall")) { service().send(pl, "no-permission"); return; }
            service().sellAllConfirm(pl);
        }, "amount", String.valueOf(plan.amount()), "total", String.valueOf(plan.total()), "currency", cfg().defaultCurrency());
        int cancel = clampSlot(cfg().nav("close-slot", 49), sc.size());
        if (cancel >= 0) button(gui, cancel, "cancel", pl -> { service().clearPending(pl.getUniqueId()); pl.closeInventory(); });
        int back = clampSlot(cfg().nav("back-slot", 45), sc.size());
        if (back >= 0) button(gui, back, "back", pl -> { service().clearPending(pl.getUniqueId()); openMain(pl); });
        if (pg > 1) {
            int ps = clampSlot(cfg().nav("prev-slot", 48), sc.size());
            if (ps >= 0) button(gui, ps, "prev", pl -> openSellAll(pl, pg - 1), "page", String.valueOf(pg - 1), "pages", String.valueOf(pages));
        }
        if (pg < pages) {
            int ns = clampSlot(cfg().nav("next-slot", 50 - 0), sc.size());
            // next slot 50 is used by confirm; place next on slot 51 when confirm is on 50
            ns = clampSlot(cfg().nav("next-slot", 50), sc.size()) == confirm ? 51 : clampSlot(cfg().nav("next-slot", 50), sc.size());
            if (ns >= 0) button(gui, ns, "next", pl -> openSellAll(pl, pg + 1), "page", String.valueOf(pg + 1), "pages", String.valueOf(pages));
        }
        open(p, gui);
    }

    // ------------------------------------------------------------------
    // History
    // ------------------------------------------------------------------

    public void openHistory(Player p, int page) {
        ShopRepository.Filter f = new ShopRepository.Filter(p.getUniqueId().toString(), null, null, null);
        int[] pages = {1};
        service().history(f, page, cfg().historyPageSize(), rows -> buildHistory(p, rows, page, pages[0]), tp -> pages[0] = tp);
    }

    private void buildHistory(Player p, List<TxRecord> rows, int page, int pages) {
        ArlGUIAPI api = api(p);
        if (api == null) return;
        ShopConfig.Screen sc = cfg().screen("history");
        GuiInstance gui = create(api, p, "history");
        List<Integer> slots = sc.slots();
        if (rows.isEmpty()) service().send(p, "history-empty");
        for (int i = 0; i < slots.size() && i < rows.size(); i++) {
            TxRecord r = rows.get(i);
            String key = r.isBuy() ? "history-entry-buy" : "history-entry-sell";
            ItemStack icon = cfg().button(key, "item", r.itemId, "amount", String.valueOf(r.amount), "total", String.valueOf(r.total),
                    "currency", r.currency, "status", r.status, "time", cfg().formatTime(r.createdAt), "txn", r.txnId);
            iconButton(gui, slots.get(i), icon, pl -> sendTxDetail(pl, r));
        }
        int pg = Math.max(1, Math.min(page, pages));
        int back = clampSlot(cfg().nav("back-slot", 45), sc.size());
        if (back >= 0) button(gui, back, "back", this::openMain);
        int close = clampSlot(cfg().nav("close-slot", 49), sc.size());
        if (close >= 0) button(gui, close, "close", Player::closeInventory);
        int refresh = clampSlot(cfg().nav("refresh-slot", 53), sc.size());
        if (refresh >= 0) button(gui, refresh, "refresh", pl -> openHistory(pl, pg));
        if (pg > 1) {
            int ps = clampSlot(cfg().nav("prev-slot", 48), sc.size());
            if (ps >= 0) button(gui, ps, "prev", pl -> openHistory(pl, pg - 1), "page", String.valueOf(pg - 1), "pages", String.valueOf(pages));
        }
        if (pg < pages) {
            int ns = clampSlot(cfg().nav("next-slot", 50), sc.size());
            if (ns >= 0) button(gui, ns, "next", pl -> openHistory(pl, pg + 1), "page", String.valueOf(pg + 1), "pages", String.valueOf(pages));
        }
        open(p, gui);
    }

    public void sendTxDetail(Player p, TxRecord r) {
        p.sendMessage(cfg().msg("tx-detail-header", "txn", r.txnId));
        String[][] kv = {
                {"Player", r.playerName}, {"Type", r.type}, {"Item", r.itemId}, {"Material", r.material},
                {"Amount", String.valueOf(r.amount)}, {"Unit price", String.valueOf(r.unitPrice)},
                {"Total", r.total + " " + r.currency}, {"Status", r.status}, {"Server", r.serverId},
                {"World", r.worldName}, {"Economy transaction", r.economyTxnId == null || r.economyTxnId.isBlank() ? "-" : r.economyTxnId},
                {"Created", cfg().formatTime(r.createdAt)}
        };
        for (String[] e : kv) p.sendMessage(cfg().msg("tx-detail-line", "k", e[0], "v", e[1]));
    }

    private static String fmt(java.math.BigDecimal v) {
        if (v == null) v = java.math.BigDecimal.ZERO;
        if (v.stripTrailingZeros().scale() <= 0) return v.toBigInteger().toString();
        return v.stripTrailingZeros().toPlainString();
    }
}

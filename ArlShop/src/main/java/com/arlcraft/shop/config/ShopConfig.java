package com.arlcraft.shop.config;

import com.arlcraft.shop.ArlShop;
import com.arlcraft.shop.model.CategoryDef;
import com.arlcraft.shop.model.ItemDef;
import com.arlcraft.shop.model.Scope;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Level;

/**
 * Loads and saves the ArlShop configuration files.
 * ArlCore ArlConfigAPI is internal to ArlCore, so ArlShop uses Bukkit YamlConfiguration with
 * defaults, validation, comments in the shipped files and version migration.
 */
public final class ShopConfig {

    public static final int CONFIG_VERSION = 1;
    public static final String[] FILES = {
            "config.yml", "shop.yml", "buy.yml", "sell.yml", "gui.yml", "messages.yml",
            "categories.yml", "items.yml", "database.yml", "network.yml"
    };
    public static final String[] SYNCED_FILES = {
            "items.yml", "categories.yml", "shop.yml", "buy.yml", "sell.yml", "gui.yml", "messages.yml"
    };

    private final ArlShop plugin;
    private FileConfiguration config, shop, buy, sell, gui, messages, categoriesYml, itemsYml, database, network;
    private final Map<String, CategoryDef> categories = new LinkedHashMap<>();
    private final Map<String, ItemDef> items = new LinkedHashMap<>();
    private final Map<String, List<String>> warnings = new LinkedHashMap<>();
    private NetSettings netSettings = new NetSettings();

    public static final class NetSettings {
        public boolean enabled = true;
        public String serverId = "";
        public int schemaVersion = 1;
        public boolean syncConfig = true;
        public int reconcileSeconds = 60;
        public final Map<String, String> channels = new LinkedHashMap<>();
        public String tableConfigs = "arlshop_configs";
        public final List<String> syncedFiles = new ArrayList<>();
    }

    public ShopConfig(ArlShop plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------
    // Load / save
    // ------------------------------------------------------------------

    public void load() {
        File folder = plugin.getDataFolder();
        if (!folder.exists() && !folder.mkdirs()) plugin.getLogger().warning("Could not create " + folder.getPath());
        for (String name : FILES) {
            File f = new File(folder, name);
            if (!f.exists()) {
                try { plugin.saveResource(name, false); } catch (IllegalArgumentException ignored) { }
            }
        }
        config = read("config.yml");
        shop = read("shop.yml");
        buy = read("buy.yml");
        sell = read("sell.yml");
        gui = read("gui.yml");
        messages = read("messages.yml");
        categoriesYml = read("categories.yml");
        itemsYml = read("items.yml");
        database = read("database.yml");
        network = read("network.yml");
        migrate();
        parseCategories();
        parseItems();
        parseNetwork();
    }

    private FileConfiguration read(String name) {
        return YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), name));
    }

    private void migrate() {
        int ver = config.getInt("config-version", 0);
        if (ver < CONFIG_VERSION) {
            config.set("config-version", CONFIG_VERSION);
            config.set("default-currency", config.get("default-currency", "MONEY"));
            config.set("server-name", config.get("server-name", ""));
            config.set("debug", config.get("debug", false));
            save(config, "config.yml");
            plugin.getLogger().info("Configuration migrated to version " + CONFIG_VERSION + ".");
        }
    }

    private void save(FileConfiguration yml, String name) {
        try {
            yml.save(new File(plugin.getDataFolder(), name));
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Could not save " + name + ": " + e.getMessage());
        }
    }

    public void saveShop() { save(shop, "shop.yml"); }
    public void saveGui() { save(gui, "gui.yml"); }
    public void saveBuy() { save(buy, "buy.yml"); }
    public void saveSell() { save(sell, "sell.yml"); }

    public String fileContent(String name) {
        try {
            File f = new File(plugin.getDataFolder(), name);
            return f.exists() ? Files.readString(f.toPath(), StandardCharsets.UTF_8) : "";
        } catch (Exception e) {
            return "";
        }
    }

    public boolean writeFileContent(String name, String content) {
        if (content == null || content.isBlank()) return false;
        try {
            Files.writeString(new File(plugin.getDataFolder(), name).toPath(), content, StandardCharsets.UTF_8);
            return true;
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Could not write " + name + ": " + e.getMessage());
            return false;
        }
    }

    // ------------------------------------------------------------------
    // Parsing
    // ------------------------------------------------------------------

    private void parseCategories() {
        categories.clear();
        warnings.remove("categories");
        List<String> warn = new ArrayList<>();
        ConfigurationSection sec = categoriesYml.getConfigurationSection("categories");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection cs = sec.getConfigurationSection(key);
                if (cs == null) { warn.add(key + ": not a section"); continue; }
                String id = key.trim().toUpperCase(Locale.ROOT);
                CategoryDef c = new CategoryDef();
                c.id = id;
                c.title = color(cs.getString("title", key));
                Material icon = Material.matchMaterial(cs.getString("icon", "CHEST"));
                if (icon == null || icon.isAir()) { warn.add(id + ": invalid icon, using CHEST"); icon = Material.CHEST; }
                c.icon = icon;
                c.lore = colorList(cs.getStringList("lore"));
                c.slot = cs.getInt("slot", -1);
                if (c.slot < -1 || c.slot > 53) { warn.add(id + ": slot out of range, using auto"); c.slot = -1; }
                c.page = Math.max(0, cs.getInt("page", 0));
                c.position = cs.contains("position") ? Math.max(-1, cs.getInt("position", -1)) : -1;
                c.enabled = cs.getBoolean("enabled", true);
                c.scope = Scope.parse(cs.getString("scope", "GLOBAL"), Scope.GLOBAL);
                c.server = cs.getString("server", "");
                c.world = cs.getString("world", "");
                c.permission = cs.getString("permission", "");
                categories.put(id, c);
            }
        }
        if (!warn.isEmpty()) warnings.put("categories", warn);
    }

    private void parseItems() {
        items.clear();
        warnings.remove("items");
        List<String> warn = new ArrayList<>();
        ConfigurationSection sec = itemsYml.getConfigurationSection("items");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection is = sec.getConfigurationSection(key);
                if (is == null) { warn.add(key + ": not a section"); continue; }
                String id = key.trim().toUpperCase(Locale.ROOT);
                ItemDef d = new ItemDef();
                d.id = id;
                String mat = is.getString("material", is.getString("item", "STONE"));
                Material m = Material.matchMaterial(mat == null ? "STONE" : mat);
                if (m == null || m.isAir()) { warn.add(id + ": invalid material '" + mat + "', item disabled"); m = Material.STONE; d.enabled = false; }
                d.material = m;
                d.title = color(is.getString("title", key));
                d.lore = colorList(is.getStringList("lore"));
                d.category = is.getString("category", "").trim().toUpperCase(Locale.ROOT);
                d.buyPrice = toBigDecimal(is.get("buy-price", 0));
                d.sellPrice = toBigDecimal(is.get("sell-price", 0));
                d.currency = is.getString("currency", defaultCurrency()).trim().toUpperCase(Locale.ROOT);
                d.enabled = d.enabled && is.getBoolean("enabled", true);
                d.purchasable = is.getBoolean("purchasable", true);
                d.sellable = is.getBoolean("sellable", true);
                d.protectedItem = is.getBoolean("protected", false);
                d.maxPurchase = Math.max(1, is.getInt("max-purchase", is.getInt("max-stack", 2304)));
                d.maxSell = Math.max(1, is.getInt("max-sell", is.getInt("max-stack", 2304)));
                d.stock = is.getInt("stock", -1);
                d.stockScope = is.getString("stock-scope", "");
                d.permission = is.getString("permission", "");
                d.requiredRank = is.getString("required-rank", "");
                d.scope = Scope.parse(is.getString("scope", "GLOBAL"), Scope.GLOBAL);
                d.server = is.getString("server", "");
                d.world = is.getString("world", "");
                d.customModelData = is.getInt("custom-model-data", -1);
                d.allowEnchanted = is.getBoolean("allow-enchanted", true);
                d.allowRenamed = is.getBoolean("allow-renamed", false);
                d.allowLore = is.getBoolean("allow-lore", false);
                d.allowCustomModelData = is.getBoolean("allow-custom-model-data", false);
                d.allowCustomPdc = is.getBoolean("allow-custom-pdc", false);
                ConfigurationSection ov = is.getConfigurationSection("price-overrides");
                if (ov != null) {
                    for (String srv : ov.getKeys(false)) {
                        ConfigurationSection o = ov.getConfigurationSection(srv);
                        if (o == null) continue;
                        BigDecimal b = o.contains("buy") ? toBigDecimal(o.get("buy")) : new BigDecimal(-1);
                        BigDecimal s = o.contains("sell") ? toBigDecimal(o.get("sell")) : new BigDecimal(-1);
                        d.priceOverrides.put(srv.toLowerCase(Locale.ROOT), new BigDecimal[]{b, s});
                    }
                }
                if (is.contains("price-overrides") && !is.isConfigurationSection("price-overrides")) {
                    warn.add(id + ": price-overrides must be a section");
                }
                items.put(id, d);
            }
        }
        if (!warn.isEmpty()) warnings.put("items", warn);
    }

    private void parseNetwork() {
        NetSettings n = new NetSettings();
        n.enabled = network.getBoolean("network.enabled", true);
        n.serverId = network.getString("network.server-id", "");
        n.schemaVersion = network.getInt("network.schema-version", 1);
        n.syncConfig = network.getBoolean("network.sync-config", true);
        n.reconcileSeconds = Math.max(10, network.getInt("network.reconcile-seconds", 60));
        ConfigurationSection ch = network.getConfigurationSection("network.channels");
        if (ch != null) for (String k : ch.getKeys(false)) n.channels.put(k, ch.getString(k, ""));
        if (n.channels.isEmpty()) {
            n.channels.put("item-updated", "arlcraft:shop:item-updated");
            n.channels.put("category-updated", "arlcraft:shop:category-updated");
            n.channels.put("price-updated", "arlcraft:shop:price-updated");
            n.channels.put("stock-updated", "arlcraft:shop:stock-updated");
            n.channels.put("settings-updated", "arlcraft:shop:settings-updated");
            n.channels.put("transaction", "arlcraft:shop:transaction");
            n.channels.put("cache-invalidate", "arlcraft:shop:cache-invalidate");
        }
        String table = network.getString("network.tables.configs", "arlshop_configs");
        n.tableConfigs = table != null && table.matches("[A-Za-z0-9_]+") ? table : "arlshop_configs";
        List<String> synced = network.getStringList("network.synced-files");
        if (synced.isEmpty()) Collections.addAll(n.syncedFiles, SYNCED_FILES);
        else for (String s : synced) if (isSyncedName(s)) n.syncedFiles.add(s);
        netSettings = n;
    }

    private static boolean isSyncedName(String s) {
        for (String f : SYNCED_FILES) if (f.equals(s)) return true;
        return false;
    }

    private static double finiteNonNegative(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v) || v < 0) return 0;
        return v;
    }

    /** Converts a config value (Number or String) to a non-negative BigDecimal. Never uses new BigDecimal(double). */
    private static BigDecimal toBigDecimal(Object v) {
        if (v == null) return BigDecimal.ZERO;
        BigDecimal bd;
        if (v instanceof BigDecimal) bd = (BigDecimal) v;
        else if (v instanceof Number) bd = new BigDecimal(v.toString());
        else {
            String s = String.valueOf(v).trim();
            if (s.isEmpty()) return BigDecimal.ZERO;
            try { bd = new BigDecimal(s); } catch (NumberFormatException e) { return BigDecimal.ZERO; }
        }
        if (bd.compareTo(BigDecimal.ZERO) < 0) return BigDecimal.ZERO;
        return bd;
    }

    public Map<String, List<String>> parseWarnings() { return Collections.unmodifiableMap(warnings); }

    // ------------------------------------------------------------------
    // Typed settings
    // ------------------------------------------------------------------

    public String serverNameOverride() { return config.getString("server-name", ""); }
    public String defaultCurrency() {
        String c = config.getString("default-currency", "MONEY").trim().toUpperCase(Locale.ROOT);
        return c.equals("COIN") || c.equals("CREDIT") ? c : "MONEY";
    }
    public boolean debug() { return config.getBoolean("debug", false); }

    public boolean shopEnabled() { return shop.getBoolean("shop.enabled", true); }
    public boolean buyEnabled() { return shop.getBoolean("shop.buy.enabled", true); }
    public boolean sellEnabled() { return shop.getBoolean("shop.sell.enabled", true); }
    public boolean sellHandEnabled() { return shop.getBoolean("shop.sell.sell-hand", true); }
    public boolean sellAllEnabled() { return shop.getBoolean("shop.sell.sell-all", true); }
    public boolean requireBuyConfirm() { return shop.getBoolean("shop.buy.require-confirmation", true); }
    public boolean requireSellConfirm() { return shop.getBoolean("shop.sell.require-confirmation", true); }
    public int buyMaxQuantity() { return Math.max(1, shop.getInt("shop.buy.maximum-quantity", 2304)); }
    public int cooldownSeconds() { return Math.max(0, shop.getInt("shop.transaction.cooldown", 1)); }
    public boolean logHistory() { return shop.getBoolean("shop.transaction.log-history", true); }
    public int recoveryMinAgeSeconds() { return Math.max(5, shop.getInt("shop.transaction.recovery-min-age-seconds", 30)); }
    public long maxTotalPrice() { return Math.max(1, shop.getLong("shop.transaction.maximum-total-price", 1_000_000_000L)); }
    public boolean stockEnabled() { return shop.getBoolean("shop.stock.enabled", false); }
    public String stockSyncScope() { return shop.getString("shop.stock.synchronization", "GLOBAL"); }
    public int sellAllMaxItems() { return Math.max(1, shop.getInt("shop.limits.sellall-max-items", 2304)); }
    public int historyPageSize() { return Math.max(1, Math.min(45, shop.getInt("shop.limits.history-page-size", 28))); }
    public int adminPageSize() { return Math.max(1, Math.min(45, shop.getInt("shop.limits.admin-page-size", 45))); }
    public int searchMaxResults() { return Math.max(1, Math.min(200, shop.getInt("shop.limits.search-max-results", 112))); }

    public String buyPermission() { return buy.getString("buy.require-permission", ""); }
    public int buyConfirmTimeout() { return Math.max(5, buy.getInt("buy.confirm-timeout-seconds", 60)); }
    public List<String> allowedBuyCurrencies() {
        List<String> list = buy.getStringList("buy.allowed-currencies");
        if (list.isEmpty()) list = List.of("MONEY", "COIN", "CREDIT");
        List<String> out = new ArrayList<>();
        for (String s : list) {
            String c = s.trim().toUpperCase(Locale.ROOT);
            if (c.equals("MONEY") || c.equals("COIN") || c.equals("CREDIT")) out.add(c);
        }
        return out.isEmpty() ? List.of("MONEY") : out;
    }

    public String sellPermission() { return sell.getString("sell.require-permission", ""); }
    public int sellConfirmTimeout() { return Math.max(5, sell.getInt("sell.confirm-timeout-seconds", 60)); }
    public int sellMaxQuantity() { return Math.max(1, sell.getInt("sell.maximum-quantity", 2304)); }

    public String tableTransactions() { return table("transactions", "arlshop_transactions"); }
    public String tableStock() { return table("stock", "arlshop_stock"); }
    public String tableConfigs() { return table("configs", "arlshop_configs"); }
    private String table(String key, String def) {
        String t = database.getString("database.tables." + key, def);
        return t != null && t.matches("[A-Za-z0-9_]+") ? t : def;
    }
    public int recoveryBatchSize() { return Math.max(1, Math.min(1000, database.getInt("database.recovery-batch-size", 200))); }
    public int dbMaxPageSize() { return Math.max(1, Math.min(100, database.getInt("database.max-page-size", 100))); }

    public NetSettings network() { return netSettings; }

    public void setShopValue(String path, Object value) { shop.set(path, value); saveShop(); load(); }
    public void setBuyValue(String path, Object value) { buy.set(path, value); saveBuy(); load(); }
    public void setSellValue(String path, Object value) { sell.set(path, value); saveSell(); load(); }

    // ------------------------------------------------------------------
    // Messages
    // ------------------------------------------------------------------

    public String msg(String key) {
        String raw = messages.getString(key);
        return raw == null ? key : color(raw);
    }

    public String msg(String key, String... kv) {
        return fill(msg(key), kv);
    }

    public String prefixed(String key, String... kv) {
        return color(messages.getString("prefix", "")) + fill(msg(key), kv);
    }

    public List<String> msgList(String key) {
        List<String> out = new ArrayList<>();
        for (String s : messages.getStringList(key)) out.add(color(s));
        return out;
    }

    public String dateFormat() { return messages.getString("date-format", "yyyy-MM-dd HH:mm:ss"); }

    public static String fill(String text, String... kv) {
        if (text == null) return "";
        String s = text;
        for (int i = 0; i + 1 < kv.length; i += 2) {
            s = s.replace("%" + kv[i] + "%", kv[i + 1] == null ? "" : kv[i + 1]);
        }
        return s;
    }

    public static String color(String s) {
        return s == null ? "" : ChatColor.translateAlternateColorCodes('&', s);
    }

    private static List<String> colorList(List<String> in) {
        List<String> out = new ArrayList<>();
        if (in != null) for (String s : in) out.add(color(s));
        return out;
    }

    // ------------------------------------------------------------------
    // Categories and items
    // ------------------------------------------------------------------

    public Map<String, CategoryDef> categories() { return Collections.unmodifiableMap(categories); }
    public Map<String, ItemDef> items() { return Collections.unmodifiableMap(items); }
    public CategoryDef category(String id) { return id == null ? null : categories.get(id.trim().toUpperCase(Locale.ROOT)); }
    public ItemDef item(String id) { return id == null ? null : items.get(id.trim().toUpperCase(Locale.ROOT)); }

    public List<CategoryDef> sortedCategories() {
        List<CategoryDef> list = new ArrayList<>(categories.values());
        list.sort((a, b) -> {
            int pa = a.effectivePosition(), pb = b.effectivePosition();
            if (pa != pb) return Integer.compare(pa, pb);
            return a.id.compareTo(b.id);
        });
        return list;
    }

    public List<ItemDef> itemsInCategory(String categoryId) {
        List<ItemDef> out = new ArrayList<>();
        if (categoryId == null) return out;
        String cat = categoryId.trim().toUpperCase(Locale.ROOT);
        for (ItemDef d : items.values()) if (cat.equals(d.category)) out.add(d);
        out.sort((a, b) -> a.id.compareTo(b.id));
        return out;
    }

    public List<ItemDef> sellCandidates() {
        return new ArrayList<>(items.values());
    }

    // --- edits ---

    public boolean createCategory(String id, Material icon, String title) {
        String key = normalizeId(id);
        if (key == null || categories.containsKey(key)) return false;
        String base = "categories." + key + ".";
        categoriesYml.set(base + "title", title);
        categoriesYml.set(base + "icon", icon.name());
        categoriesYml.set(base + "lore", new ArrayList<String>());
        categoriesYml.set(base + "slot", -1);
        categoriesYml.set(base + "page", 0);
        int next = 0;
        for (CategoryDef c : categories.values()) next = Math.max(next, c.position + 1);
        categoriesYml.set(base + "position", next);
        categoriesYml.set(base + "enabled", true);
        categoriesYml.set(base + "scope", "GLOBAL");
        categoriesYml.set(base + "server", "");
        categoriesYml.set(base + "world", "");
        categoriesYml.set(base + "permission", "");
        save(categoriesYml, "categories.yml");
        load();
        return true;
    }

    public boolean deleteCategory(String id) {
        String key = id == null ? "" : id.trim().toUpperCase(Locale.ROOT);
        if (!categories.containsKey(key)) return false;
        categoriesYml.set("categories." + key, null);
        save(categoriesYml, "categories.yml");
        load();
        return true;
    }

    public boolean setCategoryValue(String id, String path, Object value) {
        String key = id == null ? "" : id.trim().toUpperCase(Locale.ROOT);
        if (!categories.containsKey(key)) return false;
        categoriesYml.set("categories." + key + "." + path, value);
        save(categoriesYml, "categories.yml");
        load();
        return true;
    }

    public boolean createItem(String id, Material material, String category) {
        String key = normalizeId(id);
        if (key == null || items.containsKey(key)) return false;
        String base = "items." + key + ".";
        itemsYml.set(base + "material", material.name());
        itemsYml.set(base + "title", "&f" + key);
        itemsYml.set(base + "lore", new ArrayList<String>());
        itemsYml.set(base + "category", category == null ? "" : category.trim().toUpperCase(Locale.ROOT));
        itemsYml.set(base + "buy-price", 0.0);
        itemsYml.set(base + "sell-price", 0.0);
        itemsYml.set(base + "currency", defaultCurrency());
        itemsYml.set(base + "enabled", true);
        itemsYml.set(base + "purchasable", true);
        itemsYml.set(base + "sellable", true);
        itemsYml.set(base + "protected", false);
        itemsYml.set(base + "max-purchase", 64);
        itemsYml.set(base + "max-sell", 64);
        itemsYml.set(base + "stock", -1);
        itemsYml.set(base + "stock-scope", "");
        itemsYml.set(base + "permission", "");
        itemsYml.set(base + "required-rank", "");
        itemsYml.set(base + "scope", "GLOBAL");
        itemsYml.set(base + "server", "");
        itemsYml.set(base + "world", "");
        itemsYml.set(base + "custom-model-data", -1);
        itemsYml.set(base + "allow-enchanted", true);
        itemsYml.set(base + "allow-renamed", false);
        itemsYml.set(base + "allow-lore", false);
        itemsYml.set(base + "allow-custom-model-data", false);
        itemsYml.set(base + "allow-custom-pdc", false);
        save(itemsYml, "items.yml");
        load();
        return true;
    }

    public boolean deleteItem(String id) {
        String key = id == null ? "" : id.trim().toUpperCase(Locale.ROOT);
        if (!items.containsKey(key)) return false;
        itemsYml.set("items." + key, null);
        save(itemsYml, "items.yml");
        load();
        return true;
    }

    public boolean setItemValue(String id, String path, Object value) {
        String key = id == null ? "" : id.trim().toUpperCase(Locale.ROOT);
        if (!items.containsKey(key)) return false;
        itemsYml.set("items." + key + "." + path, value);
        save(itemsYml, "items.yml");
        load();
        return true;
    }

    public static String normalizeId(String id) {
        if (id == null) return null;
        String key = id.trim().toUpperCase(Locale.ROOT);
        return key.matches("[A-Z0-9_]{1,48}") ? key : null;
    }

    // ------------------------------------------------------------------
    // GUI helpers
    // ------------------------------------------------------------------

    public record Screen(String title, int size, List<Integer> slots, boolean fill) { }

    public Screen screen(String name) {
        String base = "gui.screens." + name + ".";
        int size = gui.getInt(base + "size", 54);
        if (size < 9 || size > 54 || size % 9 != 0) size = 54;
        String title = gui.getString(base + "title", "&8ArlShop");
        List<Integer> slots = cleanSlots(gui.getIntegerList(base + "content-slots"), size);
        List<Integer> cats = cleanSlots(gui.getIntegerList(base + "category-slots"), size);
        if (!cats.isEmpty()) slots = cats;
        if (slots.isEmpty()) {
            for (int s = 0; s < size; s++) slots.add(s);
        }
        return new Screen(title, size, slots, gui.getBoolean(base + "fill", true));
    }

    private static List<Integer> cleanSlots(List<Integer> in, int size) {
        List<Integer> out = new ArrayList<>();
        if (in == null) return out;
        for (Integer s : in) if (s != null && s >= 0 && s < size && !out.contains(s)) out.add(s);
        return out;
    }

    public int nav(String key, int fallback) {
        return gui.getInt("gui.navigation." + key, fallback);
    }

    public int guiInt(String path, int fallback) {
        return gui.getInt(path, fallback);
    }

    public ItemStack borderItem() {
        return button("fill");
    }

    /** Builds a GUI button from gui.yml (never hardcoded text). */
    public ItemStack button(String key, String... kv) {
        String base = "gui.items." + key + ".";
        Material mat = Material.matchMaterial(gui.getString(base + "material", "BARRIER"));
        if (mat == null || mat.isAir()) mat = Material.BARRIER;
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            String name = fill(color(gui.getString(base + "name", "&c" + key)), kv);
            meta.setDisplayName(name);
            List<String> lore = new ArrayList<>();
            for (String s : gui.getStringList(base + "lore")) lore.add(fill(color(s), kv));
            if (!lore.isEmpty()) meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    /** Builds an item icon with the given material, display name and lore. */
    public static ItemStack icon(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat == null ? Material.PAPER : mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (name != null) meta.setDisplayName(name);
            if (lore != null && !lore.isEmpty()) meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    public String formatTime(long millis) {
        if (millis <= 0) return "-";
        try {
            return new java.text.SimpleDateFormat(dateFormat()).format(new java.util.Date(millis));
        } catch (Exception e) {
            return String.valueOf(millis);
        }
    }

    public String itemTitle(ItemDef d) {
        return d.title == null || d.title.isBlank() ? d.id : d.title;
    }

    public Map<String, String> debugSummary() {
        Map<String, String> m = new TreeMap<>();
        m.put("categories", String.valueOf(categories.size()));
        m.put("items", String.valueOf(items.size()));
        m.put("shopEnabled", String.valueOf(shopEnabled()));
        return m;
    }
}

package com.arlcraft.shop.gui;

import com.arlcraft.gui.api.ArlGUIAPI;
import com.arlcraft.gui.core.GuiInstance;
import com.arlcraft.shop.ArlShop;
import com.arlcraft.shop.config.ShopConfig;
import com.arlcraft.shop.model.CategoryDef;
import com.arlcraft.shop.model.ItemDef;
import com.arlcraft.shop.model.TxRecord;
import com.arlcraft.shop.net.ShopNetworkEvent;
import com.arlcraft.shop.service.ShopService.SellEntry;
import com.arlcraft.shop.service.ShopService.SellAllPlan;
import com.arlcraft.shop.service.ShopService;
import com.arlcraft.shop.storage.ShopRepository;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** ArlGUI based admin screens. Every action checks its own permission on the backend. */
public final class AdminShopGui {

    private final ArlShop plugin;
    private final AtomicLong seq = new AtomicLong();
    private final Map<UUID, ShopRepository.Filter> txFilter = new HashMap<>();

    public AdminShopGui(ArlShop plugin) { this.plugin = plugin; }

    private ShopService service() { return plugin.service(); }
    private ShopConfig cfg() { return plugin.config(); }

    private ArlGUIAPI api(Player p) {
        ArlGUIAPI api = ArlGUIAPI.get();
        if (api == null || !api.isReady()) {
            p.sendMessage(ShopConfig.color("&cArlGUI is not available. Install ArlGUI to use the admin GUI."));
            return null;
        }
        return api;
    }

    public boolean require(Player p, String perm) {
        if (p.hasPermission(perm)) return true;
        service().send(p, "no-permission");
        return false;
    }

    private GuiInstance create(ArlGUIAPI api, Player p, String title) {
        ShopConfig.Screen sc = cfg().screen("admin");
        GuiInstance gui = api.createGui("arlshop:admin:" + p.getUniqueId() + ":" + seq.incrementAndGet(), sc.size(), title);
        if (sc.fill()) {
            ItemStack fill = cfg().borderItem();
            for (int s = 0; s < sc.size(); s++) gui.setItem(s, fill);
        }
        return gui;
    }

    private void open(Player p, GuiInstance gui) {
        gui.setCloseHandler(s -> {
            ArlGUIAPI a = ArlGUIAPI.get();
            if (a != null) a.unregister(gui.getId());
        });
        api(p).open(p, gui);
    }

    private void button(GuiInstance gui, int slot, String key, Consumer<Player> action, String... kv) {
        gui.setItem(slot, cfg().button(key, kv), (p, e) -> {
            e.setCancelled(true);
            if (action != null) action.accept(p);
        });
    }

    private void item(GuiInstance gui, int slot, ItemStack item, Consumer<Player> action) {
        gui.setItem(slot, item, (p, e) -> {
            e.setCancelled(true);
            if (action != null) action.accept(p);
        });
    }

    private void nav(GuiInstance gui, Runnable back, Runnable refresh) {
        int size = cfg().screen("admin").size();
        int b = cfg().nav("back-slot", 45);
        if (b >= 0 && b < size && back != null) button(gui, b, "back", pl -> back.run());
        int c = cfg().nav("close-slot", 49);
        if (c >= 0 && c < size) button(gui, c, "close", Player::closeInventory);
        int r = cfg().nav("refresh-slot", 53);
        if (r >= 0 && r < size && refresh != null) button(gui, r, "refresh", pl -> refresh.run());
    }

    private void pager(GuiInstance gui, int page, int pages, Consumer<Integer> go) {
        int size = cfg().screen("admin").size();
        if (page > 1) {
            int ps = cfg().nav("prev-slot", 48);
            if (ps >= 0 && ps < size) button(gui, ps, "prev", pl -> go.accept(page - 1), "page", String.valueOf(page - 1), "pages", String.valueOf(pages));
        }
        if (page < pages) {
            int ns = cfg().nav("next-slot", 50);
            if (ns >= 0 && ns < size) button(gui, ns, "next", pl -> go.accept(page + 1), "page", String.valueOf(page + 1), "pages", String.valueOf(pages));
        }
    }

    private void ask(Player p, String promptKey, Consumer<String> handler) {
        p.closeInventory();
        p.sendMessage(cfg().prefixed(promptKey));
        plugin.chatInput().request(p, text -> {
            if (text == null || text.trim().equalsIgnoreCase("cancel")) {
                p.sendMessage(cfg().prefixed("input-cancelled"));
                return;
            }
            handler.accept(text.trim());
        });
    }

    private void ask(Player p, String promptKey, String k, String v, Consumer<String> handler) {
        p.closeInventory();
        p.sendMessage(cfg().prefixed(promptKey, k, v));
        plugin.chatInput().request(p, text -> {
            if (text == null || text.trim().equalsIgnoreCase("cancel")) {
                p.sendMessage(cfg().prefixed("input-cancelled"));
                return;
            }
            handler.accept(text.trim());
        });
    }

    private static int parseInt(String s) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return Integer.MIN_VALUE; }
    }

    private static double parseDouble(String s) {
        try {
            double v = Double.parseDouble(s.trim());
            return Double.isNaN(v) || Double.isInfinite(v) ? -1 : v;
        } catch (Exception e) { return -1; }
    }

    private static List<String> splitLines(String text) {
        List<String> out = new ArrayList<>();
        for (String s : text.split("\\|")) if (!s.trim().isEmpty()) out.add("&7" + s.trim());
        return out;
    }

    // ------------------------------------------------------------------
    // Dashboard
    // ------------------------------------------------------------------

    public void openDashboard(Player p) {
        if (!require(p, "arlshop.admin.gui")) return;
        if (api(p) == null) return;
        service().statsAsync(st -> service().main(() -> buildDashboard(p, st)));
    }

    private void buildDashboard(Player p, ShopRepository.Stats st) {
        ArlGUIAPI api = api(p);
        if (api == null) return;
        GuiInstance gui = create(api, p, cfg().screen("admin").title());
        gui.setItem(4, cfg().button("dashboard-stats",
                "categories", String.valueOf(cfg().categories().size()),
                "items", String.valueOf(cfg().items().size()),
                "transactions", String.valueOf(st.total()),
                "buys", String.valueOf(st.buys()),
                "sells", String.valueOf(st.sells()),
                "buy_revenue", String.valueOf(st.buyRevenue()),
                "sell_payout", String.valueOf(st.sellPayout()),
                "open", String.valueOf(cfg().shopEnabled())));
        int c = cfg().guiInt("gui.admin.dashboard-slots.categories", 11);
        button(gui, c, "admin-category", pl -> { if (require(pl, "arlshop.admin.category")) openCategories(pl, 1); });
        int i = cfg().guiInt("gui.admin.dashboard-slots.items", 13);
        button(gui, i, "admin-item", pl -> { if (require(pl, "arlshop.admin.item")) openItems(pl, 1); });
        int s = cfg().guiInt("gui.admin.dashboard-slots.stock", 15);
        button(gui, s, "admin-stock", pl -> { if (require(pl, "arlshop.admin.stock")) openStock(pl, 1); });
        int t = cfg().guiInt("gui.admin.dashboard-slots.transactions", 17);
        button(gui, t, "admin-history", pl -> { if (require(pl, "arlshop.admin.history")) openTransactions(pl, 1, new ShopRepository.Filter(null, null, null, null)); });
        int set = cfg().guiInt("gui.admin.dashboard-slots.settings", 19);
        button(gui, set, "admin-settings", pl -> { if (require(pl, "arlshop.admin.gui")) openSettings(pl); });
        int rel = cfg().guiInt("gui.admin.dashboard-slots.reload", 21);
        button(gui, rel, "admin-reload", pl -> {
            if (!require(pl, "arlshop.admin.reload")) return;
            plugin.reloadAll(true, ShopNetworkEvent.SETTINGS_UPDATED);
            buildDashboard(pl, st);
        });
        int close = cfg().guiInt("gui.admin.dashboard-slots.close", 23);
        button(gui, close, "close", Player::closeInventory);
        open(p, gui);
    }

    // ------------------------------------------------------------------
    // Categories
    // ------------------------------------------------------------------

    public void openCategories(Player p, int page) {
        if (!require(p, "arlshop.admin.category")) return;
        ArlGUIAPI api = api(p);
        if (api == null) return;
        List<CategoryDef> cats = cfg().sortedCategories();
        ShopConfig.Screen sc = cfg().screen("admin");
        List<Integer> slots = sc.slots();
        int per = slots.size();
        int pages = Math.max(1, (cats.size() + per - 1) / per);
        int pg = Math.max(1, Math.min(page, pages));
        GuiInstance gui = create(api, p, cfg().screen("admin").title() + " &7- Categories " + pg + "/" + pages);
        for (int i = 0; i < per; i++) {
            int idx = (pg - 1) * per + i;
            if (idx >= cats.size()) break;
            CategoryDef c = cats.get(idx);
            ItemStack icon = cfg().button("admin-category-entry", "category", c.title,
                    "enabled", String.valueOf(c.enabled), "slot", c.slot < 0 ? "auto" : String.valueOf(c.slot),
                    "page", c.page <= 0 ? "auto" : String.valueOf(c.page), "position", String.valueOf(c.position));
            item(gui, slots.get(i), icon, pl -> { if (require(pl, "arlshop.admin.category")) openCategoryEditor(pl, c.id); });
        }
        int createSlot = 47;
        button(gui, createSlot, "admin-create", pl -> {
            if (!require(pl, "arlshop.admin.category")) return;
            ask(pl, "prompt-new-category", text -> {
                if (!require(pl, "arlshop.admin.category")) return;
                String[] parts = text.split("\\s+", 3);
                if (parts.length < 2) { pl.sendMessage(cfg().prefixed("input-failed", "error", cfg().msg("usage-admin"))); return; }
                String id = ShopConfig.normalizeId(parts[0]);
                if (id == null) { pl.sendMessage(cfg().prefixed("input-invalid-id")); return; }
                Material mat = Material.matchMaterial(parts[1].toUpperCase());
                if (mat == null || mat.isAir()) { pl.sendMessage(cfg().prefixed("input-invalid-material")); return; }
                String title = parts.length > 2 ? "&f" + parts[1] + " &7- " + parts[2] : "&f" + id;
                if (title.isEmpty()) title = "&f" + id;
                if (!cfg().createCategory(id, mat, title)) { pl.sendMessage(cfg().prefixed("input-failed", "error", "exists")); return; }
                plugin.reloadAll(true, ShopNetworkEvent.CATEGORY_UPDATED);
                pl.sendMessage(cfg().prefixed("category-created", "id", id));
                openCategories(pl, 1);
            });
        });
        nav(gui, () -> openDashboard(p), () -> openCategories(p, pg));
        pager(gui, pg, pages, n -> openCategories(p, n));
        open(p, gui);
    }

    public void openCategoryEditor(Player p, String id) {
        if (!require(p, "arlshop.admin.category")) return;
        CategoryDef c = cfg().category(id);
        if (c == null) { openCategories(p, 1); return; }
        ArlGUIAPI api = api(p);
        if (api == null) return;
        GuiInstance gui = create(api, p, cfg().screen("admin").title() + " &7- " + c.id);
        gui.setItem(4, cfg().button("editor-info", "label", "Category", "id", c.id, "value", c.title));
        button(gui, 11, "toggle", pl -> {
            if (!require(pl, "arlshop.admin.category")) return;
            cfg().setCategoryValue(c.id, "enabled", !c.enabled);
            plugin.reloadAll(true, ShopNetworkEvent.CATEGORY_UPDATED);
            openCategoryEditor(pl, c.id);
        }, "label", "Enabled", "value", String.valueOf(c.enabled));
        button(gui, 12, "action", pl -> {
            if (!require(pl, "arlshop.admin.category")) return;
            ask(pl, "prompt-category-icon", text -> {
                if (!require(pl, "arlshop.admin.category")) return;
                Material mat = Material.matchMaterial(text.toUpperCase());
                if (mat == null || mat.isAir()) { pl.sendMessage(cfg().prefixed("input-invalid-material")); return; }
                cfg().setCategoryValue(id, "icon", mat.name());
                plugin.reloadAll(true, ShopNetworkEvent.CATEGORY_UPDATED);
                openCategoryEditor(pl, id);
            });
        }, "label", "Icon", "value", c.icon.name());
        button(gui, 13, "action", pl -> {
            if (!require(pl, "arlshop.admin.category")) return;
            ask(pl, "prompt-category-title", text -> {
                if (!require(pl, "arlshop.admin.category")) return;
                cfg().setCategoryValue(id, "title", text);
                plugin.reloadAll(true, ShopNetworkEvent.CATEGORY_UPDATED);
                pl.sendMessage(cfg().prefixed("category-updated", "id", id));
                openCategoryEditor(pl, id);
            });
        }, "label", "Title", "value", c.title);
        button(gui, 14, "action", pl -> {
            if (!require(pl, "arlshop.admin.category")) return;
            ask(pl, "prompt-category-lore", text -> {
                if (!require(pl, "arlshop.admin.category")) return;
                cfg().setCategoryValue(id, "lore", splitLines(text));
                plugin.reloadAll(true, ShopNetworkEvent.CATEGORY_UPDATED);
                openCategoryEditor(pl, id);
            });
        }, "label", "Lore", "value", String.valueOf(c.lore.size()) + " line(s)");
        button(gui, 15, "action", pl -> {
            if (!require(pl, "arlshop.admin.category")) return;
            ask(pl, "prompt-slot", text -> {
                if (!require(pl, "arlshop.admin.category")) return;
                int v = parseInt(text);
                if (v < -1 || v > 53) { pl.sendMessage(cfg().prefixed("input-invalid-number")); return; }
                cfg().setCategoryValue(id, "slot", v);
                plugin.reloadAll(true, ShopNetworkEvent.CATEGORY_UPDATED);
                openCategoryEditor(pl, id);
            });
        }, "label", "Slot", "value", c.slot < 0 ? "auto" : String.valueOf(c.slot));
        button(gui, 16, "action", pl -> {
            if (!require(pl, "arlshop.admin.category")) return;
            ask(pl, "prompt-page", text -> {
                if (!require(pl, "arlshop.admin.category")) return;
                int v = parseInt(text);
                if (v < 0) { pl.sendMessage(cfg().prefixed("input-invalid-number")); return; }
                cfg().setCategoryValue(id, "page", v);
                plugin.reloadAll(true, ShopNetworkEvent.CATEGORY_UPDATED);
                openCategoryEditor(pl, id);
            });
        }, "label", "Page", "value", c.page <= 0 ? "auto" : String.valueOf(c.page));
        button(gui, 17, "action", pl -> {
            if (!require(pl, "arlshop.admin.category")) return;
            ask(pl, "prompt-position", text -> {
                if (!require(pl, "arlshop.admin.category")) return;
                int v = parseInt(text);
                if (v < 0) { pl.sendMessage(cfg().prefixed("input-invalid-number")); return; }
                cfg().setCategoryValue(id, "position", v);
                plugin.reloadAll(true, ShopNetworkEvent.CATEGORY_UPDATED);
                openCategoryEditor(pl, id);
            });
        }, "label", "Position", "value", String.valueOf(c.position));
        button(gui, 22, "admin-delete", pl -> {
            if (!require(pl, "arlshop.admin.category")) return;
            ask(pl, "prompt-delete-confirm", "target", "category " + id, text -> {
                if (!require(pl, "arlshop.admin.category")) return;
                if (!text.equalsIgnoreCase("delete")) { pl.sendMessage(cfg().prefixed("input-cancelled")); return; }
                cfg().deleteCategory(id);
                plugin.reloadAll(true, ShopNetworkEvent.CATEGORY_UPDATED);
                pl.sendMessage(cfg().prefixed("category-deleted", "id", id));
                openCategories(pl, 1);
            });
        }, "target", "category " + id);
        nav(gui, () -> openCategories(p, 1), () -> openCategoryEditor(p, id));
        open(p, gui);
    }

    // ------------------------------------------------------------------
    // Items
    // ------------------------------------------------------------------

    public void openItems(Player p, int page) {
        if (!require(p, "arlshop.admin.item")) return;
        ArlGUIAPI api = api(p);
        if (api == null) return;
        List<ItemDef> items = new ArrayList<>(cfg().items().values());
        items.sort((a, b) -> a.id.compareTo(b.id));
        ShopConfig.Screen sc = cfg().screen("admin");
        List<Integer> slots = sc.slots();
        int per = slots.size();
        int pages = Math.max(1, (items.size() + per - 1) / per);
        int pg = Math.max(1, Math.min(page, pages));
        GuiInstance gui = create(api, p, cfg().screen("admin").title() + " &7- Items " + pg + "/" + pages);
        for (int i = 0; i < per; i++) {
            int idx = (pg - 1) * per + i;
            if (idx >= items.size()) break;
            ItemDef d = items.get(idx);
            ItemStack icon = cfg().button("admin-item-entry", "item", cfg().itemTitle(d) + " &8(" + d.id + ")",
                    "category", d.category, "buy", fmt(service().buyPrice(d)), "sell", fmt(service().sellPrice(d)),
                    "currency", service().currency(d), "stock", d.stock < 0 ? "unlimited" : String.valueOf(d.stock),
                    "enabled", String.valueOf(d.enabled));
            item(gui, slots.get(i), icon, pl -> { if (require(pl, "arlshop.admin.item")) openItemEditor(pl, d.id); });
        }
        button(gui, 47, "admin-create", pl -> {
            if (!require(pl, "arlshop.admin.item")) return;
            ask(pl, "prompt-new-item", text -> {
                if (!require(pl, "arlshop.admin.item")) return;
                String[] parts = text.split("\\s+");
                if (parts.length < 3) { pl.sendMessage(cfg().prefixed("input-failed", "error", cfg().msg("usage-admin"))); return; }
                String id = ShopConfig.normalizeId(parts[0]);
                if (id == null) { pl.sendMessage(cfg().prefixed("input-invalid-id")); return; }
                Material mat = Material.matchMaterial(parts[1].toUpperCase());
                if (mat == null || mat.isAir()) { pl.sendMessage(cfg().prefixed("input-invalid-material")); return; }
                String cat = parts[2].toUpperCase();
                if (cfg().category(cat) == null) { pl.sendMessage(cfg().prefixed("unknown-item", "item", cat)); return; }
                if (!cfg().createItem(id, mat, cat)) { pl.sendMessage(cfg().prefixed("input-failed", "error", "exists")); return; }
                plugin.reloadAll(true, ShopNetworkEvent.ITEM_UPDATED);
                pl.sendMessage(cfg().prefixed("item-created", "id", id));
                openItemEditor(pl, id);
            });
        });
        nav(gui, () -> openDashboard(p), () -> openItems(p, pg));
        pager(gui, pg, pages, n -> openItems(p, n));
        open(p, gui);
    }

    public void openItemEditor(Player p, String id) {
        if (!require(p, "arlshop.admin.item")) return;
        ItemDef d = cfg().item(id);
        if (d == null) { openItems(p, 1); return; }
        ArlGUIAPI api = api(p);
        if (api == null) return;
        GuiInstance gui = create(api, p, cfg().screen("admin").title() + " &7- " + d.id);
        gui.setItem(4, cfg().button("editor-info", "label", "Item", "id", d.id, "value", cfg().itemTitle(d)));
        button(gui, 10, "toggle", pl -> {
            if (!require(pl, "arlshop.admin.item")) return;
            cfg().setItemValue(id, "enabled", !d.enabled);
            plugin.reloadAll(true, ShopNetworkEvent.ITEM_UPDATED);
            openItemEditor(pl, id);
        }, "label", "Enabled", "value", String.valueOf(d.enabled));
        button(gui, 11, "toggle", pl -> {
            if (!require(pl, "arlshop.admin.item")) return;
            cfg().setItemValue(id, "purchasable", !d.purchasable);
            plugin.reloadAll(true, ShopNetworkEvent.ITEM_UPDATED);
            openItemEditor(pl, id);
        }, "label", "Purchasable", "value", String.valueOf(d.purchasable));
        button(gui, 12, "toggle", pl -> {
            if (!require(pl, "arlshop.admin.item")) return;
            cfg().setItemValue(id, "sellable", !d.sellable);
            plugin.reloadAll(true, ShopNetworkEvent.ITEM_UPDATED);
            openItemEditor(pl, id);
        }, "label", "Sellable", "value", String.valueOf(d.sellable));
        button(gui, 13, "toggle", pl -> {
            if (!require(pl, "arlshop.admin.item")) return;
            cfg().setItemValue(id, "protected", !d.protectedItem);
            plugin.reloadAll(true, ShopNetworkEvent.ITEM_UPDATED);
            openItemEditor(pl, id);
        }, "label", "Protected", "value", String.valueOf(d.protectedItem));
        button(gui, 19, "action", pl -> {
            if (!require(pl, "arlshop.admin.price")) return;
            ask(pl, "prompt-buy-price", text -> {
                if (!require(pl, "arlshop.admin.price")) return;
                java.math.BigDecimal v;
                try { v = new java.math.BigDecimal(text.trim()); } catch (NumberFormatException e) { pl.sendMessage(cfg().prefixed("input-invalid-number")); return; }
                if (v.compareTo(java.math.BigDecimal.ZERO) < 0) { pl.sendMessage(cfg().prefixed("input-invalid-number")); return; }
                cfg().setItemValue(id, "buy-price", v.toPlainString());
                plugin.reloadAll(true, ShopNetworkEvent.PRICE_UPDATED);
                pl.sendMessage(cfg().prefixed("price-set", "id", id));
                openItemEditor(pl, id);
            });
        }, "label", "Buy price", "value", fmt(d.buyPrice));
        button(gui, 20, "action", pl -> {
            if (!require(pl, "arlshop.admin.price")) return;
            ask(pl, "prompt-sell-price", text -> {
                if (!require(pl, "arlshop.admin.price")) return;
                java.math.BigDecimal v;
                try { v = new java.math.BigDecimal(text.trim()); } catch (NumberFormatException e) { pl.sendMessage(cfg().prefixed("input-invalid-number")); return; }
                if (v.compareTo(java.math.BigDecimal.ZERO) < 0) { pl.sendMessage(cfg().prefixed("input-invalid-number")); return; }
                cfg().setItemValue(id, "sell-price", v.toPlainString());
                plugin.reloadAll(true, ShopNetworkEvent.PRICE_UPDATED);
                pl.sendMessage(cfg().prefixed("price-set", "id", id));
                openItemEditor(pl, id);
            });
        }, "label", "Sell price", "value", fmt(d.sellPrice));
        button(gui, 21, "action", pl -> {
            if (!require(pl, "arlshop.admin.stock")) return;
            ask(pl, "prompt-stock", text -> {
                if (!require(pl, "arlshop.admin.stock")) return;
                int v = parseInt(text);
                if (v < -1) { pl.sendMessage(cfg().prefixed("input-invalid-number")); return; }
                cfg().setItemValue(id, "stock", v);
                ItemDef fresh = cfg().item(id);
                String key = service().stockKey(fresh, pl);
                service().async(() -> {
                    if (v >= 0) plugin.repo().setStock(id, key, v, v);
                    plugin.network().publish(ShopNetworkEvent.STOCK_UPDATED, Map.of("item", id));
                    service().main(() -> {
                        service().invalidateStockCache();
                        pl.sendMessage(cfg().prefixed("stock-set", "id", id, "stock", v < 0 ? "unlimited" : String.valueOf(v)));
                        openItemEditor(pl, id);
                    });
                });
            });
        }, "label", "Stock", "value", d.stock < 0 ? "unlimited" : String.valueOf(d.stock));
        button(gui, 22, "action", pl -> {
            if (!require(pl, "arlshop.admin.item")) return;
            ask(pl, "prompt-max-purchase", text -> {
                if (!require(pl, "arlshop.admin.item")) return;
                int v = parseInt(text);
                if (v < 1) { pl.sendMessage(cfg().prefixed("input-invalid-number")); return; }
                cfg().setItemValue(id, "max-purchase", v);
                plugin.reloadAll(true, ShopNetworkEvent.ITEM_UPDATED);
                openItemEditor(pl, id);
            });
        }, "label", "Max purchase", "value", String.valueOf(d.maxPurchase));
        button(gui, 23, "action", pl -> {
            if (!require(pl, "arlshop.admin.item")) return;
            ask(pl, "prompt-permission", text -> {
                if (!require(pl, "arlshop.admin.item")) return;
                String v = text.equalsIgnoreCase("none") ? "" : text;
                cfg().setItemValue(id, "permission", v);
                plugin.reloadAll(true, ShopNetworkEvent.ITEM_UPDATED);
                openItemEditor(pl, id);
            });
        }, "label", "Permission", "value", d.permission == null || d.permission.isBlank() ? "none" : d.permission);
        button(gui, 24, "action", pl -> {
            if (!require(pl, "arlshop.admin.item")) return;
            ask(pl, "prompt-rank", text -> {
                if (!require(pl, "arlshop.admin.item")) return;
                String v = text.equalsIgnoreCase("none") ? "" : text;
                cfg().setItemValue(id, "required-rank", v);
                plugin.reloadAll(true, ShopNetworkEvent.ITEM_UPDATED);
                openItemEditor(pl, id);
            });
        }, "label", "Required rank", "value", d.requiredRank == null || d.requiredRank.isBlank() ? "none" : d.requiredRank);
        button(gui, 25, "action", pl -> {
            if (!require(pl, "arlshop.admin.item")) return;
            ask(pl, "prompt-item-category", text -> {
                if (!require(pl, "arlshop.admin.item")) return;
                String v = text.toUpperCase();
                if (cfg().category(v) == null) { pl.sendMessage(cfg().prefixed("unknown-item", "item", v)); return; }
                cfg().setItemValue(id, "category", v);
                plugin.reloadAll(true, ShopNetworkEvent.ITEM_UPDATED);
                openItemEditor(pl, id);
            });
        }, "label", "Category", "value", d.category);
        button(gui, 31, "admin-delete", pl -> {
            if (!require(pl, "arlshop.admin.item")) return;
            ask(pl, "prompt-delete-confirm", "target", "item " + id, text -> {
                if (!require(pl, "arlshop.admin.item")) return;
                if (!text.equalsIgnoreCase("delete")) { pl.sendMessage(cfg().prefixed("input-cancelled")); return; }
                cfg().deleteItem(id);
                plugin.reloadAll(true, ShopNetworkEvent.ITEM_UPDATED);
                pl.sendMessage(cfg().prefixed("item-deleted", "id", id));
                openItems(pl, 1);
            });
        }, "target", "item " + id);
        nav(gui, () -> openItems(p, 1), () -> openItemEditor(p, id));
        open(p, gui);
    }

    // ------------------------------------------------------------------
    // Stock
    // ------------------------------------------------------------------

    public void openStock(Player p, int page) {
        if (!require(p, "arlshop.admin.stock")) return;
        ArlGUIAPI api = api(p);
        if (api == null) return;
        List<ItemDef> limited = new ArrayList<>();
        for (ItemDef d : cfg().items().values()) if (d.isStockLimited()) limited.add(d);
        limited.sort((a, b) -> a.id.compareTo(b.id));
        service().prefetchStocks(limited, p, () -> buildStock(p, limited, page));
    }

    private void buildStock(Player p, List<ItemDef> limited, int page) {
        ArlGUIAPI api = api(p);
        if (api == null) return;
        ShopConfig.Screen sc = cfg().screen("admin");
        List<Integer> slots = sc.slots();
        int per = slots.size();
        int pages = Math.max(1, (limited.size() + per - 1) / per);
        int pg = Math.max(1, Math.min(page, pages));
        GuiInstance gui = create(api, p, cfg().screen("admin").title() + " &7- Stock " + pg + "/" + pages);
        if (limited.isEmpty() && pg == 1) {
            service().send(p, "stock-none-configured");
        }
        for (int i = 0; i < per; i++) {
            int idx = (pg - 1) * per + i;
            if (idx >= limited.size()) break;
            ItemDef d = limited.get(idx);
            int cached = service().cachedStock(d, p);
            ItemStack icon = cfg().button("admin-stock-entry", "item", cfg().itemTitle(d) + " &8(" + d.id + ")",
                    "stock", cached < 0 ? "..." : String.valueOf(cached), "scope", service().stockKey(d, p));
            item(gui, slots.get(i), icon, pl -> {
                if (!require(pl, "arlshop.admin.stock")) return;
                ask(pl, "prompt-stock", text -> {
                    if (!require(pl, "arlshop.admin.stock")) return;
                    int v = parseInt(text);
                    if (v < 0) { pl.sendMessage(cfg().prefixed("input-invalid-number")); return; }
                    String key = service().stockKey(d, pl);
                    service().async(() -> {
                        plugin.repo().setStock(d.id, key, v, d.stock);
                        plugin.network().publish(ShopNetworkEvent.STOCK_UPDATED, Map.of("item", d.id));
                        service().main(() -> {
                            service().invalidateStockCache();
                            pl.sendMessage(cfg().prefixed("stock-set", "id", d.id, "stock", String.valueOf(v)));
                            openStock(pl, pg);
                        });
                    });
                });
            });
        }
        nav(gui, () -> openDashboard(p), () -> openStock(p, pg));
        pager(gui, pg, pages, n -> openStock(p, n));
        open(p, gui);
    }

    // ------------------------------------------------------------------
    // Transactions
    // ------------------------------------------------------------------

    public void openTransactions(Player p, int page, ShopRepository.Filter filter) {
        if (!require(p, "arlshop.admin.history")) return;
        txFilter.put(p.getUniqueId(), filter);
        int[] pages = {1};
        int size = 28;
        service().history(filter, page, size, rows -> buildTransactions(p, rows, page, pages[0], filter), tp -> pages[0] = tp);
    }

    private void buildTransactions(Player p, List<TxRecord> rows, int page, int pages, ShopRepository.Filter filter) {
        ArlGUIAPI api = api(p);
        if (api == null) return;
        GuiInstance gui = create(api, p, cfg().screen("admin").title() + " &7- Transactions " + page + "/" + pages);
        ShopConfig.Screen sc = cfg().screen("admin");
        List<Integer> slots = new ArrayList<>(sc.slots());
        if (slots.size() > 28) slots = slots.subList(0, 28);
        int shown = Math.min(rows.size(), 28);
        for (int i = 0; i < shown && i < slots.size(); i++) {
            TxRecord r = rows.get(i);
            ItemStack icon = cfg().button("admin-tx-entry", "item", r.itemId, "type", r.type, "player", r.playerName,
                    "amount", String.valueOf(r.amount), "total", String.valueOf(r.total), "currency", r.currency,
                    "status", r.status, "server", r.serverId, "time", cfg().formatTime(r.createdAt), "txn", r.txnId);
            item(gui, slots.get(i), icon, pl -> plugin.playerGui().sendTxDetail(pl, r));
        }
        String type = filter.type() == null ? "ALL" : filter.type();
        button(gui, 44, "action", pl -> {
            if (!require(pl, "arlshop.admin.history")) return;
            String next = type.equals("ALL") ? "BUY" : (type.equals("BUY") ? "SELL" : "ALL");
            openTransactions(pl, 1, new ShopRepository.Filter(filter.uuid(), next.equals("ALL") ? null : next, filter.itemQuery(), filter.playerQuery()));
        }, "label", "Filter type", "value", type);
        button(gui, 51, "action", pl -> {
            if (!require(pl, "arlshop.admin.history")) return;
            ask(pl, "prompt-search", text -> {
                if (!require(pl, "arlshop.admin.history")) return;
                String q = text.equalsIgnoreCase("none") || text.equals("*") ? null : text;
                openTransactions(pl, 1, new ShopRepository.Filter(filter.uuid(), filter.type(), filter.itemQuery(), q));
            });
        }, "label", "Search player", "value", filter.playerQuery() == null ? "any" : filter.playerQuery());
        button(gui, 52, "action", pl -> {
            if (!require(pl, "arlshop.admin.history")) return;
            ask(pl, "prompt-search", text -> {
                if (!require(pl, "arlshop.admin.history")) return;
                String q = text.equalsIgnoreCase("none") || text.equals("*") ? null : text;
                openTransactions(pl, 1, new ShopRepository.Filter(filter.uuid(), filter.type(), q, filter.playerQuery()));
            });
        }, "label", "Search item", "value", filter.itemQuery() == null ? "any" : filter.itemQuery());
        nav(gui, () -> openDashboard(p), () -> openTransactions(p, page, filter));
        pager(gui, page, pages, n -> openTransactions(p, n, filter));
        open(p, gui);
    }

    // ------------------------------------------------------------------
    // Settings
    // ------------------------------------------------------------------

    public void openSettings(Player p) {
        if (!require(p, "arlshop.admin.gui")) return;
        ArlGUIAPI api = api(p);
        if (api == null) return;
        GuiInstance gui = create(api, p, cfg().screen("admin").title() + " &7- Settings");
        toggle(gui, p, 10, "Shop enabled", "shop.enabled", cfg().shopEnabled());
        toggle(gui, p, 11, "Buy enabled", "shop.buy.enabled", cfg().buyEnabled());
        toggle(gui, p, 12, "Sell enabled", "shop.sell.enabled", cfg().sellEnabled());
        toggle(gui, p, 13, "Sell hand enabled", "shop.sell.sell-hand", cfg().sellHandEnabled());
        toggle(gui, p, 14, "Sell all enabled", "shop.sell.sell-all", cfg().sellAllEnabled());
        toggle(gui, p, 15, "Buy confirmation", "shop.buy.require-confirmation", cfg().requireBuyConfirm());
        toggle(gui, p, 16, "Sell confirmation", "shop.sell.require-confirmation", cfg().requireSellConfirm());
        toggle(gui, p, 20, "Stock enabled", "shop.stock.enabled", cfg().stockEnabled());
        button(gui, 21, "action", pl -> {
            if (!require(pl, "arlshop.admin.gui")) return;
            ask(pl, "prompt-cooldown", text -> {
                if (!require(pl, "arlshop.admin.gui")) return;
                int v = parseInt(text);
                if (v < 0) { pl.sendMessage(cfg().prefixed("input-invalid-number")); return; }
                cfg().setShopValue("shop.transaction.cooldown", v);
                plugin.reloadAll(true, ShopNetworkEvent.SETTINGS_UPDATED);
                openSettings(pl);
            });
        }, "label", "Transaction cooldown (s)", "value", String.valueOf(cfg().cooldownSeconds()));
        button(gui, 31, "admin-reload", pl -> {
            if (!require(pl, "arlshop.admin.reload")) return;
            plugin.reloadAll(true, ShopNetworkEvent.SETTINGS_UPDATED);
            openSettings(pl);
        });
        button(gui, 32, "action", pl -> {
            if (!require(pl, "arlshop.admin.gui")) return;
            pl.closeInventory();
            pl.sendMessage(cfg().prefixed("settings-files-hint"));
        }, "label", "GUI and Messages", "value", "configured in gui.yml / messages.yml");
        nav(gui, () -> openDashboard(p), () -> openSettings(p));
        open(p, gui);
    }

    private void toggle(GuiInstance gui, Player p, int slot, String label, String path, boolean current) {
        button(gui, slot, "toggle", pl -> {
            if (!require(pl, "arlshop.admin.gui")) return;
            cfg().setShopValue(path, !current);
            plugin.reloadAll(true, ShopNetworkEvent.SETTINGS_UPDATED);
            openSettings(pl);
        }, "label", label, "value", String.valueOf(current));
    }

    private static String fmt(java.math.BigDecimal v) {
        if (v == null) v = java.math.BigDecimal.ZERO;
        if (v.stripTrailingZeros().scale() <= 0) return v.toBigInteger().toString();
        return v.stripTrailingZeros().toPlainString();
    }
}

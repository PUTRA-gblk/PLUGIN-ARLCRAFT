package com.arlcraft.shop.api;

import com.arlcraft.shop.ArlShop;
import com.arlcraft.shop.config.ShopConfig;
import com.arlcraft.shop.model.ItemDef;
import com.arlcraft.shop.service.PriceMath;
import com.arlcraft.shop.service.ShopService;
import com.arlcraft.shop.service.ShopValidators;
import com.arlcraft.shop.storage.ShopRepository;
import org.bukkit.entity.Player;
import org.bukkit.Material;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class ShopApiImpl implements ShopAPI {
    private final ArlShop plugin;

    public ShopApiImpl(ArlShop plugin) { this.plugin = plugin; }

    private ShopConfig cfg() { return plugin.config(); }
    private ShopService svc() { return plugin.service(); }
    private ShopRepository repo() { return plugin.repo(); }

    private CompletableFuture<List<ShopInfo>> shopsFromDbOrConfig() {
        return svc().future(() -> {
            List<ShopInfo> out = new ArrayList<>();
            try {
                if (repo().ready()) {
                    List<ShopInfo> db = repo().getAllShops();
                    if (!db.isEmpty()) return db;
                }
            } catch (Exception ignored) { }
            out.add(new ShopInfo("main", "ArlShop", "", null, "SERVER_SHOP", cfg().shopEnabled() ? "OPEN" : "CLOSED"));
            return out;
        });
    }

    @Override
    public CompletableFuture<ShopInfo> getShop(String shopId) {
        return svc().future(() -> {
            try {
                if (repo().ready()) {
                    ShopInfo s = repo().getShop(shopId);
                    if (s != null) return s;
                }
            } catch (Exception ignored) { }
            if ("main".equalsIgnoreCase(shopId)) return new ShopInfo("main", "ArlShop", "", null, "SERVER_SHOP", cfg().shopEnabled() ? "OPEN" : "CLOSED");
            return null;
        });
    }

    @Override
    public CompletableFuture<List<ShopInfo>> getShops() { return shopsFromDbOrConfig(); }

    @Override
    public CompletableFuture<List<CategoryInfo>> getCategories() {
        return svc().future(() -> {
            try {
                if (repo().ready()) {
                    List<CategoryInfo> db = repo().getCategories();
                    if (!db.isEmpty()) return db;
                }
            } catch (Exception ignored) { }
            List<CategoryInfo> out = new ArrayList<>();
            for (var c : cfg().categories().values()) {
                out.add(new CategoryInfo(c.id, c.title, "", c.icon == null ? "" : c.icon.name(), c.position, c.enabled));
            }
            return out;
        });
    }

    @Override
    public CompletableFuture<CategoryInfo> getCategory(String categoryId) {
        return svc().future(() -> {
            try {
                if (repo().ready()) {
                    CategoryInfo c = repo().getCategory(categoryId);
                    if (c != null) return c;
                }
            } catch (Exception ignored) { }
            var c = cfg().category(categoryId);
            if (c == null) return null;
            return new CategoryInfo(c.id, c.title, "", c.icon == null ? "" : c.icon.name(), c.position, c.enabled);
        });
    }

    @Override
    public CompletableFuture<List<ItemInfo>> getShopItems(String shopId) {
        return svc().future(() -> {
            try {
                if (repo().ready()) {
                    List<ItemInfo> db = repo().getItems(shopId);
                    if (!db.isEmpty()) return db;
                }
            } catch (Exception ignored) { }
            List<ItemInfo> out = new ArrayList<>();
            for (ItemDef d : cfg().items().values()) {
                out.add(toItem(d));
            }
            return out;
        });
    }

    @Override
    public CompletableFuture<ItemInfo> getItem(String itemId) {
        return svc().future(() -> {
            try {
                if (repo().ready()) {
                    ItemInfo i = repo().getItem(itemId);
                    if (i != null) return i;
                }
            } catch (Exception ignored) { }
            ItemDef d = cfg().item(itemId);
            return d == null ? null : toItem(d);
        });
    }

    private ItemInfo toItem(ItemDef d) {
        return new ItemInfo(d.id, "main", d.category, d.material.name(), svc() == null ? d.id : cfg().itemTitle(d),
                svc().buyPrice(d), svc().sellPrice(d), d.currency, d.stock, d.enabled);
    }

    @Override
    public CompletableFuture<ShopResult> createShop(ShopInfo shop) {
        return svc().future(() -> {
            String err = ShopValidators.validateShop(shop);
            if (err != null) return ShopResult.INVALID_INPUT;
            if (repo().ready() && repo().shopExists(shop.shopId())) return ShopResult.INVALID_INPUT;
            if (!repo().ready()) return ShopResult.ERROR;
            boolean ok = repo().insertShop(shop);
            if (ok) plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.CACHE_INVALIDATE, java.util.Map.of("shop", shop.shopId()));
            return ok ? ShopResult.SUCCESS : ShopResult.ERROR;
        });
    }

    @Override
    public CompletableFuture<ShopResult> updateShop(ShopInfo shop) {
        return svc().future(() -> {
            String err = ShopValidators.validateShop(shop);
            if (err != null) return ShopResult.INVALID_INPUT;
            if (!repo().ready()) return ShopResult.ERROR;
            if (!repo().shopExists(shop.shopId())) return ShopResult.NOT_FOUND;
            boolean ok = repo().updateShop(shop);
            if (ok) plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.CACHE_INVALIDATE, java.util.Map.of("shop", shop.shopId()));
            return ok ? ShopResult.SUCCESS : ShopResult.ERROR;
        });
    }

    @Override
    public CompletableFuture<ShopResult> deleteShop(String shopId) {
        return svc().future(() -> {
            if (shopId == null || shopId.isBlank()) return ShopResult.INVALID_INPUT;
            if (!repo().ready()) return ShopResult.ERROR;
            if (!repo().shopExists(shopId)) return ShopResult.NOT_FOUND;
            boolean ok = repo().deleteShop(shopId);
            if (ok) plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.CACHE_INVALIDATE, java.util.Map.of("shop", shopId));
            return ok ? ShopResult.SUCCESS : ShopResult.ERROR;
        });
    }

    @Override
    public CompletableFuture<ShopResult> addItem(ItemInfo item) {
        return svc().future(() -> {
            String err = ShopValidators.validateItem(item,
                    id -> repo().ready() && repo().shopExists(id),
                    id -> repo().ready() && repo().categoryExists(id));
            if (err != null) return ShopResult.INVALID_INPUT;
            if (!repo().ready()) return ShopResult.ERROR;
            if (repo().itemExists(item.itemId())) return ShopResult.INVALID_INPUT;
            boolean ok = repo().insertItem(item);
            if (ok) plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.ITEM_UPDATED, java.util.Map.of("item", item.itemId()));
            return ok ? ShopResult.SUCCESS : ShopResult.ERROR;
        });
    }

    @Override
    public CompletableFuture<ShopResult> updateItem(ItemInfo item) {
        return svc().future(() -> {
            String err = ShopValidators.validateItem(item,
                    id -> repo().ready() && repo().shopExists(id),
                    id -> repo().ready() && repo().categoryExists(id));
            if (err != null) return ShopResult.INVALID_INPUT;
            if (!repo().ready()) return ShopResult.ERROR;
            if (!repo().itemExists(item.itemId())) return ShopResult.NOT_FOUND;
            boolean ok = repo().updateItem(item);
            if (ok) plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.ITEM_UPDATED, java.util.Map.of("item", item.itemId()));
            return ok ? ShopResult.SUCCESS : ShopResult.ERROR;
        });
    }

    @Override
    public CompletableFuture<ShopResult> removeItem(String itemId) {
        return svc().future(() -> {
            if (itemId == null || itemId.isBlank()) return ShopResult.INVALID_INPUT;
            if (!repo().ready()) return ShopResult.ERROR;
            if (!repo().itemExists(itemId)) return ShopResult.NOT_FOUND;
            boolean ok = repo().removeItem(itemId);
            if (ok) plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.ITEM_UPDATED, java.util.Map.of("item", itemId));
            return ok ? ShopResult.SUCCESS : ShopResult.ERROR;
        });
    }

    @Override
    public CompletableFuture<ShopResult> setShopEnabled(String shopId, boolean enabled) {
        return svc().future(() -> {
            if (shopId == null || shopId.isBlank()) return ShopResult.INVALID_INPUT;
            if (!repo().ready()) return ShopResult.ERROR;
            ShopInfo s = repo().getShop(shopId);
            if (s == null) return ShopResult.NOT_FOUND;
            String status = enabled ? "OPEN" : "CLOSED";
            boolean ok = repo().updateShop(new ShopInfo(s.shopId(), s.name(), s.description(), s.owner(), s.type(), status));
            if (ok) plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.CACHE_INVALIDATE, java.util.Map.of("shop", shopId));
            return ok ? ShopResult.SUCCESS : ShopResult.ERROR;
        });
    }

    @Override
    public CompletableFuture<ShopResult> createCategory(CategoryInfo category) {
        return svc().future(() -> {
            String err = ShopValidators.validateCategory(category);
            if (err != null) return ShopResult.INVALID_INPUT;
            if (!repo().ready()) return ShopResult.ERROR;
            if (repo().getCategory(category.categoryId()) != null) return ShopResult.INVALID_INPUT;
            boolean ok = repo().insertCategory(category);
            if (ok) plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.CATEGORY_UPDATED, java.util.Map.of("category", category.categoryId()));
            return ok ? ShopResult.SUCCESS : ShopResult.ERROR;
        });
    }

    @Override
    public CompletableFuture<ShopResult> updateCategory(CategoryInfo category) {
        return svc().future(() -> {
            String err = ShopValidators.validateCategory(category);
            if (err != null) return ShopResult.INVALID_INPUT;
            if (!repo().ready()) return ShopResult.ERROR;
            if (repo().getCategory(category.categoryId()) == null) return ShopResult.NOT_FOUND;
            boolean ok = repo().updateCategory(category);
            if (ok) plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.CATEGORY_UPDATED, java.util.Map.of("category", category.categoryId()));
            return ok ? ShopResult.SUCCESS : ShopResult.ERROR;
        });
    }

    @Override
    public CompletableFuture<ShopResult> deleteCategory(String categoryId) {
        return svc().future(() -> {
            if (categoryId == null || categoryId.isBlank()) return ShopResult.INVALID_INPUT;
            if (!repo().ready()) return ShopResult.ERROR;
            if (repo().getCategory(categoryId) == null) return ShopResult.NOT_FOUND;
            if (repo().categoryInUse(categoryId)) return ShopResult.INVALID_INPUT;
            boolean ok = repo().deleteCategory(categoryId);
            if (ok) plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.CATEGORY_UPDATED, java.util.Map.of("category", categoryId));
            return ok ? ShopResult.SUCCESS : ShopResult.ERROR;
        });
    }

    @Override
    public CompletableFuture<ShopResult> setCategoryPriority(String categoryId, int priority) {
        return svc().future(() -> {
            if (categoryId == null || categoryId.isBlank()) return ShopResult.INVALID_INPUT;
            if (priority < 0) return ShopResult.INVALID_INPUT;
            if (!repo().ready()) return ShopResult.ERROR;
            CategoryInfo c = repo().getCategory(categoryId);
            if (c == null) return ShopResult.NOT_FOUND;
            boolean ok = repo().setCategoryPriority(categoryId, priority);
            if (ok) plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.CATEGORY_UPDATED, java.util.Map.of("category", categoryId));
            return ok ? ShopResult.SUCCESS : ShopResult.ERROR;
        });
    }

    @Override
    public CompletableFuture<ShopResult> setCategoryEnabled(String categoryId, boolean enabled) {
        return svc().future(() -> {
            if (categoryId == null || categoryId.isBlank()) return ShopResult.INVALID_INPUT;
            if (!repo().ready()) return ShopResult.ERROR;
            CategoryInfo c = repo().getCategory(categoryId);
            if (c == null) return ShopResult.NOT_FOUND;
            boolean ok = repo().setCategoryEnabled(categoryId, enabled);
            if (ok) plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.CATEGORY_UPDATED, java.util.Map.of("category", categoryId));
            return ok ? ShopResult.SUCCESS : ShopResult.ERROR;
        });
    }

    @Override
    public CompletableFuture<ShopResult> updateItemPrice(String itemId, BigDecimal buyPrice, BigDecimal sellPrice) {
        return svc().future(() -> {
            if (itemId == null || itemId.isBlank()) return ShopResult.INVALID_INPUT;
            if (buyPrice != null && buyPrice.compareTo(BigDecimal.ZERO) < 0) return ShopResult.INVALID_INPUT;
            if (sellPrice != null && sellPrice.compareTo(BigDecimal.ZERO) < 0) return ShopResult.INVALID_INPUT;
            if (!repo().ready()) return ShopResult.ERROR;
            if (!repo().itemExists(itemId)) return ShopResult.NOT_FOUND;
            boolean ok = repo().updateItemPrice(itemId, buyPrice, sellPrice);
            if (ok) plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.PRICE_UPDATED, java.util.Map.of("item", itemId));
            return ok ? ShopResult.SUCCESS : ShopResult.ERROR;
        });
    }

    @Override
    public CompletableFuture<ShopResult> updateItemStock(String itemId, int stock) {
        return svc().future(() -> {
            if (itemId == null || itemId.isBlank()) return ShopResult.INVALID_INPUT;
            if (stock < -1) return ShopResult.INVALID_INPUT;
            if (!repo().ready()) return ShopResult.ERROR;
            if (!repo().itemExists(itemId)) return ShopResult.NOT_FOUND;
            boolean ok = repo().updateItemStock(itemId, stock);
            if (ok) plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.STOCK_UPDATED, java.util.Map.of("item", itemId));
            return ok ? ShopResult.SUCCESS : ShopResult.ERROR;
        });
    }

    @Override
    public CompletableFuture<ShopResult> setItemEnabled(String itemId, boolean enabled) {
        return svc().future(() -> {
            if (itemId == null || itemId.isBlank()) return ShopResult.INVALID_INPUT;
            if (!repo().ready()) return ShopResult.ERROR;
            if (!repo().itemExists(itemId)) return ShopResult.NOT_FOUND;
            boolean ok = repo().setItemEnabled(itemId, enabled);
            if (ok) plugin.network().publish(com.arlcraft.shop.net.ShopNetworkEvent.ITEM_UPDATED, java.util.Map.of("item", itemId));
            return ok ? ShopResult.SUCCESS : ShopResult.ERROR;
        });
    }

    @Override
    public CompletableFuture<ShopResult> purchase(Player player, String itemId, int quantity) {
        try {
            ItemDef d = cfg().item(itemId);
            if (d == null) return CompletableFuture.completedFuture(ShopResult.NOT_FOUND);
            long total = svc().buyTotal(d, quantity);
            if (total <= 0) return CompletableFuture.completedFuture(ShopResult.INVALID_INPUT);
            svc().buy(player, itemId, quantity, total);
            return CompletableFuture.completedFuture(ShopResult.SUCCESS);
        } catch (Exception e) {
            return CompletableFuture.completedFuture(ShopResult.ERROR);
        }
    }

    @Override
    public CompletableFuture<ShopResult> sell(Player player, String itemId, int quantity) {
        try {
            ItemDef cfgItem = null;
            try { cfgItem = cfg().item(itemId); } catch (Exception ignored) { }
            com.arlcraft.shop.api.ItemInfo dbItem = null;
            try { if (repo().ready()) dbItem = repo().getItem(itemId); } catch (Exception ignored) { }
            if (cfgItem == null && dbItem == null) return CompletableFuture.completedFuture(ShopResult.NOT_FOUND);
            ItemDef d = svc().resolveItemDef(itemId);
            if (d == null) return CompletableFuture.completedFuture(ShopResult.NOT_FOUND);
            java.math.BigDecimal sp = svc().sellPrice(d);
            if (sp.compareTo(java.math.BigDecimal.ZERO) <= 0) return CompletableFuture.completedFuture(ShopResult.INVALID_INPUT);
            int max = svc().maxSell(d);
            if (!com.arlcraft.shop.service.PriceMath.validAmount(quantity, max)) return CompletableFuture.completedFuture(ShopResult.INVALID_INPUT);
            long total = com.arlcraft.shop.service.PriceMath.total(sp, quantity, max, cfg().maxTotalPrice());
            if (total <= 0) return CompletableFuture.completedFuture(ShopResult.INVALID_INPUT);
            svc().sell(player, itemId, quantity);
            return CompletableFuture.completedFuture(ShopResult.SUCCESS);
        } catch (Exception e) {
            return CompletableFuture.completedFuture(ShopResult.ERROR);
        }
    }

    @Override
    public CompletableFuture<TransactionInfo> getTransaction(String transactionId) {
        return svc().future(() -> {
            try {
                var r = repo().getTransaction(transactionId);
                if (r == null) return null;
                return toTx(r);
            } catch (Exception e) {
                return null;
            }
        });
    }

    @Override
    public CompletableFuture<List<TransactionInfo>> getPlayerHistory(UUID uuid) {
        return svc().future(() -> {
            List<TransactionInfo> out = new ArrayList<>();
            try {
                for (var r : repo().listTx(new ShopRepository.Filter(uuid == null ? null : uuid.toString(), null, null, null), 50, 0)) {
                    out.add(toTx(r));
                }
            } catch (Exception ignored) { }
            return out;
        });
    }

    private TransactionInfo toTx(com.arlcraft.shop.model.TxRecord r) {
        BigDecimal unit = BigDecimal.valueOf(r.unitPrice);
        BigDecimal total = BigDecimal.valueOf(r.total);
        UUID u = null;
        try { u = UUID.fromString(r.playerUuid); } catch (Exception ignored) { }
        return new TransactionInfo(r.txnId, u, "main", r.itemId, r.type, r.amount, unit, total, r.currency, r.status, r.createdAt);
    }
}
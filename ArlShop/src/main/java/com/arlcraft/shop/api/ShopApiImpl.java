package com.arlcraft.shop.api;

import com.arlcraft.shop.ArlShop;
import com.arlcraft.shop.config.ShopConfig;
import com.arlcraft.shop.model.ItemDef;
import com.arlcraft.shop.service.ShopService;
import org.bukkit.entity.Player;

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

    @Override
    public CompletableFuture<ShopInfo> getShop(String shopId) {
        return CompletableFuture.completedFuture(new ShopInfo("main", "ArlShop", "", null, "SERVER_SHOP", cfg().shopEnabled() ? "OPEN" : "CLOSED"));
    }

    @Override
    public CompletableFuture<List<ShopInfo>> getShops() {
        List<ShopInfo> out = new ArrayList<>();
        out.add(new ShopInfo("main", "ArlShop", "", null, "SERVER_SHOP", cfg().shopEnabled() ? "OPEN" : "CLOSED"));
        return CompletableFuture.completedFuture(out);
    }

    @Override
    public CompletableFuture<List<CategoryInfo>> getCategories() {
        List<CategoryInfo> out = new ArrayList<>();
        for (var c : cfg().categories().values()) {
            out.add(new CategoryInfo(c.id, c.title, "", c.icon == null ? "" : c.icon.name(), c.position, c.enabled));
        }
        return CompletableFuture.completedFuture(out);
    }

    @Override
    public CompletableFuture<CategoryInfo> getCategory(String categoryId) {
        var c = cfg().category(categoryId);
        if (c == null) return CompletableFuture.completedFuture(null);
        return CompletableFuture.completedFuture(new CategoryInfo(c.id, c.title, "", c.icon == null ? "" : c.icon.name(), c.position, c.enabled));
    }

    @Override
    public CompletableFuture<List<ItemInfo>> getShopItems(String shopId) {
        List<ItemInfo> out = new ArrayList<>();
        for (ItemDef d : cfg().items().values()) {
            out.add(toItem(d));
        }
        return CompletableFuture.completedFuture(out);
    }

    @Override
    public CompletableFuture<ItemInfo> getItem(String itemId) {
        ItemDef d = cfg().item(itemId);
        return CompletableFuture.completedFuture(d == null ? null : toItem(d));
    }

    private ItemInfo toItem(ItemDef d) {
        return new ItemInfo(d.id, "main", d.category, d.material.name(), d.title,
                svc().buyPrice(d), svc().sellPrice(d), d.currency, d.stock, d.enabled);
    }

    @Override
    public CompletableFuture<ShopResult> createShop(ShopInfo shop) { return CompletableFuture.completedFuture(ShopResult.NOT_SUPPORTED); }

    @Override
    public CompletableFuture<ShopResult> updateShop(ShopInfo shop) { return CompletableFuture.completedFuture(ShopResult.NOT_SUPPORTED); }

    @Override
    public CompletableFuture<ShopResult> deleteShop(String shopId) { return CompletableFuture.completedFuture(ShopResult.NOT_SUPPORTED); }

    @Override
    public CompletableFuture<ShopResult> addItem(ItemInfo item) { return CompletableFuture.completedFuture(ShopResult.NOT_SUPPORTED); }

    @Override
    public CompletableFuture<ShopResult> updateItem(ItemInfo item) { return CompletableFuture.completedFuture(ShopResult.NOT_SUPPORTED); }

    @Override
    public CompletableFuture<ShopResult> removeItem(String itemId) { return CompletableFuture.completedFuture(ShopResult.NOT_SUPPORTED); }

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
        return CompletableFuture.completedFuture(ShopResult.NOT_SUPPORTED);
    }

    @Override
    public CompletableFuture<TransactionInfo> getTransaction(String transactionId) {
        try {
            var r = plugin.repo().getTransaction(transactionId);
            if (r == null) return CompletableFuture.completedFuture(null);
            return CompletableFuture.completedFuture(toTx(r));
        } catch (Exception e) {
            return CompletableFuture.completedFuture(null);
        }
    }

    @Override
    public CompletableFuture<List<TransactionInfo>> getPlayerHistory(UUID uuid) {
        List<TransactionInfo> out = new ArrayList<>();
        try {
            for (var r : plugin.repo().listTx(new com.arlcraft.shop.storage.ShopRepository.Filter(uuid == null ? null : uuid.toString(), null, null, null), 50, 0)) {
                out.add(toTx(r));
            }
        } catch (Exception ignored) { }
        return CompletableFuture.completedFuture(out);
    }

    private TransactionInfo toTx(com.arlcraft.shop.model.TxRecord r) {
        BigDecimal unit = BigDecimal.valueOf(r.unitPrice);
        BigDecimal total = BigDecimal.valueOf(r.total);
        UUID u = null;
        try { u = UUID.fromString(r.playerUuid); } catch (Exception ignored) { }
        return new TransactionInfo(r.txnId, u, "main", r.itemId, r.type, r.amount, unit, total, r.currency, r.status, r.createdAt);
    }
}
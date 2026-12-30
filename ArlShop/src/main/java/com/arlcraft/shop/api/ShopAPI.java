package com.arlcraft.shop.api;

import org.bukkit.entity.Player;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface ShopAPI {
    CompletableFuture<ShopInfo> getShop(String shopId);
    CompletableFuture<List<ShopInfo>> getShops();
    CompletableFuture<List<CategoryInfo>> getCategories();
    CompletableFuture<CategoryInfo> getCategory(String categoryId);
    CompletableFuture<List<ItemInfo>> getShopItems(String shopId);
    CompletableFuture<ItemInfo> getItem(String itemId);
    CompletableFuture<ShopResult> createShop(ShopInfo shop);
    CompletableFuture<ShopResult> updateShop(ShopInfo shop);
    CompletableFuture<ShopResult> deleteShop(String shopId);
    CompletableFuture<ShopResult> setShopEnabled(String shopId, boolean enabled);
    CompletableFuture<ShopResult> createCategory(CategoryInfo category);
    CompletableFuture<ShopResult> updateCategory(CategoryInfo category);
    CompletableFuture<ShopResult> deleteCategory(String categoryId);
    CompletableFuture<ShopResult> setCategoryPriority(String categoryId, int priority);
    CompletableFuture<ShopResult> setCategoryEnabled(String categoryId, boolean enabled);
    CompletableFuture<ShopResult> addItem(ItemInfo item);
    CompletableFuture<ShopResult> updateItem(ItemInfo item);
    CompletableFuture<ShopResult> removeItem(String itemId);
    CompletableFuture<ShopResult> updateItemPrice(String itemId, BigDecimal buyPrice, BigDecimal sellPrice);
    CompletableFuture<ShopResult> updateItemStock(String itemId, int stock);
    CompletableFuture<ShopResult> setItemEnabled(String itemId, boolean enabled);
    CompletableFuture<ShopResult> purchase(Player player, String itemId, int quantity);
    CompletableFuture<ShopResult> sell(Player player, String itemId, int quantity);
    CompletableFuture<TransactionInfo> getTransaction(String transactionId);
    CompletableFuture<List<TransactionInfo>> getPlayerHistory(UUID uuid);
}
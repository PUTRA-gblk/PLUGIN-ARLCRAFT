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
    CompletableFuture<ShopResult> addItem(ItemInfo item);
    CompletableFuture<ShopResult> updateItem(ItemInfo item);
    CompletableFuture<ShopResult> removeItem(String itemId);
    CompletableFuture<ShopResult> purchase(Player player, String itemId, int quantity);
    CompletableFuture<ShopResult> sell(Player player, String itemId, int quantity);
    CompletableFuture<TransactionInfo> getTransaction(String transactionId);
    CompletableFuture<List<TransactionInfo>> getPlayerHistory(UUID uuid);
}
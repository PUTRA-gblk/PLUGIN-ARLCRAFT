package com.arlcraft.shop.service;

import org.bukkit.Material;

import com.arlcraft.shop.api.ItemInfo;
import com.arlcraft.shop.api.ShopInfo;
import com.arlcraft.shop.api.CategoryInfo;

import java.math.BigDecimal;
import java.util.Set;

/** Pure validation helpers for database-backed shop management. */
public final class ShopValidators {
    private ShopValidators() { }

    public static final Set<String> CURRENCIES = Set.of("MONEY", "COIN", "CREDIT");
    public static final Set<String> SHOP_STATUSES = Set.of("OPEN", "CLOSED", "DISABLED");
    public static final Set<String> SHOP_TYPES = Set.of("SERVER_SHOP", "PLAYER_SHOP", "ADMIN_SHOP");

    public static String validateShop(ShopInfo s) {
        if (s == null) return "invalid-input";
        if (s.shopId() == null || !s.shopId().matches("[A-Za-z0-9_-]{1,48}")) return "invalid-shop-id";
        if (s.name() == null || s.name().isBlank()) return "invalid-name";
        if (s.type() != null && !s.type().isBlank() && !SHOP_TYPES.contains(s.type().toUpperCase())) return "invalid-type";
        if (s.status() != null && !s.status().isBlank() && !SHOP_STATUSES.contains(s.status().toUpperCase())) return "invalid-status";
        return null;
    }

    public static String validateCategory(CategoryInfo c) {
        if (c == null) return "invalid-input";
        if (c.categoryId() == null || !c.categoryId().matches("[A-Za-z0-9_-]{1,48}")) return "invalid-category-id";
        if (c.name() == null || c.name().isBlank()) return "invalid-name";
        if (c.priority() < 0) return "invalid-priority";
        if (c.icon() != null && !c.icon().isBlank()) {
            try {
                Material m = Material.matchMaterial(c.icon());
                if (m == null || m.isAir()) return "invalid-icon";
            } catch (Throwable ignored) { }
        }
        return null;
    }

    public static String validateItem(ItemInfo i, java.util.function.Function<String, Boolean> shopExists, java.util.function.Function<String, Boolean> categoryExists) {
        if (i == null) return "invalid-input";
        if (i.itemId() == null || !i.itemId().matches("[A-Za-z0-9_-]{1,48}")) return "invalid-item-id";
        if (i.material() == null || i.material().isBlank()) return "invalid-material";
        try {
            Material m = Material.matchMaterial(i.material());
            if (m == null || m.isAir()) return "invalid-material";
        } catch (Throwable ignored) {
            // Paper registry unavailable (e.g. unit test environment): skip material resolution.
        }
        if (i.buyPrice() == null || i.buyPrice().compareTo(BigDecimal.ZERO) < 0) return "invalid-price";
        if (i.sellPrice() == null || i.sellPrice().compareTo(BigDecimal.ZERO) < 0) return "invalid-price";
        if (i.currency() == null || !CURRENCIES.contains(i.currency().toUpperCase())) return "invalid-currency";
        if (i.stock() < -1) return "invalid-stock";
        if (i.shopId() != null && !i.shopId().isBlank() && shopExists != null && !Boolean.TRUE.equals(shopExists.apply(i.shopId()))) return "invalid-shop";
        if (i.categoryId() != null && !i.categoryId().isBlank() && categoryExists != null && !Boolean.TRUE.equals(categoryExists.apply(i.categoryId()))) return "invalid-category";
        return null;
    }
}
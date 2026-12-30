package com.arlcraft.shop;

import com.arlcraft.shop.api.CategoryInfo;
import com.arlcraft.shop.api.ItemInfo;
import com.arlcraft.shop.api.ShopInfo;
import com.arlcraft.shop.service.ShopValidators;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ShopValidatorsTest {

    @Test
    void validShop() {
        assertNull(ShopValidators.validateShop(new ShopInfo("main", "ArlShop", "", null, "SERVER_SHOP", "OPEN")));
    }

    @Test
    void invalidShopId() {
        assertEquals("invalid-shop-id", ShopValidators.validateShop(new ShopInfo("", "name", "", null, "SERVER_SHOP", "OPEN")));
    }

    @Test
    void invalidCurrency() {
        ItemInfo i = new ItemInfo("I1", "main", "", "STONE", "Item", BigDecimal.ONE, BigDecimal.ONE, "GOLD", -1, true);
        assertEquals("invalid-currency", ShopValidators.validateItem(i, id -> true, id -> true));
    }

    @Test
    void invalidMaterial() {
        ItemInfo i = new ItemInfo("I1", "main", "", "", "Item", BigDecimal.ONE, BigDecimal.ONE, "MONEY", -1, true);
        assertEquals("invalid-material", ShopValidators.validateItem(i, id -> true, id -> true));
    }

    @Test
    void invalidPrice() {
        ItemInfo i = new ItemInfo("I1", "main", "", "STONE", "Item", new BigDecimal("-1"), BigDecimal.ONE, "MONEY", -1, true);
        assertEquals("invalid-price", ShopValidators.validateItem(i, id -> true, id -> true));
    }

    @Test
    void invalidStock() {
        ItemInfo i = new ItemInfo("I1", "main", "", "STONE", "Item", BigDecimal.ONE, BigDecimal.ONE, "MONEY", -2, true);
        assertEquals("invalid-stock", ShopValidators.validateItem(i, id -> true, id -> true));
    }

    @Test
    void invalidShopFk() {
        ItemInfo i = new ItemInfo("I1", "main", "", "STONE", "Item", BigDecimal.ONE, BigDecimal.ONE, "MONEY", -1, true);
        assertEquals("invalid-shop", ShopValidators.validateItem(i, id -> false, id -> true));
    }

    @Test
    void invalidCategoryFk() {
        ItemInfo i = new ItemInfo("I1", "main", "CAT", "STONE", "Item", BigDecimal.ONE, BigDecimal.ONE, "MONEY", -1, true);
        assertEquals("invalid-category", ShopValidators.validateItem(i, id -> true, id -> false));
    }

    @Test
    void validCategory() {
        assertNull(ShopValidators.validateCategory(new CategoryInfo("CAT", "Cat", "", "CHEST", 1, true)));
    }
}

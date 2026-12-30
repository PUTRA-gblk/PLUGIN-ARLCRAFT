package com.arlcraft.shop.api;

import java.math.BigDecimal;

public record ItemInfo(String itemId, String shopId, String categoryId, String material, String displayName,
                       BigDecimal buyPrice, BigDecimal sellPrice, String currency, int stock, boolean enabled) { }
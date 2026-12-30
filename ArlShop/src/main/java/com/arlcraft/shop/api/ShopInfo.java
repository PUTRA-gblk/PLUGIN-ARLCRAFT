package com.arlcraft.shop.api;

import java.util.UUID;

public record ShopInfo(String shopId, String name, String description, UUID owner, String type, String status) { }
package com.arlcraft.shop.api;

public record CategoryInfo(String categoryId, String name, String description, String icon, int priority, boolean enabled) { }
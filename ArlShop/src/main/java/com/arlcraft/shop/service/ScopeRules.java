package com.arlcraft.shop.service;

import com.arlcraft.shop.model.ItemDef;
import com.arlcraft.shop.model.Scope;

import java.math.BigDecimal;
import java.util.Locale;

/** Pure scope and price resolution (GLOBAL / SERVER / WORLD). */
public final class ScopeRules {
    private ScopeRules() { }

    public static boolean available(Scope scope, String cfgServer, String cfgWorld, String server, String world) {
        Scope sc = scope == null ? Scope.GLOBAL : scope;
        return switch (sc) {
            case GLOBAL -> true;
            case SERVER -> equalsName(cfgServer, server);
            case WORLD -> equalsName(cfgWorld, world);
        };
    }

    public static boolean itemAvailable(ItemDef item, String server, String world) {
        return available(item.scope, item.server, item.world, server, world);
    }

    public static boolean categoryAvailable(com.arlcraft.shop.model.CategoryDef cat, String server, String world) {
        return available(cat.scope, cat.server, cat.world, server, world);
    }

    public static BigDecimal buyPrice(ItemDef item, String server) {
        BigDecimal[] o = item.override(server);
        if (o != null && o.length > 0 && o[0] != null && o[0].compareTo(BigDecimal.ZERO) > 0) return o[0];
        return item.buyPrice == null ? BigDecimal.ZERO : item.buyPrice;
    }

    public static BigDecimal sellPrice(ItemDef item, String server) {
        BigDecimal[] o = item.override(server);
        if (o != null && o.length > 1 && o[1] != null && o[1].compareTo(BigDecimal.ZERO) > 0) return o[1];
        return item.sellPrice == null ? BigDecimal.ZERO : item.sellPrice;
    }

    /** Stock key: GLOBAL | SERVER:<name> | WORLD:<name>. */
    public static String stockKey(ItemDef item, String server, String world, String syncScope) {
        String raw = item.stockScope != null && !item.stockScope.isBlank() ? item.stockScope : syncScope;
        Scope sc = Scope.parse(raw, Scope.GLOBAL);
        if (sc == Scope.SERVER) return "SERVER:" + norm(server);
        if (sc == Scope.WORLD) return "WORLD:" + norm(world);
        return "GLOBAL";
    }

    private static boolean equalsName(String a, String b) {
        return a != null && b != null && !a.isBlank() && a.trim().equalsIgnoreCase(b.trim());
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }
}
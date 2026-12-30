package com.arlcraft.shop;

import com.arlcraft.shop.model.ItemDef;
import com.arlcraft.shop.service.SellMatcher;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SellMatcherTest {

    private ItemDef item(String id, Material mat, BigDecimal sell, boolean sellable, boolean protectedItem) {
        ItemDef d = new ItemDef();
        d.id = id;
        d.material = mat;
        d.sellPrice = sell;
        d.sellable = sellable;
        d.protectedItem = protectedItem;
        d.enabled = true;
        return d;
    }

    @Test
    void matchesCleanStack() {
        ItemDef d = item("STONE", Material.STONE, BigDecimal.TEN, true, false);
        SellMatcher.ItemSnap snap = new SellMatcher.ItemSnap(Material.STONE, 5, false, false, false, false, null);
        SellMatcher.Match m = SellMatcher.match(snap, java.util.List.of(d));
        assertTrue(m.ok());
        assertEquals("STONE", m.item().id);
    }

    @Test
    void rejectsEnchantedWhenNotAllowed() {
        ItemDef d = item("STONE", Material.STONE, BigDecimal.TEN, true, false);
        d.allowEnchanted = false;
        SellMatcher.ItemSnap snap = new SellMatcher.ItemSnap(Material.STONE, 5, false, false, false, true, null);
        SellMatcher.Match m = SellMatcher.match(snap, java.util.List.of(d));
        assertEquals("enchanted", m.reason());
    }

    @Test
    void rejectsNoPrice() {
        ItemDef d = item("STONE", Material.STONE, BigDecimal.ZERO, true, false);
        SellMatcher.ItemSnap snap = new SellMatcher.ItemSnap(Material.STONE, 5, false, false, false, false, null);
        SellMatcher.Match m = SellMatcher.match(snap, java.util.List.of(d));
        assertEquals("no-price", m.reason());
    }

    @Test
    void rejectsProtected() {
        ItemDef d = item("STONE", Material.STONE, BigDecimal.TEN, true, true);
        SellMatcher.ItemSnap snap = new SellMatcher.ItemSnap(Material.STONE, 5, false, false, false, false, null);
        SellMatcher.Match m = SellMatcher.match(snap, java.util.List.of(d));
        assertEquals("protected", m.reason());
    }

    @Test
    void materialMismatch() {
        ItemDef d = item("STONE", Material.STONE, BigDecimal.TEN, true, false);
        SellMatcher.ItemSnap snap = new SellMatcher.ItemSnap(Material.DIRT, 5, false, false, false, false, null);
        SellMatcher.Match m = SellMatcher.match(snap, java.util.List.of(d));
        assertEquals("not-sellable", m.reason());
    }
}
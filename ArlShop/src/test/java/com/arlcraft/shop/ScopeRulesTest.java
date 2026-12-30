package com.arlcraft.shop;

import com.arlcraft.shop.model.ItemDef;
import com.arlcraft.shop.model.Scope;
import com.arlcraft.shop.service.ScopeRules;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScopeRulesTest {

    @Test
    void globalAvailable() {
        assertTrue(ScopeRules.available(Scope.GLOBAL, "s1", "w1", "s2", "w2"));
    }

    @Test
    void serverScopeMatches() {
        assertTrue(ScopeRules.available(Scope.SERVER, "s1", "w1", "s1", "w2"));
        assertFalse(ScopeRules.available(Scope.SERVER, "s1", "w1", "s2", "w2"));
    }

    @Test
    void worldScopeMatches() {
        assertTrue(ScopeRules.available(Scope.WORLD, "s1", "w1", "s2", "w1"));
        assertFalse(ScopeRules.available(Scope.WORLD, "s1", "w1", "s2", "w2"));
    }

    @Test
    void buyPriceOverride() {
        ItemDef d = new ItemDef();
        d.buyPrice = BigDecimal.valueOf(10);
        d.sellPrice = BigDecimal.valueOf(5);
        d.priceOverrides.put("srv", new BigDecimal[]{BigDecimal.valueOf(20), BigDecimal.valueOf(8)});
        assertEquals(new BigDecimal("20"), ScopeRules.buyPrice(d, "srv"));
        assertEquals(new BigDecimal("8"), ScopeRules.sellPrice(d, "srv"));
        assertEquals(new BigDecimal("10"), ScopeRules.buyPrice(d, "other"));
    }

    @Test
    void stockKeyGlobal() {
        ItemDef d = new ItemDef();
        d.stockScope = "GLOBAL";
        assertEquals("GLOBAL", ScopeRules.stockKey(d, "s", "w", "GLOBAL"));
    }
}
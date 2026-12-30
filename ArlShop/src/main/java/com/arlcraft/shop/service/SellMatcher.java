package com.arlcraft.shop.service;

import com.arlcraft.shop.model.ItemDef;

import org.bukkit.Material;

import java.util.List;

/** Pure sell eligibility check: identity by material plus metadata rules from the item config. */
public final class SellMatcher {
    private SellMatcher() { }

    /** Snapshot of the parts of an ItemStack that decide sell eligibility. */
    public record ItemSnap(Material material, int amount, boolean customName, boolean lore, boolean pdc, boolean enchanted, Integer customModelData) { }

    public record Match(ItemDef item, String reason) {
        public boolean ok() { return item != null; }
    }

    /**
     * Finds the first configured item that matches the snapshot and allows selling it.
     * Candidates must already be filtered for enabled, scope and availability.
     */
    public static Match match(ItemSnap snap, List<ItemDef> candidates) {
        if (snap == null || snap.material() == null) return new Match(null, "not-sellable");
        boolean sawProtected = false;
        String last = "not-sellable";
        for (ItemDef d : candidates) {
            if (d.material != snap.material()) continue;
            if (!d.enabled) { last = "disabled"; continue; }
            if (d.protectedItem || !d.sellable) { sawProtected = true; continue; }
            if (d.sellPrice == null || d.sellPrice.compareTo(java.math.BigDecimal.ZERO) <= 0) { last = "no-price"; continue; }
            if (snap.enchanted() && !d.allowEnchanted) { last = "enchanted"; continue; }
            if (snap.customName() && !d.allowRenamed) { last = "renamed"; continue; }
            if (snap.lore() && !d.allowLore) { last = "lore"; continue; }
            if (snap.pdc() && !d.allowCustomPdc) { last = "custom-pdc"; continue; }
            if (snap.customModelData() != null && !d.allowCustomModelData) { last = "custom-model-data"; continue; }
            if (d.customModelData >= 0
                    && (snap.customModelData() == null || snap.customModelData() != d.customModelData)) {
                last = "custom-model-data-mismatch";
                continue;
            }
            return new Match(d, "ok");
        }
        return new Match(null, sawProtected ? "protected" : last);
    }
}

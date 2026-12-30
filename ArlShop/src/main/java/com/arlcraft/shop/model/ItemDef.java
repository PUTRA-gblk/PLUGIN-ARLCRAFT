package com.arlcraft.shop.model;

import org.bukkit.Material;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A shop item loaded from items.yml. The config id is the stable item identity. */
public final class ItemDef {
    public String id;
    public Material material = Material.STONE;
    public String title;
    public List<String> lore = new ArrayList<>();
    public String category = "";
    public BigDecimal buyPrice = BigDecimal.ZERO;
    public BigDecimal sellPrice = BigDecimal.ZERO;
    public String currency = "MONEY";
    public boolean enabled = true;
    public boolean purchasable = true;
    public boolean sellable = true;
    public boolean protectedItem = false;
    public int maxPurchase = 2304;
    public int maxSell = 2304;
    /** -1 = unlimited, 0+ = limited stock (initial value). */
    public int stock = -1;
    /** Empty = follow shop.yml stock.synchronization. */
    public String stockScope = "";
    public String permission = "";
    public String requiredRank = "";
    public Scope scope = Scope.GLOBAL;
    public String server = "";
    public String world = "";
    public int customModelData = -1;
    public boolean allowEnchanted = true;
    public boolean allowRenamed = false;
    public boolean allowLore = false;
    public boolean allowCustomModelData = false;
    public boolean allowCustomPdc = false;
    /** server name (lower case) -> [buy, sell] */
    public final Map<String, BigDecimal[]> priceOverrides = new LinkedHashMap<>();

    public boolean isStockLimited() { return stock >= 0; }

    public BigDecimal[] override(String server) {
        if (server == null) return null;
        return priceOverrides.get(server.toLowerCase(Locale.ROOT));
    }
}

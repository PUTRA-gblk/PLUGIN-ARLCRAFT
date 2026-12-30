package com.arlcraft.shop.model;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;

/** A shop category loaded from categories.yml. */
public final class CategoryDef {
    public String id;
    public String title;
    public Material icon = Material.CHEST;
    public List<String> lore = new ArrayList<>();
    /** Explicit slot inside the page, -1 = auto placement. */
    public int slot = -1;
    /** Explicit page (1-based), 0 = auto page. */
    public int page = 0;
    /** Order position, -1 = auto (alphabetical after explicit positions). */
    public int position = -1;
    public boolean enabled = true;
    public Scope scope = Scope.GLOBAL;
    public String server = "";
    public String world = "";
    public String permission = "";

    public int effectivePosition() { return position >= 0 ? position : Integer.MAX_VALUE; }
}

package com.arlcraft.auction.model;

import org.bukkit.inventory.ItemStack;

import java.util.UUID;

public class Listing {
    public String listingId;
    public UUID sellerUuid;
    public String sellerName;
    public String itemData; // base64
    public String itemHash;
    public int quantity;
    public long price;
    public long buyoutPrice = 0;
    public long minimumIncrement = 1;
    public String highestBidder;
    public String currency = "MONEY";
    public String category;
    public String status = "ACTIVE";
    public long createdAt;
    public long expiresAt;
    public String serverId;
    public int version = 1;
    public ItemStack cachedItem;
}

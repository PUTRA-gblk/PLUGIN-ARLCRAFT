package com.arlcraft.auction.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ConfigManager {
    private final Plugin plugin;
    private final File folder;
    private YamlConfiguration config;
    private YamlConfiguration messages;
    private YamlConfiguration categories;
    private YamlConfiguration gui;
    private YamlConfiguration ranks;
    private YamlConfiguration database;

    public ConfigManager(Plugin plugin) {
        this.plugin = plugin;
        this.folder = new File(plugin.getDataFolder().getAbsolutePath());
        if (!folder.exists()) folder.mkdirs();
        loadAll();
    }

    public void loadAll() {
        config = load("config.yml", defaultConfig());
        messages = load("messages.yml", defaultMessages());
        categories = load("categories.yml", defaultCategories());
        gui = load("gui.yml", defaultGui());
        ranks = load("rank-limits.yml", defaultRanks());
        database = load("database.yml", defaultDatabase());
    }

    private YamlConfiguration load(String name, String def) {
        File f = new File(folder, name);
        if (!f.exists()) {
            try { java.nio.file.Files.writeString(f.toPath(), def); } catch (IOException ignored) { }
        }
        return YamlConfiguration.loadConfiguration(f);
    }

    public void saveDefaults() {
        // no overwrite
    }

    private String defaultConfig() {
        return """
default-duration-hours: 48
minimum-duration-hours: 1
maximum-duration-hours: 168
max-listing-amount: 64
min-price: 1
max-price: 1000000000
tax:
  enabled: true
  rate: 5.0
  minimum: 0
  maximum: 1000000
  seller-pays: true
  destination: server
listing-fee:
  enabled: false
  amount: 0
blacklisted-materials: []
allowed-worlds: []
network:
  enabled: false
  sync-listings: true
  sync-purchases: true
""";
    }

    private String defaultMessages() {
        return """
prefix: "&6[Auction] &r"
no-permission: "&cNo permission."
listing-created: "&aListing created."
listing-cancelled: "&aListing cancelled."
purchased: "&aPurchase complete."
insufficient-funds: "&cInsufficient funds."
inventory-full: "&cInventory full."
listing-expired: "&eListing expired."
listing-not-found: "&cListing not found."
invalid-price: "&cInvalid price."
invalid-amount: "&cInvalid amount."
""";
    }

    private String defaultCategories() {
        return """
categories:
  weapons:
    name: "Weapons"
    icon: DIAMOND_SWORD
    description: "Weapons and combat items"
    enabled: true
    order: 1
  armor:
    name: "Armor"
    icon: DIAMOND_CHESTPLATE
    description: "Armor pieces"
    enabled: true
    order: 2
  tools:
    name: "Tools"
    icon: DIAMOND_PICKAXE
    description: "Tools"
    enabled: true
    order: 3
  ores:
    name: "Ores"
    icon: DIAMOND
    description: "Ores and ingots"
    enabled: true
    order: 4
  minerals:
    name: "Minerals"
    icon: GOLD_INGOT
    description: "Minerals"
    enabled: true
    order: 5
  blocks:
    name: "Blocks"
    icon: STONE
    description: "Blocks"
    enabled: true
    order: 6
  food:
    name: "Food"
    icon: BREAD
    description: "Food"
    enabled: true
    order: 7
  farming:
    name: "Farming"
    icon: WHEAT
    description: "Farming items"
    enabled: true
    order: 8
  enchanted_books:
    name: "Enchanted Books"
    icon: ENCHANTED_BOOK
    description: "Enchanted books"
    enabled: true
    order: 9
  potions:
    name: "Potions"
    icon: POTION
    description: "Potions"
    enabled: true
    order: 10
  mob_drops:
    name: "Mob Drops"
    icon: ROTTEN_FLESH
    description: "Mob drops"
    enabled: true
    order: 11
  misc:
    name: "Miscellaneous"
    icon: CHEST
    description: "Other items"
    enabled: true
    order: 12
""";
    }

    private String defaultGui() {
        return """
main-title: "&8Auction House"
details-title: "&8Item Details"
sell-title: "&8Sell Item"
my-listings-title: "&8My Listings"
mailbox-title: "&8Mailbox"
history-title: "&8Transaction History"
admin-title: "&8Auction Admin"
confirm-title: "&8Confirm Purchase"
""";
    }

    private String defaultRanks() {
        return """
rank-limits:
  ARLNEW: {max-listings: 2, max-duration-hours: 24, listing-fee: 0}
  SOCIAL: {max-listings: 4, max-duration-hours: 48, listing-fee: 0}
  SOCIAL_PLUS: {max-listings: 6, max-duration-hours: 72, listing-fee: 0}
  ARLEWS: {max-listings: 8, max-duration-hours: 96, listing-fee: 0}
  ARLEWS_PLUS: {max-listings: 10, max-duration-hours: 120, listing-fee: 0}
  ARLEWS_PLUS_PLUS: {max-listings: 12, max-duration-hours: 144, listing-fee: 0}
  ARLART: {max-listings: 15, max-duration-hours: 168, listing-fee: 0}
  ARLART_PLUS: {max-listings: 18, max-duration-hours: 168, listing-fee: 0}
  ARLART_PLUS_PLUS: {max-listings: 20, max-duration-hours: 168, listing-fee: 0}
  DONATUR_PLUS_PLUS_PLUS: {max-listings: 25, max-duration-hours: 168, listing-fee: 0}
""";
    }

    private String defaultDatabase() {
        return """
database:
  use-arlcore: true
  fallback-url: "jdbc:sqlite:plugins/ArlAuction/arlAuction.db"
""";
    }

    public void reload() { loadAll(); }

    public YamlConfiguration getConfig() { return config; }
    public YamlConfiguration getMessages() { return messages; }
    public YamlConfiguration getCategories() { return categories; }
    public YamlConfiguration getGui() { return gui; }
    public YamlConfiguration getRanks() { return ranks; }
    public YamlConfiguration getDatabase() { return database; }

    public String msg(String key) { return messages.getString(key, key); }
    public String title(String key) { return gui.getString(key, key); }

    public long minPrice() { return config.getLong("min-price", 1); }
    public long maxPrice() { return config.getLong("max-price", 1000000000L); }
    public int defaultDurationHours() { return config.getInt("default-duration-hours", 48); }
    public int minDurationHours() { return config.getInt("minimum-duration-hours", 1); }
    public int maxDurationHours() { return config.getInt("maximum-duration-hours", 168); }
    public int maxListingAmount() { return config.getInt("max-listing-amount", 64); }
    public boolean taxEnabled() { return config.getBoolean("tax.enabled", true); }
    public double taxRate() { return config.getDouble("tax.rate", 5.0); }
    public long taxMin() { return config.getLong("tax.minimum", 0); }
    public long taxMax() { return config.getLong("tax.maximum", 1000000); }
    public boolean taxSellerPays() { return config.getBoolean("tax.seller-pays", true); }
    public boolean listingFeeEnabled() { return config.getBoolean("listing-fee.enabled", false); }
    public long listingFee() { return config.getLong("listing-fee.amount", 0); }
    public List<String> blacklisted() { return config.getStringList("blacklisted-materials"); }
    public boolean networkEnabled() { return config.getBoolean("network.enabled", false); }

    public int rankMaxListings(String rank) {
        return ranks.getInt("rank-limits." + rank + ".max-listings", 2);
    }
    public int rankMaxDuration(String rank) {
        return ranks.getInt("rank-limits." + rank + ".max-duration-hours", 24);
    }
    public long rankListingFee(String rank) {
        return ranks.getLong("rank-limits." + rank + ".listing-fee", 0);
    }
}

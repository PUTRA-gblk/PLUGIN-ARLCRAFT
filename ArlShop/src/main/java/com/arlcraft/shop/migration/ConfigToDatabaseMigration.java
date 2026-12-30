package com.arlcraft.shop.migration;

import com.arlcraft.shop.ArlShop;
import com.arlcraft.shop.api.CategoryInfo;
import com.arlcraft.shop.api.ItemInfo;
import com.arlcraft.shop.api.ShopInfo;
import com.arlcraft.shop.config.ShopConfig;
import com.arlcraft.shop.model.CategoryDef;
import com.arlcraft.shop.model.ItemDef;
import com.arlcraft.shop.service.ShopValidators;
import com.arlcraft.shop.storage.ShopRepository;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ConfigToDatabaseMigration {

    public static final int VERSION = 1;

    private final ArlShop plugin;
    private final ShopRepository repo;
    private final List<String> failures = new ArrayList<>();
    private int shops = 0, categories = 0, items = 0, skipped = 0;

    public ConfigToDatabaseMigration(ArlShop plugin, ShopRepository repo) {
        this.plugin = plugin;
        this.repo = repo;
    }

    public MigrationReport run() {
        failures.clear();
        shops = categories = items = skipped = 0;
        if (!repo.ready()) {
            failures.add("database not ready");
            return report();
        }
        if (repo.migrationApplied(VERSION)) {
            return report(); // idempotent: already applied
        }
        // backup
        backupConfigs();
        // default shop
        if (repo.getShop("main") == null) {
            boolean ok = repo.insertShop(new ShopInfo("main", "ArlShop", "Migrated from config", null, "SERVER_SHOP", plugin.config().shopEnabled() ? "OPEN" : "CLOSED"));
            if (ok) shops++; else failures.add("shop main: insert failed");
        } else {
            skipped++;
        }
        // categories
        for (CategoryDef c : plugin.config().categories().values()) {
            if (repo.getCategory(c.id) != null) { skipped++; continue; }
            String err = ShopValidators.validateCategory(new CategoryInfo(c.id, c.title, "", c.icon == null ? "" : c.icon.name(), c.position < 0 ? 0 : c.position, c.enabled));
            if (err != null) { failures.add("category " + c.id + ": " + err); continue; }
            boolean ok = repo.insertCategory(new CategoryInfo(c.id, c.title, "", c.icon == null ? "" : c.icon.name(), c.position < 0 ? 0 : c.position, c.enabled));
            if (ok) categories++; else failures.add("category " + c.id + ": insert failed");
        }
        // items
        for (ItemDef d : plugin.config().items().values()) {
            if (repo.getItem(d.id) != null) { skipped++; continue; }
            ItemInfo info = new ItemInfo(d.id, "main", d.category, d.material.name(), plugin.config().itemTitle(d),
                    d.buyPrice, d.sellPrice, d.currency, d.stock, d.enabled);
            String err = ShopValidators.validateItem(info, id -> repo.shopExists(id), id -> repo.categoryExists(id));
            if (err != null) { failures.add("item " + d.id + ": " + err); continue; }
            boolean ok = repo.insertItem(info);
            if (ok) items++; else failures.add("item " + d.id + ": insert failed");
        }
        repo.markMigration(VERSION, "config-to-db");
        plugin.getLogger().info("ArlShop config migration: shops=" + shops + " categories=" + categories + " items=" + items + " skipped=" + skipped + " failures=" + failures.size());
        for (String f : failures) plugin.getLogger().warning("ArlShop migration failure: " + f);
        return report();
    }

    private void backupConfigs() {
        try {
            File data = plugin.getDataFolder();
            File backup = new File(data, "backup/pre-db-migration-" + System.currentTimeMillis());
            backup.mkdirs();
            ShopConfig cfg = plugin.config();
            for (String name : ShopConfig.FILES) {
                File src = new File(data, name);
                if (src.exists()) Files.copy(src.toPath(), new File(backup, name).toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            plugin.getLogger().info("ArlShop config backup created at " + backup.getPath());
        } catch (Exception e) {
            failures.add("backup failed: " + e.getMessage());
        }
    }

    private MigrationReport report() {
        return new MigrationReport(shops, categories, items, skipped, List.copyOf(failures));
    }

    public record MigrationReport(int shops, int categories, int items, int skipped, List<String> failures) {
        public boolean success() { return failures.isEmpty(); }
    }
}

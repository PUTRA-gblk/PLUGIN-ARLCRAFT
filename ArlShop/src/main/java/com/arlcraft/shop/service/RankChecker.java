package com.arlcraft.shop.service;

import com.arlcraft.ranks.api.ArlRanksAPI;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Read-only rank lookup through ArlRanks. Rank order (weight) is read from the ArlRanks
 * ranks.yml file; ArlShop never stores or grants ranks itself.
 */
public final class RankChecker {

    private final Map<String, Integer> weights = new HashMap<>();
    private long loadedAt = 0;

    private void ensureWeights() {
        long now = System.currentTimeMillis();
        if (now - loadedAt < 60_000L && !weights.isEmpty()) return;
        loadedAt = now;
        weights.clear();
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArlRanks");
            if (p == null) return;
            File f = new File(p.getDataFolder(), "ranks.yml");
            if (!f.exists()) return;
            YamlConfiguration yml = YamlConfiguration.loadConfiguration(f);
            var sec = yml.getConfigurationSection("ranks");
            if (sec == null) return;
            for (String key : sec.getKeys(false)) {
                weights.put(key.toUpperCase(Locale.ROOT), sec.getInt(key + ".weight", 0));
            }
        } catch (Throwable ignored) { }
    }

    public String currentRank(UUID uuid) {
        try {
            String r = ArlRanksAPI.get().getRank(uuid);
            return r == null || r.isBlank() ? "ARLNEW" : r;
        } catch (Throwable t) {
            return "ARLNEW";
        }
    }

    /** True when the player has the required rank or a rank with a higher ArlRanks weight. */
    public boolean satisfies(UUID uuid, String required) {
        if (required == null || required.isBlank() || required.equalsIgnoreCase("none")) return true;
        String cur = currentRank(uuid);
        if (cur.equalsIgnoreCase(required)) return true;
        ensureWeights();
        Integer have = weights.get(cur.toUpperCase(Locale.ROOT));
        Integer need = weights.get(required.trim().toUpperCase(Locale.ROOT));
        if (have == null || need == null) return false;
        return have >= need;
    }
}

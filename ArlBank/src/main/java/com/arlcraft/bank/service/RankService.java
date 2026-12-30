package com.arlcraft.bank.service;

import com.arlcraft.ranks.api.ArlRanksAPI;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.UUID;

public class RankService {
    private final JavaPlugin plugin;
    private FileConfiguration ranks;

    public RankService(JavaPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        File f = new File(plugin.getDataFolder(), "ranks.yml");
        if (!f.exists()) plugin.saveResource("ranks.yml", false);
        ranks = YamlConfiguration.loadConfiguration(f);
    }

    public String getRank(UUID uuid) {
        try {
            String r = ArlRanksAPI.get().getRank(uuid);
            if (r == null || r.isBlank()) return "ARLNEW";
            return r;
        } catch (Throwable t) {
            return "ARLNEW";
        }
    }

    public double getRate(String rank) { return ranks.getDouble("ranks." + rank + ".interest-rate", 0.0002); }
    public long getCap(String rank) { return ranks.getLong("ranks." + rank + ".interest-cap", 100); }
    public double getTransferFee(String rank) { return ranks.getDouble("ranks." + rank + ".transfer-fee", 0.03); }
    public long getTransferLimit(String rank) { return ranks.getLong("ranks." + rank + ".transfer-limit", 10000); }
}
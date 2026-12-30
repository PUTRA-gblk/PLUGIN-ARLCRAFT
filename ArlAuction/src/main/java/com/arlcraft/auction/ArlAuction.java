package com.arlcraft.auction;

import com.arlcraft.auction.api.AuctionApiImpl;
import com.arlcraft.auction.command.AuctionCommand;
import com.arlcraft.auction.config.ConfigManager;
import com.arlcraft.auction.database.DatabaseManager;
import com.arlcraft.auction.gui.AuctionGuiManager;
import com.arlcraft.auction.network.AuctionNetwork;
import com.arlcraft.auction.placeholder.AuctionPlaceholders;
import com.arlcraft.auction.service.AuctionService;
import com.arlcraft.gui.api.ArlGUIAPI;
import com.arlcraft.core.api.ArlCoreProvider;

import org.bukkit.plugin.java.JavaPlugin;

public class ArlAuction extends JavaPlugin {
    private ConfigManager config;
    private DatabaseManager db;
    private AuctionService service;
    private AuctionGuiManager guiManager;
    private AuctionNetwork network;
    private AuctionPlaceholders placeholders;
    private AuctionApiImpl auctionApi;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        config = new ConfigManager(this);
        db = new DatabaseManager(config);
        service = new AuctionService(this, config, db);
        guiManager = new AuctionGuiManager(this, config, service);
        guiManager.init();
        com.arlcraft.auction.gui.BidInputListener bidInput = new com.arlcraft.auction.gui.BidInputListener(this, service, guiManager);
        guiManager.setBidInputListener(bidInput);
        getServer().getPluginManager().registerEvents(bidInput, this);
        network = new AuctionNetwork(this);
        network.start();
        if (getCommand("ah") != null) {
            AuctionCommand cmd = new AuctionCommand(this, service, guiManager, config);
            getCommand("ah").setExecutor(cmd);
            getCommand("ah").setTabCompleter(cmd);
        }
        placeholders = new AuctionPlaceholders(this);
        placeholders.register();
        auctionApi = new AuctionApiImpl(this);
        try {
            com.arlcraft.core.api.ArlApiRegistryAPI reg = com.arlcraft.core.api.ArlCoreProvider.apiRegistry();
            if (reg != null) reg.registerApi(com.arlcraft.auction.api.AuctionAPI.class, new com.arlcraft.core.api.registry.ApiVersion(1,0,0), "ArlAuction", auctionApi);
        } catch (Throwable t) { getLogger().warning("ArlAPI registration failed: " + t.getMessage()); }
        try { org.bukkit.Bukkit.getServicesManager().register(com.arlcraft.auction.api.AuctionAPI.class, auctionApi, this, org.bukkit.plugin.ServicePriority.Normal); } catch (Throwable t) { }
        // expiration task
        getServer().getScheduler().runTaskTimer(this, () -> service.processExpirations(), 1200L, 1200L);
        getLogger().info("ArlAuction enabled.");
    }

    @Override
    public void onDisable() {
        if (network != null) network.stop();
        if (guiManager != null) guiManager.shutdown();
        try { com.arlcraft.core.api.ArlApiRegistryAPI reg = com.arlcraft.core.api.ArlCoreProvider.apiRegistry(); if (reg != null) reg.unregisterApi(com.arlcraft.auction.api.AuctionAPI.class); } catch (Throwable ignored) { }
        if (db != null) db.close();
        getLogger().info("ArlAuction disabled.");
    }

    public ConfigManager getConfigManager() { return config; }
    public DatabaseManager getDatabaseManager() { return db; }
    public AuctionService getService() { return service; }
    public AuctionGuiManager getGuiManager() { return guiManager; }
}

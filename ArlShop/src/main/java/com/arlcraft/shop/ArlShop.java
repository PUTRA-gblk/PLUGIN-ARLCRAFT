package com.arlcraft.shop;

import com.arlcraft.core.api.ArlCoreProvider;
import com.arlcraft.core.network.ServerManager;
import com.arlcraft.shop.command.SellCommand;
import com.arlcraft.shop.command.ShopAdminCommand;
import com.arlcraft.shop.command.ShopCommand;
import com.arlcraft.shop.config.ShopConfig;
import com.arlcraft.shop.economy.ArlEconomyGateway;
import com.arlcraft.shop.economy.EconomyGateway;
import com.arlcraft.shop.gui.AdminShopGui;
import com.arlcraft.shop.gui.ChatInput;
import com.arlcraft.shop.gui.PlayerShopGui;
import com.arlcraft.shop.net.ShopNetwork;
import com.arlcraft.shop.net.ShopNetworkEvent;
import com.arlcraft.shop.api.ShopAPI;
import com.arlcraft.shop.api.ShopApiImpl;
import com.arlcraft.shop.placeholder.ShopPlaceholders;
import com.arlcraft.shop.service.ShopService;
import com.arlcraft.shop.storage.ShopRepository;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

public final class ArlShop extends JavaPlugin {

    private ShopConfig config;
    private ShopRepository repo;
    private EconomyGateway economy;
    private ShopService service;
    private ShopNetwork network;
    private ChatInput chatInput;
    private PlayerShopGui playerGui;
    private AdminShopGui adminGui;
    private ShopPlaceholders placeholders;
    private ShopApiImpl shopApi;
    private String serverName = "Server";
    private String networkId = "server-01";

    @Override
    public void onEnable() {
        config = new ShopConfig(this);
        config.load();
        for (var e : config.parseWarnings().entrySet()) {
            getLogger().warning("Config warnings in " + e.getKey() + ": " + String.join("; ", e.getValue()));
        }
        repo = new ShopRepository(this);
        economy = new ArlEconomyGateway();
        refreshNames();
        service = new ShopService(this);
        chatInput = new ChatInput(this);
        getServer().getPluginManager().registerEvents(chatInput, this);
        network = new ShopNetwork(this);
        network.start();
        playerGui = new PlayerShopGui(this);
        adminGui = new AdminShopGui(this);
        registerCommands();
        placeholders = new ShopPlaceholders(this);
        placeholders.register();
        shopApi = new ShopApiImpl(this);
        try {
            com.arlcraft.core.api.ArlApiRegistryAPI reg = com.arlcraft.core.api.ArlCoreProvider.apiRegistry();
            if (reg != null) reg.registerApi(ShopAPI.class, new com.arlcraft.core.api.registry.ApiVersion(1, 0, 0), "ArlShop", shopApi);
        } catch (Throwable t) { getLogger().warning("ArlAPI registration failed: " + t.getMessage()); }
        try { org.bukkit.Bukkit.getServicesManager().register(ShopAPI.class, shopApi, this, org.bukkit.plugin.ServicePriority.Normal); } catch (Throwable t) { }
        service.start();
        getLogger().info("ArlShop enabled. categories=" + config.categories().size()
                + " items=" + config.items().size()
                + " shop=" + (config.shopEnabled() ? "open" : "closed")
                + " economy=" + (economy.available() ? "available" : "not-ready")
                + " database=" + (repo.ready() ? "ready" : "not-ready")
                + " network=" + (network.isConnected() ? "redis" : "local")
                + " server=" + serverName);
    }

    @Override
    public void onDisable() {
        try { com.arlcraft.core.api.ArlApiRegistryAPI reg = com.arlcraft.core.api.ArlCoreProvider.apiRegistry(); if (reg != null) reg.unregisterApi(ShopAPI.class); } catch (Throwable ignored) { }
        if (service != null) service.shutdown();
        if (network != null) network.stop();
        getLogger().info("ArlShop disabled.");
    }

    private void registerCommands() {
        ShopCommand shop = new ShopCommand(this);
        if (getCommand("shop") != null) {
            getCommand("shop").setExecutor(shop);
            getCommand("shop").setTabCompleter(shop);
        }
        SellCommand sell = new SellCommand(this);
        if (getCommand("sell") != null) {
            getCommand("sell").setExecutor(sell);
            getCommand("sell").setTabCompleter(sell);
        }
        ShopAdminCommand admin = new ShopAdminCommand(this);
        if (getCommand("shopadmin") != null) {
            getCommand("shopadmin").setExecutor(admin);
            getCommand("shopadmin").setTabCompleter(admin);
        }
    }

    private void refreshNames() {
        String override = config.serverNameOverride();
        String core = null;
        try {
            ServerManager sm = ArlCoreProvider.servers();
            if (sm != null) core = sm.getServerName();
        } catch (Throwable ignored) { }
        String bukkit = Bukkit.getServer() != null ? Bukkit.getServer().getName() : "Server";
        if (override != null && !override.isBlank()) serverName = override;
        else if (core != null && !core.isBlank() && !core.equalsIgnoreCase("Server")) serverName = core;
        else serverName = bukkit == null || bukkit.isBlank() ? "Server" : bukkit;

        String netOverride = config.network().serverId;
        networkId = netOverride != null && !netOverride.isBlank() ? netOverride : serverName;
    }

    /** Reloads all files. When publish is true, the new snapshot is stored and announced to the network. */
    public void reloadAll(boolean publish, String eventType) {
        config.load();
        refreshNames();
        service.invalidateStats();
        service.invalidateStockCache();
        if (publish) network.publishConfig(eventType == null ? ShopNetworkEvent.SETTINGS_UPDATED : eventType);
        getLogger().info("ArlShop reloaded. categories=" + config.categories().size() + " items=" + config.items().size()
                + " shop=" + (config.shopEnabled() ? "open" : "closed"));
    }

    public ShopConfig config() { return config; }
    public ShopRepository repo() { return repo; }
    public EconomyGateway economy() { return economy; }
    public ShopService service() { return service; }
    public ShopNetwork network() { return network; }
    public ChatInput chatInput() { return chatInput; }
    public PlayerShopGui playerGui() { return playerGui; }
    public AdminShopGui adminGui() { return adminGui; }
    public String serverName() { return serverName; }
    public String networkId() { return networkId; }
}

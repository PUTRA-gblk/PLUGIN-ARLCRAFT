package com.arlcraft.bank;

import com.arlcraft.bank.api.BankAPI;
import com.arlcraft.bank.command.BankAdminCommand;
import com.arlcraft.bank.command.BankCommand;
import com.arlcraft.bank.config.BankConfig;
import com.arlcraft.bank.database.BankMigrations;
import com.arlcraft.bank.database.BankRepository;
import com.arlcraft.bank.database.DatabaseManager;
import com.arlcraft.bank.gui.BankGuiManager;
import com.arlcraft.bank.network.BankNetwork;
import com.arlcraft.bank.placeholder.BankPlaceholders;
import com.arlcraft.bank.service.BankService;
import com.arlcraft.bank.util.Scheduling;
import com.arlcraft.core.api.ArlApiRegistryAPI;
import com.arlcraft.core.api.ArlCoreProvider;
import com.arlcraft.core.api.ArlServiceAPI;
import com.arlcraft.core.api.registry.ApiVersion;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

public class ArlBank extends JavaPlugin {

    private BankConfig config;
    private DatabaseManager db;
    private BankRepository repo;
    private BankService service;
    private BankNetwork network;
    private BankGuiManager guiManager;
    private Executor executor;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Scheduling.setPlugin(this);
        config = BankConfig.load(getConfig());

        db = DatabaseManager.fromCore();
        if (db == null) {
            getLogger().severe("ArlCore database not ready; ArlBank cannot enable.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        try {
            BankMigrations m = new BankMigrations(db);
            int applied = m.migrate();
            getLogger().info("ArlBank migrations applied: " + applied);
        } catch (Exception e) {
            getLogger().severe("ArlBank migration failed: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        executor = Executors.newFixedThreadPool(2, r -> { Thread t = new Thread(r, "ArlBank-DB"); t.setDaemon(true); return t; });

        String serverId = config.serverId;
        repo = new BankRepository(db);
        service = new BankService(repo, config, serverId, System::currentTimeMillis, executor);

        network = new BankNetwork(service, serverId, config.networkChannel, config.networkEnabled, config.seenCacheSize);
        service.setNetwork(network);

        guiManager = new BankGuiManager(this, service);

        // register API
        try {
            ArlApiRegistryAPI reg = ArlCoreProvider.apiRegistry();
            if (reg != null) reg.registerApi(BankAPI.class, new ApiVersion(1, 0, 0), "ArlBank", service);
        } catch (Throwable t) { getLogger().warning("ArlAPI registration failed: " + t.getMessage()); }
        try {
            ArlServiceAPI svc = ArlCoreProvider.service();
            if (svc != null) svc.register(BankAPI.class, service);
        } catch (Throwable t) { getLogger().warning("ArlCore service registration failed: " + t.getMessage()); }
        try {
            Bukkit.getServicesManager().register(BankAPI.class, service, this, org.bukkit.plugin.ServicePriority.Normal);
        } catch (Throwable t) { getLogger().warning("Bukkit service registration failed: " + t.getMessage()); }

        BankPlaceholders.register(service);

        if (config.networkEnabled) network.start();

        // interest scheduler (only if enabled)
        if (config.interestEnabled || config.savingsInterestEnabled) {
            long interval = Math.max(1200, config.interestIntervalTicks);
            Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
                try {
                    for (com.arlcraft.bank.model.BankAccount a : service.getAllAccounts()) {
                        if (a.accountType == com.arlcraft.bank.model.AccountType.SAVINGS) {
                            service.applyInterest(a.accountId, "scheduler");
                        }
                    }
                } catch (Exception ignored) { }
            }, interval, interval);
        }

        // commands
        if (getCommand("bank") != null) {
            BankCommand cmd = new BankCommand(this, service);
            getCommand("bank").setExecutor(cmd);
            getCommand("bank").setTabCompleter(cmd);
        }
        if (getCommand("bankadmin") != null) {
            BankAdminCommand cmd = new BankAdminCommand(service);
            getCommand("bankadmin").setExecutor(cmd);
            getCommand("bankadmin").setTabCompleter(cmd);
        }

        getLogger().info("ArlBank enabled.");
    }

    @Override
    public void onDisable() {
        BankPlaceholders.unregister();
        if (network != null) network.stop();
        if (db != null) db.close();
        getLogger().info("ArlBank disabled.");
    }

    public void openBankMenu(org.bukkit.entity.Player p) {
        if (guiManager != null) guiManager.openMain(p);
        else p.sendMessage(service.getBankStatus());
    }

    public BankService getService() { return service; }

}
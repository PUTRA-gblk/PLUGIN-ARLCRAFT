package com.arlcraft.auction.network;

import com.arlcraft.auction.ArlAuction;
import com.arlcraft.core.api.ArlCoreProvider;
import com.arlcraft.core.network.NetworkMessaging;

import org.bukkit.scheduler.BukkitTask;

public class AuctionNetwork {

    private final ArlAuction plugin;
    private volatile boolean subscribed = false;
    private BukkitTask task;

    public AuctionNetwork(ArlAuction plugin) { this.plugin = plugin; }

    private NetworkMessaging messaging() {
        try { return ArlCoreProvider.messaging(); } catch (Throwable t) { return null; }
    }

    public boolean isConnected() {
        try { NetworkMessaging m = messaging(); return m != null && m.isConnected(); } catch (Throwable t) { return false; }
    }

    public void start() {
        NetworkMessaging m = messaging();
        if (m == null) { plugin.getLogger().info("ArlCore network not available; ArlAuction runs local."); return; }
        try {
            m.subscribe("arlauction:events", msg -> { /* cache invalidation */ plugin.getService().processExpirations(); });
            subscribed = true;
        } catch (Throwable t) { plugin.getLogger().warning("Auction network subscribe failed: " + t.getMessage()); }
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!subscribed && messaging() != null) start();
        }, 1200L, 1200L);
    }

    public void stop() {
        if (task != null) { task.cancel(); task = null; }
        NetworkMessaging m = messaging();
        if (m != null && subscribed) { try { m.unsubscribe("arlauction:events"); } catch (Throwable ignored) {} }
        subscribed = false;
    }

    public void publish(String op, String auctionId) {
        NetworkMessaging m = messaging();
        if (m == null || !isConnected()) return;
        try { m.publish("arlauction:events", "{\"op\":\"" + op + "\",\"id\":\"" + auctionId + "\"}"); } catch (Throwable ignored) {}
    }
}
package com.arlcraft.shop.net;

import com.arlcraft.core.api.ArlCoreProvider;
import com.arlcraft.core.network.NetworkMessage;
import com.arlcraft.core.network.NetworkMessaging;
import com.arlcraft.shop.ArlShop;
import com.arlcraft.shop.config.ShopConfig;

import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Network-wide sync over ArlCore messaging (Redis Pub/Sub).
 * Small events carry an event id, schema version, server id, timestamp, type and payload.
 * Durable catalog/settings snapshots are stored in ArlDatabase (arlshop_configs).
 * Redis is never used as permanent storage and never replaces database transactions.
 */
public final class ShopNetwork {

    private final ArlShop plugin;
    private final Set<String> seenEvents = ConcurrentHashMap.newKeySet();
    private volatile boolean subscribed = false;
    private volatile boolean wasConnected = false;
    private BukkitTask task;

    public ShopNetwork(ArlShop plugin) { this.plugin = plugin; }

    private ShopConfig.NetSettings cfg() { return plugin.config().network(); }

    private NetworkMessaging messaging() {
        try { return ArlCoreProvider.messaging(); } catch (Throwable t) { return null; }
    }

    public boolean isConnected() {
        try {
            NetworkMessaging m = messaging();
            return m != null && m.isConnected();
        } catch (Throwable t) { return false; }
    }

    private static final String[] TYPES = {
            ShopNetworkEvent.ITEM_UPDATED, ShopNetworkEvent.CATEGORY_UPDATED, ShopNetworkEvent.PRICE_UPDATED,
            ShopNetworkEvent.STOCK_UPDATED, ShopNetworkEvent.SETTINGS_UPDATED, ShopNetworkEvent.TRANSACTION,
            ShopNetworkEvent.CACHE_INVALIDATE
    };

    private String channelFor(String type) { return cfg().channels.get(type); }

    public void start() {
        ShopConfig.NetSettings n = cfg();
        if (!n.enabled) return;
        if (messaging() == null) {
            plugin.getLogger().info("ArlCore network messaging not available; ArlShop runs in local mode.");
            return;
        }
        subscribeAll();
        int ticks = Math.max(20, n.reconcileSeconds * 20);
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, ticks, ticks);
    }

    private synchronized void subscribeAll() {
        NetworkMessaging m = messaging();
        if (m == null) return;
        try {
            for (String type : TYPES) {
                String ch = channelFor(type);
                if (ch == null || ch.isBlank()) continue;
                m.subscribe(ch, msg -> onMessage(msg, type));
            }
            subscribed = true;
            wasConnected = isConnected();
        } catch (Throwable t) {
            plugin.getLogger().warning("ArlShop network subscribe failed: " + t.getMessage());
        }
    }

    private void unsubscribeAll() {
        NetworkMessaging m = messaging();
        if (m == null) return;
        for (String type : TYPES) {
            String ch = channelFor(type);
            if (ch == null || ch.isBlank()) continue;
            try { m.unsubscribe(ch); } catch (Throwable ignored) { }
        }
        subscribed = false;
    }

    public void stop() {
        if (task != null) { task.cancel(); task = null; }
        if (subscribed) unsubscribeAll();
    }

    /** Reconciles after a Redis reconnect: resubscribe and load the latest durable snapshot. */
    private void tick() {
        if (!cfg().enabled) return;
        boolean connected = isConnected();
        if (connected && (!wasConnected || !subscribed)) {
            plugin.getLogger().info("ArlShop Redis connection available; reconciling session state.");
            if (!subscribed) subscribeAll();
            reconcile();
        } else if (!connected && wasConnected) {
            plugin.getLogger().warning("ArlShop Redis connection lost; running from local database until it returns.");
        }
        wasConnected = connected;
    }

    private void reconcile() {
        ShopConfig.NetSettings n = cfg();
        if (!n.syncConfig) return;
        plugin.service().async(() -> {
            Map<String, String> files = plugin.repo().loadSnapshot();
            if (files.isEmpty()) return;
            String remote = plugin.repo().snapshotHash();
            if (remote.equals(localHash())) return;
            applySnapshot(files);
        });
    }

    private void applySnapshot(Map<String, String> files) {
        plugin.service().main(() -> {
            for (String f : cfg().syncedFiles) {
                String content = files.get(f);
                if (content != null) plugin.config().writeFileContent(f, content);
            }
            plugin.config().load();
            plugin.service().invalidateStats();
            plugin.getLogger().info("ArlShop configuration updated from network snapshot.");
        });
    }

    public String localHash() {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (String f : cfg().syncedFiles) {
                md.update(f.getBytes(StandardCharsets.UTF_8));
                md.update(plugin.config().fileContent(f).getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (Exception e) {
            return "";
        }
    }

    public void publish(String type, Map<String, String> payload) {
        ShopConfig.NetSettings n = cfg();
        if (!n.enabled) return;
        String ch = channelFor(type);
        if (ch == null || ch.isBlank()) return;
        NetworkMessaging m = messaging();
        if (m == null || !isConnected()) return;
        try {
            ShopNetworkEvent ev = ShopNetworkEvent.create(n.schemaVersion, plugin.networkId(), type, payload);
            m.publish(ch, ev.encode());
            seenEvents.add(ev.eventId);
        } catch (Throwable t) {
            plugin.getLogger().warning("ArlShop network publish failed: " + t.getMessage());
        }
    }

    /** Saves a durable snapshot to ArlDatabase and publishes the change event + cache invalidation. */
    public void publishConfig(String type) {
        ShopConfig.NetSettings n = cfg();
        if (!n.enabled) return;
        String hash = localHash();
        Map<String, String> files = new LinkedHashMap<>();
        for (String f : n.syncedFiles) files.put(f, plugin.config().fileContent(f));
        plugin.service().async(() -> {
            if (plugin.repo().ready()) plugin.repo().saveSnapshot(files, hash, plugin.networkId());
            Map<String, String> payload = new HashMap<>();
            payload.put("hash", hash);
            publish(type, payload);
            publish(ShopNetworkEvent.CACHE_INVALIDATE, payload);
        });
    }

    private void onMessage(NetworkMessage msg, String expectedType) {
        if (msg == null) return;
        ShopNetworkEvent ev = ShopNetworkEvent.decode(msg.getPayload());
        if (ev == null) {
            plugin.getLogger().warning("ArlShop ignored malformed network event.");
            return;
        }
        if (!seenEvents.add(ev.eventId)) return;
        if (ev.serverId.equals(plugin.networkId())) return;
        ShopConfig.NetSettings n = cfg();
        if (ev.schemaVersion != n.schemaVersion) {
            plugin.getLogger().warning("ArlShop ignored event with schema " + ev.schemaVersion + " (expected " + n.schemaVersion + ").");
            return;
        }
        if (ev.payload.size() > 32) {
            plugin.getLogger().warning("ArlShop ignored event with oversized payload.");
            return;
        }
        plugin.service().main(() -> apply(ev, expectedType));
    }

    private void apply(ShopNetworkEvent ev, String channelType) {
        ShopConfig.NetSettings n = cfg();
        switch (ev.type) {
            case ShopNetworkEvent.ITEM_UPDATED, ShopNetworkEvent.CATEGORY_UPDATED, ShopNetworkEvent.PRICE_UPDATED, ShopNetworkEvent.SETTINGS_UPDATED -> {
                if (ev.payload.containsKey("hash") && ev.payload.get("hash").equals(localHash())) return;
                if (!n.syncConfig) { plugin.config().load(); return; }
                plugin.service().async(() -> {
                    Map<String, String> files = plugin.repo().loadSnapshot();
                    if (!files.isEmpty()) applySnapshot(files);
                    else plugin.service().main(() -> plugin.config().load());
                });
            }
            case ShopNetworkEvent.STOCK_UPDATED -> plugin.service().invalidateStockCache();
            case ShopNetworkEvent.CACHE_INVALIDATE -> {
                plugin.service().invalidateStockCache();
                plugin.service().invalidateStats();
            }
            case ShopNetworkEvent.TRANSACTION -> {
                plugin.service().invalidateStats();
                if (plugin.config().debug()) plugin.getLogger().log(Level.INFO, "Shop network transaction event: " + ev.payload.get("txn"));
            }
            default -> plugin.getLogger().warning("ArlShop unknown network event type: " + ev.type);
        }
    }
}

package com.arlcraft.bank.network;

import com.arlcraft.core.api.ArlCoreProvider;
import com.arlcraft.core.network.NetworkMessage;
import com.arlcraft.core.network.NetworkMessaging;
import com.arlcraft.bank.service.BankService;
import com.arlcraft.bank.util.CoreLog;
import com.arlcraft.bank.util.Scheduling;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public class BankNetwork {
    private final BankService service;
    private final String serverId;
    private final String channel;
    private final boolean enabled;
    private final int seenSize;
    private final Map<String, Boolean> seen = java.util.Collections.synchronizedMap(new LinkedHashMap<>(512, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) { return size() > BankNetwork.this.seenSize; }
    });
    private volatile boolean subscribed = false;
    private volatile boolean wasConnected = false;
    private int timerTask = -1;

    public BankNetwork(BankService service, String serverId, String channel, boolean enabled, int seenSize) {
        this.service = service;
        this.serverId = (serverId == null || serverId.isBlank()) ? "unknown" : serverId;
        this.channel = (channel == null || channel.isBlank()) ? "arlbanks:sync" : channel;
        this.enabled = enabled;
        this.seenSize = Math.max(64, seenSize);
    }

    private NetworkMessaging messaging() {
        try { return ArlCoreProvider.messaging(); } catch (Throwable t) { return null; }
    }

    public boolean isConnected() {
        try { NetworkMessaging m = messaging(); return m != null && m.isConnected(); } catch (Throwable t) { return false; }
    }

    public String channel() { return channel; }
    public boolean enabled() { return enabled; }

    public void start() {
        if (!enabled) { CoreLog.info("Network sync disabled; local mode."); return; }
        if (messaging() == null) { CoreLog.info("ArlCore messaging unavailable; local mode."); return; }
        subscribe();
        wasConnected = isConnected();
        timerTask = Scheduling.timerAsync(this::tick, 1000L, 15000L);
    }

    public void stop() {
        if (timerTask >= 0) { Scheduling.cancel(timerTask); timerTask = -1; }
        NetworkMessaging m = messaging();
        if (m != null && subscribed) { try { m.unsubscribe(channel); } catch (Throwable ignored) { } }
        subscribed = false;
    }

    private synchronized void subscribe() {
        if (subscribed) return;
        NetworkMessaging m = messaging();
        if (m == null) return;
        try { m.subscribe(channel, this::onMessage); subscribed = true; } catch (Throwable t) { CoreLog.warn("Subscribe failed: " + t.getMessage()); }
    }

    private void tick() {
        boolean connected = isConnected();
        if (connected && !wasConnected) {
            CoreLog.info("Network restored; re-subscribing.");
            if (!subscribed) subscribe();
            service.clearCaches();
        }
        wasConnected = connected;
    }

    public void publish(String type, Map<String, String> payload) {
        if (!enabled || type == null) return;
        NetworkMessaging m = messaging();
        if (m == null) return;
        try {
            String eventId = UUID.randomUUID().toString();
            String raw = BankNetworkCodec.build(eventId, BankNetworkCodec.SCHEMA, serverId, System.currentTimeMillis(), type, payload);
            BankNetworkCodec.Event event = BankNetworkCodec.decode(raw);
            if (!BankNetworkCodec.validate(event)) return;
            synchronized (seen) { seen.put(eventId, Boolean.TRUE); }
            m.publish(channel, raw);
        } catch (Throwable t) { CoreLog.debug("Publish failed: " + t.getMessage()); }
    }

    public void publishBalanceChanged(UUID uuid, String currencyId) {
        if (uuid == null) return;
        Map<String, String> p = new LinkedHashMap<>();
        p.put("uuid", uuid.toString());
        if (currencyId != null) p.put("currency", currencyId);
        publish(BankNetworkCodec.TYPE_BALANCE_CHANGED, p);
    }

    public void publishAccountCreated(String accountId, UUID owner) {
        if (accountId == null || owner == null) return;
        Map<String, String> p = new LinkedHashMap<>();
        p.put("account", accountId);
        p.put("uuid", owner.toString());
        publish(BankNetworkCodec.TYPE_ACCOUNT_CREATED, p);
    }

    public void publishStatusChanged(String accountId, UUID owner, String status) {
        if (accountId == null) return;
        Map<String, String> p = new LinkedHashMap<>();
        p.put("account", accountId);
        if (owner != null) p.put("uuid", owner.toString());
        if (status != null) p.put("status", status);
        publish(BankNetworkCodec.TYPE_STATUS_CHANGED, p);
    }

    void onMessage(NetworkMessage msg) {
        if (msg == null || msg.getPayload() == null) return;
        BankNetworkCodec.Event event = BankNetworkCodec.decode(msg.getPayload());
        if (event == null) { CoreLog.warn("Ignored malformed bank network event."); return; }
        processEvent(event);
    }

    public void processRaw(String raw) { processEvent(BankNetworkCodec.decode(raw)); }

    private void processEvent(BankNetworkCodec.Event event) {
        if (event == null || !BankNetworkCodec.validate(event)) { CoreLog.warn("Ignored invalid bank network event."); return; }
        if (serverId.equals(event.serverId())) return;
        synchronized (seen) {
            if (seen.containsKey(event.eventId())) return;
            seen.put(event.eventId(), Boolean.TRUE);
        }
        handle(event);
    }

    private void handle(BankNetworkCodec.Event event) {
        try {
            Map<String, String> p = event.payload();
            switch (event.type()) {
                case BankNetworkCodec.TYPE_BALANCE_CHANGED -> {
                    String u = p.get("uuid");
                    if (u != null) service.applyRemoteBalanceChanged(java.util.UUID.fromString(u), p.get("currency"));
                }
                case BankNetworkCodec.TYPE_ACCOUNT_CREATED, BankNetworkCodec.TYPE_STATUS_CHANGED, BankNetworkCodec.TYPE_TRANSACTION -> { }
                default -> CoreLog.debug("Unknown bank network event " + event.type());
            }
        } catch (Throwable t) { CoreLog.warn("Handle failed: " + t.getMessage()); }
    }
}
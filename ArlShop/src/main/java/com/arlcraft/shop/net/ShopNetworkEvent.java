package com.arlcraft.shop.net;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Shop network event envelope:
 * {@code eventId|schemaVersion|serverId|timestamp|type|key=value;key=value}
 * Only small metadata travels over Redis; durable data stays in ArlDatabase.
 */
public final class ShopNetworkEvent {

    public static final String ITEM_UPDATED = "item-updated";
    public static final String CATEGORY_UPDATED = "category-updated";
    public static final String PRICE_UPDATED = "price-updated";
    public static final String STOCK_UPDATED = "stock-updated";
    public static final String SETTINGS_UPDATED = "settings-updated";
    public static final String TRANSACTION = "transaction-notification";
    public static final String CACHE_INVALIDATE = "cache-invalidate";

    public final String eventId;
    public final int schemaVersion;
    public final String serverId;
    public final long timestamp;
    public final String type;
    public final Map<String, String> payload;

    public ShopNetworkEvent(String eventId, int schemaVersion, String serverId, long timestamp, String type, Map<String, String> payload) {
        this.eventId = eventId == null ? "" : eventId;
        this.schemaVersion = schemaVersion;
        this.serverId = serverId == null ? "" : serverId;
        this.timestamp = timestamp;
        this.type = type == null ? "" : type;
        this.payload = payload == null ? Map.of() : Map.copyOf(payload);
    }

    public static ShopNetworkEvent create(int schemaVersion, String serverId, String type, Map<String, String> payload) {
        return new ShopNetworkEvent(UUID.randomUUID().toString(), schemaVersion, serverId, System.currentTimeMillis(), type, payload);
    }

    public String encode() {
        StringBuilder p = new StringBuilder();
        for (Map.Entry<String, String> e : payload.entrySet()) {
            if (p.length() > 0) p.append(';');
            p.append(enc(e.getKey())).append('=').append(enc(e.getValue()));
        }
        return enc(eventId) + "|" + schemaVersion + "|" + enc(serverId) + "|" + timestamp + "|" + enc(type) + "|" + p;
    }

    public static ShopNetworkEvent decode(String raw) {
        if (raw == null) return null;
        String[] parts = raw.split("\\|", -1);
        if (parts.length < 6) return null;
        try {
            String eventId = dec(parts[0]);
            int schema = Integer.parseInt(parts[1]);
            String serverId = dec(parts[2]);
            long ts = Long.parseLong(parts[3]);
            String type = dec(parts[4]);
            Map<String, String> payload = new LinkedHashMap<>();
            String body = parts[5];
            if (!body.isEmpty()) {
                for (String kv : body.split(";")) {
                    int eq = kv.indexOf('=');
                    if (eq <= 0) continue;
                    payload.put(dec(kv.substring(0, eq)), dec(kv.substring(eq + 1)));
                }
            }
            if (eventId.isBlank() || type.isBlank()) return null;
            return new ShopNetworkEvent(eventId, schema, serverId, ts, type, payload);
        } catch (Exception e) {
            return null;
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }

    private static String dec(String s) {
        return URLDecoder.decode(s, StandardCharsets.UTF_8);
    }
}

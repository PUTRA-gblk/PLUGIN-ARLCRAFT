package com.arlcraft.bank.network;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class BankNetworkCodec {
    public static final int SCHEMA = 1;
    public static final int MAX_PAYLOAD_ENTRIES = 16;
    public static final int MAX_KEY_LENGTH = 32;
    public static final int MAX_VALUE_LENGTH = 256;
    public static final int MAX_FIELD_LENGTH = 64;
    public static final int MAX_RAW_LENGTH = 4096;

    public static final String TYPE_BALANCE_CHANGED = "balance-changed";
    public static final String TYPE_ACCOUNT_CREATED = "account-created";
    public static final String TYPE_STATUS_CHANGED = "status-changed";
    public static final String TYPE_TRANSACTION = "transaction";

    public static final Set<String> TYPES = Set.of(TYPE_BALANCE_CHANGED, TYPE_ACCOUNT_CREATED, TYPE_STATUS_CHANGED, TYPE_TRANSACTION);

    private static final Set<String> FORBIDDEN_KEY_PARTS = Set.of("password", "hash", "secret", "token", "credential", "salt");

    private BankNetworkCodec() { }

    public record Event(String eventId, int schema, String serverId, long timestamp, String type, Map<String, String> payload) { }

    public static String build(String eventId, int schema, String serverId, long timestamp, String type, Map<String, String> payload) {
        StringBuilder sb = new StringBuilder();
        sb.append(enc(eventId)).append('|').append(schema).append('|').append(enc(serverId)).append('|').append(timestamp).append('|').append(enc(type)).append('|');
        if (payload != null) {
            boolean first = true;
            for (Map.Entry<String, String> e : payload.entrySet()) {
                if (!first) sb.append(';');
                first = false;
                sb.append(enc(e.getKey())).append('=').append(enc(e.getValue()));
            }
        }
        return sb.toString();
    }

    public static Event decode(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > MAX_RAW_LENGTH) return null;
        String[] parts = raw.split("\\|", -1);
        if (parts.length != 6) return null;
        try {
            String id = dec(parts[0]);
            int schema = Integer.parseInt(parts[1]);
            String server = dec(parts[2]);
            long ts = Long.parseLong(parts[3]);
            String type = dec(parts[4]);
            Map<String, String> payload = new LinkedHashMap<>();
            if (!parts[5].isEmpty()) {
                for (String kv : parts[5].split(";", -1)) {
                    int eq = kv.indexOf('=');
                    if (eq <= 0) return null;
                    payload.put(dec(kv.substring(0, eq)), dec(kv.substring(eq + 1)));
                    if (payload.size() > MAX_PAYLOAD_ENTRIES) return null;
                }
            }
            return new Event(id, schema, server, ts, type, payload);
        } catch (Exception e) { return null; }
    }

    public static boolean validate(Event event) {
        if (event == null) return false;
        if (event.schema() != SCHEMA) return false;
        if (event.eventId() == null || event.eventId().isBlank() || event.eventId().length() > MAX_FIELD_LENGTH) return false;
        if (event.serverId() == null || event.serverId().isBlank() || event.serverId().length() > MAX_FIELD_LENGTH) return false;
        if (event.type() == null || !TYPES.contains(event.type())) return false;
        if (event.timestamp() <= 0) return false;
        if (event.payload() == null || event.payload().size() > MAX_PAYLOAD_ENTRIES) return false;
        for (Map.Entry<String, String> e : event.payload().entrySet()) {
            String k = e.getKey(); String v = e.getValue();
            if (k == null || k.isBlank() || k.length() > MAX_KEY_LENGTH) return false;
            if (v == null || v.length() > MAX_VALUE_LENGTH) return false;
            String lower = k.toLowerCase(java.util.Locale.ROOT);
            for (String forbidden : FORBIDDEN_KEY_PARTS) if (lower.contains(forbidden)) return false;
        }
        String uuid = event.payload().get("uuid");
        if (uuid != null && !uuid.isBlank()) {
            try { UUID.fromString(uuid); } catch (Exception e) { return false; }
        }
        String account = event.payload().get("account");
        if (account != null && (account.isBlank() || account.length() > MAX_FIELD_LENGTH)) return false;
        return true;
    }

    private static String enc(String s) { return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8); }
    private static String dec(String s) { return URLDecoder.decode(s == null ? "" : s, StandardCharsets.UTF_8); }
}
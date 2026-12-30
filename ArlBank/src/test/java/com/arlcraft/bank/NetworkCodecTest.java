package com.arlcraft.bank;

import com.arlcraft.bank.network.BankNetworkCodec;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkCodecTest {
    @Test
    void roundTrip() {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("uuid", "12345678-1234-1234-1234-1234567890ab");
        String raw = BankNetworkCodec.build("e1", BankNetworkCodec.SCHEMA, "s1", 1000L, BankNetworkCodec.TYPE_BALANCE_CHANGED, p);
        BankNetworkCodec.Event e = BankNetworkCodec.decode(raw);
        assertNotNull(e);
        assertTrue(BankNetworkCodec.validate(e));
    }

    @Test
    void rejectForbidden() {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("password", "x");
        String raw = BankNetworkCodec.build("e2", BankNetworkCodec.SCHEMA, "s1", 1000L, BankNetworkCodec.TYPE_BALANCE_CHANGED, p);
        BankNetworkCodec.Event e = BankNetworkCodec.decode(raw);
        assertFalse(BankNetworkCodec.validate(e));
    }

    @Test
    void rejectBadSchema() {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("uuid", "12345678-1234-1234-1234-1234567890ab");
        String raw = BankNetworkCodec.build("e3", 99, "s1", 1000L, BankNetworkCodec.TYPE_BALANCE_CHANGED, p);
        BankNetworkCodec.Event e = BankNetworkCodec.decode(raw);
        assertFalse(BankNetworkCodec.validate(e));
    }
}
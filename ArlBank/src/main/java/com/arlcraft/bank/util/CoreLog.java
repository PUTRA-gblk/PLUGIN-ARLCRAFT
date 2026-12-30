package com.arlcraft.bank.util;

import com.arlcraft.core.api.ArlCoreProvider;
import com.arlcraft.core.api.ArlLoggerAPI;

public final class CoreLog {
    private CoreLog() { }

    private static ArlLoggerAPI logger() {
        try { return ArlCoreProvider.logger(); } catch (Throwable t) { return null; }
    }

    public static void info(String msg) {
        ArlLoggerAPI l = logger();
        if (l != null) l.info("[ArlBank] " + msg); else System.out.println("[ArlBank] " + msg);
    }
    public static void warn(String msg) {
        ArlLoggerAPI l = logger();
        if (l != null) l.warning("[ArlBank] " + msg); else System.err.println("[ArlBank] " + msg);
    }
    public static void debug(String msg) {
        ArlLoggerAPI l = logger();
        if (l != null) l.debug("[ArlBank] " + msg);
    }
    public static void error(String msg, Throwable t) {
        ArlLoggerAPI l = logger();
        if (l != null) l.error("[ArlBank] " + msg, t); else { System.err.println("[ArlBank] " + msg); if (t != null) t.printStackTrace(); }
    }
}
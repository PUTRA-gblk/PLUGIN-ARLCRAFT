package com.arlcraft.bank.util;

import com.arlcraft.core.api.ArlCoreProvider;
import com.arlcraft.core.api.ArlSchedulerAPI;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

public final class Scheduling {
    private static volatile Plugin plugin;

    public static void setPlugin(Plugin p) { plugin = p; }

    private Scheduling() { }

    private static ArlSchedulerAPI sched() {
        try { return ArlCoreProvider.scheduler(); } catch (Throwable t) { return null; }
    }

    public static void runSync(Runnable r) {
        ArlSchedulerAPI s = sched();
        if (s != null) { try { s.runSync(r); return; } catch (Throwable ignored) { } }
        if (plugin != null) Bukkit.getScheduler().runTask(plugin, r);
        else r.run();
    }

    public static void runAsync(Runnable r) {
        ArlSchedulerAPI s = sched();
        if (s != null) { try { s.runAsync(r); return; } catch (Throwable ignored) { } }
        if (plugin != null) Bukkit.getScheduler().runTaskAsynchronously(plugin, r);
        else new Thread(r).start();
    }

    public static int timerAsync(Runnable r, long delayMs, long periodMs) {
        ArlSchedulerAPI s = sched();
        if (s != null) {
            try { return s.runTimerAsync(r, Math.max(1, delayMs / 50), Math.max(1, periodMs / 50)); } catch (Throwable ignored) { }
        }
        return -1;
    }

    public static void cancel(int id) {
        if (id < 0) return;
        ArlSchedulerAPI s = sched();
        if (s != null) { try { s.cancel(id); } catch (Throwable ignored) { } }
    }
}
package com.arlcraft.shop.gui;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** One-shot chat input used by ArlShop admin editors. */
public final class ChatInput implements Listener {
    private final JavaPlugin plugin;
    private final Map<UUID, Consumer<String>> pending = new ConcurrentHashMap<>();

    public ChatInput(JavaPlugin plugin) { this.plugin = plugin; }

    public void request(Player p, Consumer<String> handler) { pending.put(p.getUniqueId(), handler); }
    public boolean isWaiting(UUID uuid) { return pending.containsKey(uuid); }
    public void forget(UUID uuid) { pending.remove(uuid); }
    public void cancel(Player p) { pending.remove(p.getUniqueId()); }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        Consumer<String> handler = pending.remove(id);
        if (handler == null) return;
        event.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) handler.accept(text);
        });
    }
}

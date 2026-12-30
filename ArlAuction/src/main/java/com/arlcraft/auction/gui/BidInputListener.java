package com.arlcraft.auction.gui;

import com.arlcraft.auction.service.AuctionService;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class BidInputListener implements Listener {

    private final com.arlcraft.auction.ArlAuction plugin;
    private final AuctionService service;
    private final AuctionGuiManager gui;
    private final Map<UUID, String> pending = new ConcurrentHashMap<>();

    public BidInputListener(com.arlcraft.auction.ArlAuction plugin, AuctionService service, AuctionGuiManager gui) {
        this.plugin = plugin;
        this.service = service;
        this.gui = gui;
    }

    public void request(Player p, String listingId) {
        if (p == null || listingId == null) return;
        pending.put(p.getUniqueId(), listingId);
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&6[Auction] &rType bid amount in chat for " + listingId + " (or 'cancel')."));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        String listingId = pending.get(p.getUniqueId());
        if (listingId == null) return;
        e.setCancelled(true);
        String msg = e.getMessage() == null ? "" : e.getMessage().trim();
        if (msg.equalsIgnoreCase("cancel")) {
            pending.remove(p.getUniqueId());
            Bukkit.getScheduler().runTask(plugin, () -> p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&6[Auction] &rBid cancelled.")));
            return;
        }
        long amt;
        try { amt = Long.parseLong(msg); } catch (Exception ex) {
            Bukkit.getScheduler().runTask(plugin, () -> p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&cInvalid amount.")));
            return;
        }
        pending.remove(p.getUniqueId());
        String lid = listingId;
        Bukkit.getScheduler().runTask(plugin, () -> {
            String res = service.placeBid(p, lid, amt);
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&6[Auction] &r" + res));
            gui.openMain(p);
        });
    }
}
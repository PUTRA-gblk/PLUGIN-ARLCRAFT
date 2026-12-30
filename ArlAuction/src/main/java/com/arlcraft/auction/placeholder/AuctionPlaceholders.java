package com.arlcraft.auction.placeholder;

import com.arlcraft.auction.ArlAuction;
import com.arlcraft.core.api.ArlCoreProvider;
import com.arlcraft.core.api.ArlPlaceholderAPI;

import org.bukkit.entity.Player;

public class AuctionPlaceholders {

    private final ArlAuction plugin;

    public AuctionPlaceholders(ArlAuction plugin) { this.plugin = plugin; }

    public void register() {
        ArlPlaceholderAPI ph;
        try { ph = ArlCoreProvider.placeholder(); } catch (Throwable t) { ph = null; }
        if (ph == null) { plugin.getLogger().info("ArlPlaceholder not available."); return; }
        ph.register("arlauction_active_count", p -> String.valueOf(plugin.getService().listActive(1, Integer.MAX_VALUE, "all", "newest", null, null, null).size()));
        ph.register("arlauction_player_listings", p -> String.valueOf(plugin.getService().myListings(p == null ? null : p.getUniqueId()).size()));
        ph.register("arlauction_player_bids", p -> String.valueOf(plugin.getService().getPlayerBids(p == null ? null : p.getUniqueId()).size()));
        ph.register("arlauction_highest_bid", p -> String.valueOf(plugin.getService().getHighestBidOverall()));
        ph.register("arlauction_last_sale", p -> lastSale(p));
    }

    private String selectedListing(Player p) {
        // best-effort: not tracked; return empty
        return "";
    }

    private String lastSale(Player p) {
        try {
            var h = plugin.getService().history(p == null ? null : p.getUniqueId(), "purchased");
            if (h.isEmpty()) return "-";
            return String.valueOf(h.get(0).price);
        } catch (Throwable t) { return "-"; }
    }
}
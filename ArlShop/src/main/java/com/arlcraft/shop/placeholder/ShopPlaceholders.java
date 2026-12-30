package com.arlcraft.shop.placeholder;

import com.arlcraft.core.api.ArlCoreProvider;
import com.arlcraft.core.api.ArlPlaceholderAPI;
import com.arlcraft.shop.ArlShop;
import com.arlcraft.shop.model.TxRecord;
import com.arlcraft.shop.storage.ShopRepository;

import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Registers the ArlShop placeholders on ArlCore ArlPlaceholder.
 * All database backed placeholders read the service cache and never block the calling thread.
 */
public final class ShopPlaceholders {

    private final ArlShop plugin;

    public ShopPlaceholders(ArlShop plugin) { this.plugin = plugin; }

    public void register() {
        ArlPlaceholderAPI ph;
        try { ph = ArlCoreProvider.placeholder(); } catch (Throwable t) { ph = null; }
        if (ph == null) {
            plugin.getLogger().info("ArlPlaceholder not available; ArlShop placeholders are not registered.");
            return;
        }
        ph.register("arlshop_total_categories", p -> String.valueOf(plugin.config().categories().size()));
        ph.register("arlshop_total_items", p -> String.valueOf(plugin.config().items().size()));
        ph.register("arlshop_total_transactions", p -> String.valueOf(plugin.service().cachedGlobalStats().total()));
        ph.register("arlshop_is_open", p -> String.valueOf(plugin.service().isOpen()));
        ph.register("arlshop_player_buy_count", p -> String.valueOf(stats(p).buyCount()));
        ph.register("arlshop_player_sell_count", p -> String.valueOf(stats(p).sellCount()));
        ph.register("arlshop_player_buy_total", p -> String.valueOf(stats(p).buyTotal()));
        ph.register("arlshop_player_sell_total", p -> String.valueOf(stats(p).sellTotal()));
        ph.register("arlshop_last_transaction", p -> {
            TxRecord r = stats(p).last();
            return r == null ? plugin.config().msg("last-transaction-none") : (r.itemId + " x" + r.amount);
        });
        ph.register("arlshop_last_transaction_type", p -> {
            TxRecord r = stats(p).last();
            return r == null ? plugin.config().msg("last-transaction-none") : r.type;
        });
        ph.register("arlshop_last_transaction_amount", p -> {
            TxRecord r = stats(p).last();
            return r == null ? "0" : String.valueOf(r.total);
        });
        ph.register("arlshop_last_transaction_time", p -> {
            TxRecord r = stats(p).last();
            return r == null ? "-" : plugin.config().formatTime(r.createdAt);
        });
    }

    private ShopRepository.PlayerStats stats(Player p) {
        if (p == null) return ShopRepository.PlayerStats.EMPTY;
        UUID uuid = p.getUniqueId();
        return plugin.service().cachedPlayerStats(uuid);
    }
}

package com.arlcraft.shop.command;

import com.arlcraft.shop.ArlShop;
import com.arlcraft.shop.config.ShopConfig;
import com.arlcraft.shop.model.CategoryDef;
import com.arlcraft.shop.model.ItemDef;
import com.arlcraft.shop.model.TxRecord;
import com.arlcraft.shop.storage.ShopRepository;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Admin commands: /shopadmin <gui|reload|category|item|stock|history|info|give>. */
public final class ShopAdminCommand implements CommandExecutor, TabCompleter {

    private final ArlShop plugin;

    public ShopAdminCommand(ArlShop plugin) { this.plugin = plugin; }

    private ShopConfig cfg() { return plugin.config(); }

    private boolean need(CommandSender sender, String perm) {
        if (sender.hasPermission(perm)) return true;
        sender.sendMessage(cfg().prefixed("no-permission"));
        return false;
    }

    private void line(CommandSender s, String k, String v) {
        s.sendMessage(cfg().msg("info-line", "s", k, "v", v));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "gui" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "gui", "dashboard" -> {
                if (!need(sender, "arlshop.admin.gui")) return true;
                if (!(sender instanceof Player p)) { sender.sendMessage(cfg().prefixed("player-only")); return true; }
                plugin.adminGui().openDashboard(p);
            }
            case "reload" -> {
                if (!need(sender, "arlshop.admin.reload")) return true;
                plugin.reloadAll(true, com.arlcraft.shop.net.ShopNetworkEvent.SETTINGS_UPDATED);
                sender.sendMessage(cfg().prefixed("reload-done",
                        "categories", String.valueOf(cfg().categories().size()),
                        "items", String.valueOf(cfg().items().size()),
                        "shop", cfg().shopEnabled() ? "open" : "closed",
                        "economy", plugin.economy().available() ? "available" : "not-ready",
                        "network", plugin.network().isConnected() ? "redis" : "local"));
            }
            case "category" -> {
                if (!need(sender, "arlshop.admin.category")) return true;
                if (sender instanceof Player p) {
                    plugin.adminGui().openCategories(p, 1);
                } else {
                    line(sender, "categories", String.valueOf(cfg().categories().size()));
                    for (CategoryDef c : cfg().categories().values()) line(sender, c.id, c.title + " enabled=" + c.enabled);
                }
            }
            case "item" -> {
                if (!need(sender, "arlshop.admin.item")) return true;
                if (sender instanceof Player p) {
                    plugin.adminGui().openItems(p, 1);
                } else {
                    line(sender, "items", String.valueOf(cfg().items().size()));
                    for (ItemDef d : cfg().items().values()) line(sender, d.id, d.material + " buy=" + d.buyPrice + " sell=" + d.sellPrice + " enabled=" + d.enabled);
                }
            }
            case "stock" -> {
                if (!need(sender, "arlshop.admin.stock")) return true;
                if (sender instanceof Player p) {
                    plugin.adminGui().openStock(p, 1);
                } else {
                    line(sender, "stock-enabled", String.valueOf(cfg().stockEnabled()));
                    for (ItemDef d : cfg().items().values()) if (d.isStockLimited()) line(sender, d.id, "initial stock=" + d.stock + " scope=" + d.stockScope);
                }
            }
            case "history" -> {
                if (!need(sender, "arlshop.admin.history")) return true;
                if (sender instanceof Player p) {
                    plugin.adminGui().openTransactions(p, 1, new ShopRepository.Filter(null, null, null, null));
                } else {
                    plugin.service().async(() -> {
                        List<TxRecord> rows = plugin.repo().listTx(ShopRepository.Filter.ALL, 10, 0);
                        plugin.service().main(() -> {
                            if (rows.isEmpty()) { sender.sendMessage(cfg().prefixed("history-empty")); return; }
                            sender.sendMessage(cfg().msg("history-header", "count", String.valueOf(rows.size())));
                            for (TxRecord r : rows) sender.sendMessage(cfg().msg("history-line",
                                    "txn", r.txnId, "type", r.type, "item", r.itemId, "amount", String.valueOf(r.amount),
                                    "total", String.valueOf(r.total), "currency", r.currency, "status", r.status, "player", r.playerName));
                        });
                    });
                }
            }
            case "info" -> {
                if (!need(sender, "arlshop.admin.player")) return true;
                if (args.length < 2) { sender.sendMessage(cfg().prefixed("info-usage")); return true; }
                resolveAsync(sender, args[1], (uuid, name) -> plugin.service().playerInfoAsync(uuid, name, st -> {
                    if (st.last() == null && st.buyCount() == 0 && st.sellCount() == 0 && st.buyTotal() == 0 && st.sellTotal() == 0) {
                        sender.sendMessage(cfg().prefixed("info-not-found", "player", name));
                        return;
                    }
                    sender.sendMessage(cfg().msg("info-header", "player", name));
                    line(sender, "uuid", uuid);
                    line(sender, "buy-count", String.valueOf(st.buyCount()));
                    line(sender, "sell-count", String.valueOf(st.sellCount()));
                    line(sender, "buy-total", String.valueOf(st.buyTotal()));
                    line(sender, "sell-total", String.valueOf(st.sellTotal()));
                    TxRecord last = st.last();
                    line(sender, "last-transaction", last == null ? "-" : (last.type + " " + last.itemId + " x" + last.amount + " " + last.total + " " + last.currency + " (" + cfg().formatTime(last.createdAt) + ")"));
                }));
            }
            case "give" -> {
                if (!need(sender, "arlshop.admin.give")) return true;
                if (args.length < 4) { sender.sendMessage(cfg().prefixed("give-usage")); return true; }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { sender.sendMessage(cfg().prefixed("give-player-offline")); return true; }
                ItemDef d = cfg().item(args[2]);
                if (d == null) { sender.sendMessage(cfg().prefixed("unknown-item", "item", args[2])); return true; }
                int amount;
                try { amount = Integer.parseInt(args[3]); } catch (Exception e) { sender.sendMessage(cfg().prefixed("give-invalid-amount")); return true; }
                if (amount < 1) { sender.sendMessage(cfg().prefixed("give-invalid-amount")); return true; }
                if (amount > plugin.service().maxBuy(d)) { sender.sendMessage(cfg().prefixed("give-max")); return true; }
                ItemStack proto = plugin.service().protoOf(d);
                if (plugin.service().capacity(target.getInventory(), proto, amount) < amount) { sender.sendMessage(cfg().prefixed("inventory-full")); return true; }
                int remaining = amount;
                int maxStack = Math.max(1, proto.getMaxStackSize());
                while (remaining > 0) {
                    int give = Math.min(remaining, maxStack);
                    ItemStack stack = proto.clone();
                    stack.setAmount(give);
                    target.getInventory().addItem(stack);
                    remaining -= give;
                }
                sender.sendMessage(cfg().prefixed("stock-given", "amount", String.valueOf(amount), "item", cfg().itemTitle(d), "player", target.getName()));
                plugin.getLogger().info("ArlShop admin give: " + sender.getName() + " gave " + amount + "x " + d.id + " to " + target.getName());
            }
            default -> sender.sendMessage(cfg().prefixed("unknown-command", "usage", cfg().msg("usage-admin")));
        }
        return true;
    }

    private void resolveAsync(CommandSender sender, String name, java.util.function.BiConsumer<String, String> cb) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) { cb.accept(online.getUniqueId().toString(), online.getName()); return; }
        UUID uuid = null;
        try { uuid = Bukkit.getOfflinePlayer(name).getUniqueId(); } catch (Throwable ignored) { }
        if (uuid == null) { sender.sendMessage(cfg().prefixed("info-not-found", "player", name)); return; }
        String uuidStr = uuid.toString();
        cb.accept(uuidStr, name);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length <= 1) {
            for (String s : List.of("gui", "reload", "category", "item", "stock", "history", "info", "give")) {
                if (args.length == 0 || s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            }
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("info") && args.length == 2) {
            for (Player p : Bukkit.getOnlinePlayers()) if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(p.getName());
        } else if (sub.equals("give")) {
            if (args.length == 2) for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
            if (args.length == 3) for (Map.Entry<String, ItemDef> e : cfg().items().entrySet()) if (e.getKey().startsWith(args[2].toUpperCase(Locale.ROOT))) out.add(e.getKey());
        }
        return out;
    }
}

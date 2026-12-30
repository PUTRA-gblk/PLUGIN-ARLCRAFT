package com.arlcraft.auction.command;

import com.arlcraft.auction.ArlAuction;
import com.arlcraft.auction.config.ConfigManager;
import com.arlcraft.auction.gui.AuctionGuiManager;
import com.arlcraft.auction.service.AuctionService;
import com.arlcraft.permissions.api.ArlPermissionsAPI;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public class AuctionCommand implements CommandExecutor, TabCompleter {
    private final ArlAuction plugin;
    private final AuctionService service;
    private final AuctionGuiManager gui;
    private final ConfigManager config;

    public AuctionCommand(ArlAuction plugin, AuctionService service, AuctionGuiManager gui, ConfigManager config) {
        this.plugin = plugin; this.service = service; this.gui = gui; this.config = config;
    }

    private boolean perm(CommandSender s, String p) {
        if (s.hasPermission(p)) return true;
        try {
            ArlPermissionsAPI api = (ArlPermissionsAPI) Bukkit.getServicesManager().getRegistration(ArlPermissionsAPI.class).getProvider();
            if (api != null && s instanceof Player pl) return api.has(pl.getUniqueId(), p);
        } catch (Throwable ignored) {}
        return false;
    }

    private void msg(CommandSender s, String m) { s.sendMessage(ChatColor.translateAlternateColorCodes('&', config.msg("prefix") + m)); }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) { if (!perm(p,"arlauction.use")) { msg(p,"&cNo permission."); return true;} gui.openMain(p); }
            else sender.sendMessage("Usage: /ah ...");
            return true;
        }
        String sub = args[0].toLowerCase();
        switch (sub) {
            case "help" -> { sender.sendMessage("/ah, /ah sell <price>, /ah search <kw>, /ah category <cat>, /ah listings, /ah history, /ah mailbox, /ah cancel <id>, /ah bid <id> <amount>, /ah buyout <id>, /ah admin"); return true; }
            case "sell" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (!perm(p,"arlauction.sell")) { msg(p,"&cNo permission."); return true; }
                if (args.length < 2) { msg(p,"Usage: /ah sell <price>"); return true; }
                long price; try { price = Long.parseLong(args[1]); } catch (Exception e) { msg(p, config.msg("invalid-price")); return true; }
                if (price < config.minPrice() || price > config.maxPrice()) { msg(p, config.msg("invalid-price")); return true; }
                // if item in hand, create listing directly
                if (p.getInventory().getItemInMainHand() != null && p.getInventory().getItemInMainHand().getType() != org.bukkit.Material.AIR) {
                    org.bukkit.inventory.ItemStack it = p.getInventory().getItemInMainHand();
                    p.getInventory().setItemInMainHand(null);
                    String res = service.createListing(p, it, price, config.defaultDurationHours(), "misc");
                    msg(p, res);
                    return true;
                }
                // else open sell GUI with pending price
                gui.setPendingSellPrice(p.getUniqueId(), price);
                gui.openSell(p);
                return true;
            }
            case "search" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (!perm(p,"arlauction.search")) { msg(p,"&cNo permission."); return true; }
                String kw = String.join(" ", Arrays.copyOfRange(args,1,args.length));
                var list = service.listActive(1, 45, "all", "newest", kw, null, null);
                msg(p, "Found " + list.size() + " listings.");
                gui.setMainKeyword(p, kw);
                gui.openMain(p);
                return true;
            }
            case "category" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (args.length < 2) { msg(p,"Usage: /ah category <category>"); return true; }
                // store category not implemented in gui map; open main
                gui.openMain(p);
                return true;
            }
            case "listings", "my" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (!perm(p,"arlauction.use")) { msg(p,"&cNo permission."); return true; }
                gui.openMyListings(p);
                return true;
            }
            case "history" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (!perm(p,"arlauction.history")) { msg(p,"&cNo permission."); return true; }
                gui.openHistory(p);
                return true;
            }
            case "mailbox" -> {
                if (!(sender instanceof Player p)) {
                    // admin mailbox view
                    if (args.length < 2) { sender.sendMessage("Usage: /ah mailbox <player>"); return true; }
                    Player t = Bukkit.getPlayerExact(args[1]);
                    if (t == null) { sender.sendMessage("Player not found."); return true; }
                    gui.openMailbox(t);
                    return true;
                }
                if (!perm(p,"arlauction.mailbox")) { msg(p,"&cNo permission."); return true; }
                gui.openMailbox(p);
                return true;
            }
            case "bid" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (!perm(p,"arlauction.bid")) { msg(p,"&cNo permission."); return true; }
                if (args.length < 3) { msg(p,"Usage: /ah bid <listing-id> <amount>"); return true; }
                long amt; try { amt = Long.parseLong(args[2]); } catch (Exception e) { msg(p, config.msg("invalid-amount")); return true; }
                if (amt <= 0) { msg(p, config.msg("invalid-amount")); return true; }
                String r = service.placeBid(p, args[1], amt);
                msg(p, r);
                return true;
            }
            case "buyout" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (!perm(p,"arlauction.buyout")) { msg(p,"&cNo permission."); return true; }
                if (args.length < 2) { msg(p,"Usage: /ah buyout <listing-id>"); return true; }
                String r2 = service.buyout(p, args[1], p.getUniqueId() + ":" + args[1] + ":buyout");
                msg(p, r2);
                return true;
            }
            case "cancel" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (!perm(p,"arlauction.cancel")) { msg(p,"&cNo permission."); return true; }
                if (args.length < 2) { msg(p,"Usage: /ah cancel <listing-id>"); return true; }
                String res = service.cancel(p, args[1], "player", false);
                msg(p, res);
                return true;
            }
            case "admin" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (!perm(p,"arlauction.admin")) { msg(p,"&cNo permission."); return true; }
                if (args.length == 1) { gui.openAdmin(p); return true; }
                String a = args[1].toLowerCase();
                switch (a) {
                    case "reload" -> { if (!perm(p,"arlauction.admin.reload")) { msg(p,"&cNo permission."); return true;} config.reload(); dbReload(); msg(p,"Reloaded."); return true; }
                    case "listing" -> {
                        if (args.length < 3) { msg(p,"Usage: /ah admin listing info|remove|expire <id>"); return true; }
                        String act = args[2].toLowerCase();
                        if (act.equals("info")) {
                            if (args.length < 4) { msg(p,"Usage: ... info <id>"); return true; }
                            var l = service.getListing(args[3]);
                            if (l == null) { msg(p,"Listing not found."); return true; }
                            msg(p, l.listingId + " " + l.status + " " + l.price);
                            return true;
                        }
                        if (act.equals("remove")) {
                            if (args.length < 5) { msg(p,"Usage: ... remove <id> <reason>"); return true; }
                            if (!perm(p,"arlauction.admin.remove")) { msg(p,"&cNo permission."); return true; }
                            String reason = String.join(" ", Arrays.copyOfRange(args,4,args.length));
                            msg(p, service.removeListing(args[3], p, reason));
                            return true;
                        }
                        if (act.equals("expire")) {
                            if (args.length < 4) { msg(p,"Usage: ... expire <id>"); return true; }
                            if (!perm(p,"arlauction.admin.expire")) { msg(p,"&cNo permission."); return true; }
                            msg(p, service.forceExpire(args[3], p));
                            return true;
                        }
                        return true;
                    }
                    case "player" -> {
                        if (args.length < 3) { msg(p,"Usage: /ah admin player <player>"); return true; }
                        Player t = Bukkit.getPlayerExact(args[2]);
                        if (t == null) { msg(p,"Player not found."); return true; }
                        gui.openMyListings(t);
                        return true;
                    }
                    case "refund" -> {
                        if (args.length < 4) { msg(p,"Usage: /ah admin refund <tx-id> <reason>"); return true; }
                        if (!perm(p,"arlauction.admin.refund")) { msg(p,"&cNo permission."); return true; }
                        String reason = String.join(" ", Arrays.copyOfRange(args,3,args.length));
                        msg(p, service.refundTransaction(args[2], p, reason));
                        return true;
                    }
                    case "mailbox" -> {
                        if (args.length < 3) { msg(p,"Usage: /ah admin mailbox <player>"); return true; }
                        if (!perm(p,"arlauction.admin.mailbox")) { msg(p,"&cNo permission."); return true; }
                        Player t = Bukkit.getPlayerExact(args[2]);
                        if (t == null) { msg(p,"Player not found."); return true; }
                        gui.openMailbox(t);
                        return true;
                    }
                    case "status" -> {
                        msg(p, "ArlAuction OK");
                        return true;
                    }
                    default -> { msg(p,"Unknown admin subcommand."); return true; }
                }
            }
            default -> { msg(sender, "Unknown subcommand. /ah help"); return true; }
        }
    }

    private void dbReload() {
        // no-op
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.addAll(Arrays.asList("sell","search","category","listings","history","mailbox","cancel","bid","buyout","help","admin"));
        } else if (args.length == 2) {
            String sub = args[0].toLowerCase();
            if (sub.equals("admin")) {
                out.addAll(Arrays.asList("reload","listing","player","refund","mailbox","status"));
            } else if (sub.equals("listing") || sub.equals("cancel") || sub.equals("bid") || sub.equals("buyout")) {
                try {
                    for (var l : service.listActive(1, 45, "all", "newest", null, null, null)) out.add(l.listingId);
                } catch (Throwable ignored) {}
            } else if (sub.equals("category")) {
                try {
                    for (String k : config.getCategories().getConfigurationSection("categories").getKeys(false)) out.add(k);
                } catch (Throwable ignored) {}
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("admin") && args[1].equalsIgnoreCase("listing")) {
            out.addAll(Arrays.asList("info","remove","expire"));
        } else if (args.length == 4 && args[0].equalsIgnoreCase("admin") && args[1].equalsIgnoreCase("listing")) {
            try { for (var l : service.listActive(1, 45, "all", "newest", null, null, null)) out.add(l.listingId); } catch (Throwable ignored) {}
        }
        String last = args[args.length-1].toLowerCase();
        out.removeIf(s -> !s.toLowerCase().startsWith(last));
        return out;
    }
}

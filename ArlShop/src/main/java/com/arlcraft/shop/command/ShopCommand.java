package com.arlcraft.shop.command;

import com.arlcraft.shop.ArlShop;
import com.arlcraft.shop.config.ShopConfig;
import com.arlcraft.shop.model.CategoryDef;
import com.arlcraft.shop.model.ItemDef;
import com.arlcraft.shop.service.ShopService;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Player shop commands: /shop [category|sell|sellall|search|history|buy]. */
public final class ShopCommand implements CommandExecutor, TabCompleter {

    private final ArlShop plugin;

    public ShopCommand(ArlShop plugin) { this.plugin = plugin; }

    private ShopService service() { return plugin.service(); }
    private ShopConfig cfg() { return plugin.config(); }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(cfg().prefixed("player-only"));
            return true;
        }
        if (args.length == 0) {
            if (!p.hasPermission("arlshop.use")) { service().send(p, "no-permission"); return true; }
            plugin.playerGui().openMain(p);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "category" -> {
                if (!p.hasPermission("arlshop.use")) { service().send(p, "no-permission"); return true; }
                if (args.length < 2) { service().send(p, "unknown-command", "usage", cfg().msg("usage-shop")); return true; }
                CategoryDef c = cfg().category(args[1]);
                if (c == null || !service().categoryVisible(p, c)) { service().send(p, "unknown-item", "item", args[1]); return true; }
                plugin.playerGui().openCategory(p, c.id, 1);
            }
            case "sell" -> {
                if (!p.hasPermission("arlshop.sell")) { service().send(p, "no-permission"); return true; }
                if (args.length >= 2 && args[1].equalsIgnoreCase("confirm")) service().sellHandConfirm(p);
                else service().sellHandPreview(p);
            }
            case "sellall" -> {
                if (!p.hasPermission("arlshop.sellall")) { service().send(p, "no-permission"); return true; }
                if (args.length >= 2 && args[1].equalsIgnoreCase("confirm")) service().sellAllConfirm(p);
                else {
                    service().sellAllPreview(p);
                    if (service().pendingSellAll(p.getUniqueId()) != null) plugin.playerGui().openSellAll(p, 1);
                }
            }
            case "search" -> {
                if (!p.hasPermission("arlshop.search")) { service().send(p, "no-permission"); return true; }
                if (args.length < 2) { service().send(p, "prompt-search"); return true; }
                plugin.playerGui().openSearch(p, String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)), 1);
            }
            case "history" -> {
                if (!p.hasPermission("arlshop.history")) { service().send(p, "no-permission"); return true; }
                plugin.playerGui().openHistory(p, 1);
            }
            case "buy" -> {
                if (!p.hasPermission("arlshop.use")) { service().send(p, "no-permission"); return true; }
                if (args.length < 3) { service().send(p, "unknown-command", "usage", cfg().msg("usage-shop")); return true; }
                int amount;
                try { amount = Integer.parseInt(args[2]); } catch (Exception e) { service().send(p, "invalid-amount", "max", String.valueOf(cfg().buyMaxQuantity())); return true; }
                if (args.length >= 4 && args[3].equalsIgnoreCase("confirm")) service().buyConfirmCommand(p, args[1], amount);
                else service().buyPreviewCommand(p, args[1], amount);
            }
            default -> service().send(p, "unknown-command", "usage", cfg().msg("usage-shop"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!(sender instanceof Player p) || args.length == 0) return out;
        if (args.length == 1) {
            for (String s : List.of("category", "sell", "sellall", "search", "history", "buy")) {
                String perm = switch (s) {
                    case "sell" -> "arlshop.sell";
                    case "sellall" -> "arlshop.sellall";
                    case "search" -> "arlshop.search";
                    case "history" -> "arlshop.history";
                    default -> "arlshop.use";
                };
                if (p.hasPermission(perm) && s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            }
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("category") && args.length == 2) {
            for (CategoryDef c : service().visibleCategories(p)) if (c.id.startsWith(args[1].toUpperCase(Locale.ROOT))) out.add(c.id);
        } else if (sub.equals("buy") && args.length == 2) {
            for (ItemDef d : cfg().items().values()) if (d.id.startsWith(args[1].toUpperCase(Locale.ROOT))) out.add(d.id);
        } else if ((sub.equals("sell") || sub.equals("sellall") || sub.equals("buy")) && args.length == (sub.equals("buy") ? 4 : 2)) {
            if ("confirm".startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))) out.add("confirm");
        }
        return out;
    }
}

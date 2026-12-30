package com.arlcraft.shop.command;

import com.arlcraft.shop.ArlShop;
import com.arlcraft.shop.config.ShopConfig;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Legacy /sell command, kept and mapped to the safe sell preview/confirm flow. */
public final class SellCommand implements CommandExecutor, TabCompleter {

    private final ArlShop plugin;

    public SellCommand(ArlShop plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        ShopConfig cfg = plugin.config();
        if (!(sender instanceof Player p)) { sender.sendMessage(cfg.prefixed("player-only")); return true; }
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "hand";
        switch (sub) {
            case "all" -> {
                if (!p.hasPermission("arlshop.sellall")) { plugin.service().send(p, "no-permission"); return true; }
                plugin.service().sellAllPreview(p);
                if (plugin.service().pendingSellAll(p.getUniqueId()) != null) plugin.playerGui().openSellAll(p, 1);
            }
            case "confirm" -> {
                if (!p.hasPermission("arlshop.sell")) { plugin.service().send(p, "no-permission"); return true; }
                plugin.service().sellHandConfirm(p);
            }
            default -> {
                if (!p.hasPermission("arlshop.sell")) { plugin.service().send(p, "no-permission"); return true; }
                plugin.service().sellHandPreview(p);
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("hand", "all", "confirm")) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        }
        return out;
    }
}

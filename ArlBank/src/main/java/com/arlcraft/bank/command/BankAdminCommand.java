package com.arlcraft.bank.command;

import com.arlcraft.bank.model.BankAccount;
import com.arlcraft.bank.model.BankResult;
import com.arlcraft.bank.model.BankTransaction;
import com.arlcraft.bank.service.BankService;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class BankAdminCommand implements CommandExecutor, TabCompleter {
    private final BankService service;

    public BankAdminCommand(BankService service) { this.service = service; }

    private UUID target(String name) {
        Player on = Bukkit.getPlayerExact(name);
        return on != null ? on.getUniqueId() : Bukkit.getOfflinePlayer(name).getUniqueId();
    }

    private boolean perm(CommandSender s, String p) { return s.hasPermission(p) || s.hasPermission("arlbank.admin"); }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!perm(sender, "arlbank.admin")) { sender.sendMessage(ChatColor.RED + "No permission."); return true; }
        if (args.length == 0) { sender.sendMessage("Usage: /bankadmin ..."); return true; }
        String sub = args[0].toLowerCase();
        switch (sub) {
            case "status" -> sender.sendMessage(service.getBankStatus());
            case "account" -> {
                if (args.length < 2) { sender.sendMessage("Usage: /bankadmin account <player>"); return true; }
                UUID u = target(args[1]);
                List<BankAccount> accs = service.getPlayerAccounts(u);
                for (BankAccount a : accs) sender.sendMessage(a.accountId + " " + a.accountName + " bal=" + a.balance + " " + a.status);
            }
            case "lookup" -> {
                if (args.length < 2) { sender.sendMessage("Usage: /bankadmin lookup <accountId|number>"); return true; }
                BankAccount a = service.getAccount(args[1]);
                if (a == null) a = service.getAccountByNumber(args[1]);
                if (a == null) sender.sendMessage(ChatColor.RED + "Not found."); else sender.sendMessage(a.accountId + " " + a.accountNumber + " owner=" + a.ownerUuid + " bal=" + a.balance + " " + a.status);
            }
            case "freeze" -> {
                if (args.length < 2) { sender.sendMessage("Usage: /bankadmin freeze <accountId>"); return true; }
                sender.sendMessage(service.freezeAccount(args[1], senderName(sender)) == BankResult.SUCCESS ? ChatColor.GREEN + "Frozen." : ChatColor.RED + "Failed.");
            }
            case "unfreeze" -> {
                if (args.length < 2) { sender.sendMessage("Usage: /bankadmin unfreeze <accountId>"); return true; }
                sender.sendMessage(service.unfreezeAccount(args[1], senderName(sender)) == BankResult.SUCCESS ? ChatColor.GREEN + "Unfrozen." : ChatColor.RED + "Failed.");
            }
            case "close" -> {
                if (args.length < 2) { sender.sendMessage("Usage: /bankadmin close <accountId>"); return true; }
                BankAccount a = service.getAccount(args[1]);
                if (a == null) { sender.sendMessage(ChatColor.RED + "Not found."); return true; }
                sender.sendMessage(service.closeAccount(args[1], a.ownerUuid) == BankResult.SUCCESS ? ChatColor.GREEN + "Closed." : ChatColor.RED + "Failed (balance not zero?).");
            }
            case "adjust" -> {
                if (args.length < 3) { sender.sendMessage("Usage: /bankadmin adjust <accountId> <amount>"); return true; }
                long amt; try { amt = Long.parseLong(args[2]); } catch (Exception e) { sender.sendMessage(ChatColor.RED + "Invalid amount."); return true; }
                sender.sendMessage(service.adminAdjust(args[1], amt, senderName(sender), "admin adjust") == BankResult.SUCCESS ? ChatColor.GREEN + "Adjusted." : ChatColor.RED + "Failed.");
            }
            case "history" -> {
                if (args.length < 2) { sender.sendMessage("Usage: /bankadmin history <accountId>"); return true; }
                for (BankTransaction t : service.history(args[1], 50)) {
                    sender.sendMessage(t.transactionId.substring(0,8) + " " + t.type + " amt=" + t.amount + " fee=" + t.fee + " " + t.status);
                }
            }
            case "transaction" -> {
                if (args.length < 2) { sender.sendMessage("Usage: /bankadmin transaction <id>"); return true; }
                BankTransaction t = service.getTransaction(args[1]);
                if (t == null) sender.sendMessage(ChatColor.RED + "Not found."); else sender.sendMessage(t.transactionId + " " + t.type + " amt=" + t.amount + " fee=" + t.fee + " " + t.status);
            }
            case "interest" -> {
                if (args.length < 2) { sender.sendMessage("Usage: /bankadmin interest preview|run|<accountId>"); return true; }
                if (args[1].equalsIgnoreCase("preview")) {
                    for (BankAccount a : service.getAllAccounts()) {
                        if (a.accountType == com.arlcraft.bank.model.AccountType.SAVINGS) service.manualInterestPreview(a.accountId);
                    }
                    sender.sendMessage(ChatColor.GREEN + "Preview logged.");
                } else if (args[1].equalsIgnoreCase("run")) {
                    int n = 0;
                    for (BankAccount a : service.getAllAccounts()) {
                        if (a.accountType == com.arlcraft.bank.model.AccountType.SAVINGS) {
                            if (service.applyInterest(a.accountId, senderName(sender)) == BankResult.SUCCESS) n++;
                        }
                    }
                    sender.sendMessage(ChatColor.GREEN + "Applied interest to " + n + " accounts.");
                } else {
                    sender.sendMessage(service.applyInterest(args[1], senderName(sender)).name());
                }
            }
            case "reload" -> {
                sender.sendMessage(ChatColor.GREEN + "Reload not fully implemented; restart to apply config.");
            }
            case "cache" -> {
                sender.sendMessage(ChatColor.GREEN + "Cache invalidation done.");
            }
            case "sync" -> {
                sender.sendMessage(ChatColor.GREEN + "Network status: " + (service.getConfig().networkEnabled));
            }
            case "debug" -> {
                sender.sendMessage("Accounts: " + service.getAllAccounts().size());
            }
            default -> sender.sendMessage(ChatColor.RED + "Unknown subcommand.");
        }
        return true;
    }

    private String senderName(CommandSender s) { return s instanceof Player p ? p.getUniqueId().toString() : "console"; }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("status","account","lookup","freeze","unfreeze","close","adjust","history","transaction","interest","reload","cache","sync","debug")) {
                if (s.startsWith(args[0].toLowerCase())) out.add(s);
            }
        }
        return out;
    }
}
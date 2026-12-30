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

public class BankCommand implements CommandExecutor, TabCompleter {
    private final BankService service;
    private final com.arlcraft.bank.ArlBank plugin;

    public BankCommand(com.arlcraft.bank.ArlBank plugin, BankService service) { this.plugin = plugin; this.service = service; }

    private BankAccount defaultAccount(Player p) {
        List<BankAccount> accs = service.getPlayerAccounts(p.getUniqueId());
        return accs.isEmpty() ? null : accs.get(0);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
        if (!p.hasPermission("arlbank.use")) { noPerm(sender); return true; }
        if (args.length == 0) {
            List<BankAccount> accs = service.getPlayerAccounts(p.getUniqueId());
            if (accs.isEmpty()) sender.sendMessage(ChatColor.YELLOW + "No bank accounts. Use /bank create.");
            else for (BankAccount a : accs) sender.sendMessage(ChatColor.GRAY + a.accountId + " " + a.accountName + " balance=" + a.balance + " status=" + a.status);
            return true;
        }
        String sub = args[0].toLowerCase();
        switch (sub) {
            case "create" -> {
                BankAccount a = service.createAccount(p.getUniqueId(), "PERSONAL", "MONEY");
                sender.sendMessage(a == null ? ChatColor.RED + "Failed to create account." : ChatColor.GREEN + "Created account " + a.accountId + " number=" + a.accountNumber);
            }
            case "accounts" -> {
                List<BankAccount> accs = service.getPlayerAccounts(p.getUniqueId());
                if (accs.isEmpty()) sender.sendMessage(ChatColor.YELLOW + "No accounts.");
                for (BankAccount a : accs) sender.sendMessage(ChatColor.GRAY + a.accountId + " " + a.accountName + " bal=" + a.balance + " " + a.status);
            }
            case "info", "balance" -> {
                List<BankAccount> accs = service.getPlayerAccounts(p.getUniqueId());
                if (accs.isEmpty()) sender.sendMessage(ChatColor.YELLOW + "No accounts.");
                for (BankAccount a : accs) sender.sendMessage(ChatColor.GRAY + a.accountName + " (" + a.accountId + ") bal=" + a.balance + " " + a.status);
            }
            case "deposit" -> {
                if (args.length < 2) { sender.sendMessage("Usage: /bank deposit <amount> [accountId]"); return true; }
                BankAccount acc = defaultAccount(p);
                if (args.length >= 3) acc = service.getAccount(args[2]);
                if (acc == null) { sender.sendMessage(ChatColor.RED + "Account not found."); return true; }
                long amt; try { amt = Long.parseLong(args[1]); } catch (Exception e) { sender.sendMessage(ChatColor.RED + "Invalid amount."); return true; }
                BankResult r = service.deposit(acc.accountId, amt, p.getUniqueId(), null);
                sender.sendMessage(r == BankResult.SUCCESS ? ChatColor.GREEN + "Deposited." : ChatColor.RED + r.name());
            }
            case "withdraw" -> {
                if (args.length < 2) { sender.sendMessage("Usage: /bank withdraw <amount> [accountId]"); return true; }
                BankAccount acc = defaultAccount(p);
                if (args.length >= 3) acc = service.getAccount(args[2]);
                if (acc == null) { sender.sendMessage(ChatColor.RED + "Account not found."); return true; }
                long amt; try { amt = Long.parseLong(args[1]); } catch (Exception e) { sender.sendMessage(ChatColor.RED + "Invalid amount."); return true; }
                BankResult r = service.withdraw(acc.accountId, amt, p.getUniqueId(), null);
                sender.sendMessage(r == BankResult.SUCCESS ? ChatColor.GREEN + "Withdrawn." : ChatColor.RED + r.name());
            }
            case "transfer" -> {
                if (args.length < 3) { sender.sendMessage("Usage: /bank transfer <targetAccountOrNumber> <amount> [sourceAccountId]"); return true; }
                BankAccount src = defaultAccount(p);
                if (args.length >= 4) src = service.getAccount(args[3]);
                if (src == null) { sender.sendMessage(ChatColor.RED + "Source account not found."); return true; }
                long amt; try { amt = Long.parseLong(args[2]); } catch (Exception e) { sender.sendMessage(ChatColor.RED + "Invalid amount."); return true; }
                BankResult r = service.transfer(src.accountId, args[1], amt, p.getUniqueId(), null);
                sender.sendMessage(r == BankResult.SUCCESS ? ChatColor.GREEN + "Transferred." : ChatColor.RED + r.name());
            }
            case "history" -> {
                BankAccount acc = defaultAccount(p);
                if (acc == null) { sender.sendMessage(ChatColor.YELLOW + "No accounts."); return true; }
                List<BankTransaction> list = service.history(acc.accountId, 20);
                sender.sendMessage(ChatColor.YELLOW + "History:");
                for (BankTransaction t : list) sender.sendMessage(ChatColor.GRAY + t.transactionId.substring(0,8) + " " + t.type + " amt=" + t.amount + " fee=" + t.fee + " " + t.status);
            }
            case "savings" -> {
                if (args.length >= 2 && args[1].equalsIgnoreCase("create")) {
                    BankAccount a = service.createSavingsAccount(p.getUniqueId(), "MONEY", "Savings", null);
                    sender.sendMessage(a == null ? ChatColor.RED + "Failed." : ChatColor.GREEN + "Created savings " + a.accountId);
                } else {
                    List<BankAccount> sav = service.getSavingsAccounts(p.getUniqueId());
                    if (sav.isEmpty()) sender.sendMessage(ChatColor.YELLOW + "No savings accounts.");
                    for (BankAccount a : sav) sender.sendMessage(ChatColor.GRAY + a.accountId + " bal=" + a.balance);
                }
            }
            case "menu" -> plugin.openBankMenu(p);
            case "interest" -> {
                BankAccount acc = defaultAccount(p);
                if (acc == null) { sender.sendMessage(ChatColor.RED + "No account."); return true; }
                BankResult r = service.calculateInterest(acc.accountId);
                sender.sendMessage(r == BankResult.SUCCESS ? ChatColor.GREEN + "Interest applied." : ChatColor.RED + r.name());
            }
            case "help" -> {
                sender.sendMessage(ChatColor.YELLOW + "/bank create | accounts | deposit <amt> [id] | withdraw <amt> [id] | transfer <target> <amt> [srcId] | history | savings [create] | interest | menu");
            }
            default -> sender.sendMessage(ChatColor.RED + "Unknown subcommand.");
        }
        return true;
    }

    private void noPerm(CommandSender s) { s.sendMessage(ChatColor.RED + "No permission."); }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("create","accounts","info","balance","deposit","withdraw","transfer","history","savings","interest","menu","help")) {
                if (s.startsWith(args[0].toLowerCase())) out.add(s);
            }
        }
        return out;
    }
}
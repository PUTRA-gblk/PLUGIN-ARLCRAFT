package com.arlcraft.bank.placeholder;

import com.arlcraft.bank.model.BankAccount;
import com.arlcraft.bank.service.BankService;
import com.arlcraft.core.api.ArlCoreProvider;
import com.arlcraft.core.api.ArlPlaceholderAPI;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

public final class BankPlaceholders {
    public static final String OWNER = "ArlBank";

    private BankPlaceholders() { }

    public static void register(BankService service) {
        ArlPlaceholderAPI api;
        try { api = ArlCoreProvider.placeholder(); } catch (Throwable t) { return; }
        if (api == null) return;
        try { api.registerOwner(OWNER, java.util.List.of("ArlCore", "ArlBank")); } catch (Throwable ignored) { }
        try { api.registerProvider(OWNER, new Object()); } catch (Throwable ignored) { }

        reg(api, "arlbank_account_count", p -> count(service, p));
        reg(api, "arlbank_balance", p -> balance(service, p, false));
        reg(api, "arlbank_balance_formatted", p -> balance(service, p, true));
        reg(api, "arlbank_account_number", p -> field(service, p, "number"));
        reg(api, "arlbank_account_name", p -> field(service, p, "name"));
        reg(api, "arlbank_account_status", p -> field(service, p, "status"));
        reg(api, "arlbank_savings_balance", p -> savings(service, p));
        reg(api, "arlbank_total_balance", p -> total(service, p));
    }

    public static void unregister() {
        ArlPlaceholderAPI api;
        try { api = ArlCoreProvider.placeholder(); } catch (Throwable t) { return; }
        if (api == null) return;
        try { api.unregisterOwner(OWNER); } catch (Throwable ignored) { }
        try { api.unregisterProvider(OWNER); } catch (Throwable ignored) { }
    }

    private static void reg(ArlPlaceholderAPI api, String key, java.util.function.Function<Player, String> fn) {
        try { api.register(key, fn); } catch (Throwable ignored) { }
        try { api.registerPlaceholder(OWNER, key, fn); } catch (Throwable ignored) { }
    }

    private static List<BankAccount> accounts(BankService service, Player p) {
        if (service == null || p == null) return List.of();
        return service.getPlayerAccounts(p.getUniqueId());
    }

    private static String count(BankService service, Player p) {
        return String.valueOf(accounts(service, p).size());
    }

    private static String balance(BankService service, Player p, boolean formatted) {
        List<BankAccount> list = accounts(service, p);
        if (list.isEmpty()) return formatted ? "0" : "0";
        BankAccount a = list.get(0);
        return formatted ? String.valueOf(a.balance) : String.valueOf(a.balance);
    }

    private static String field(BankService service, Player p, String field) {
        List<BankAccount> list = accounts(service, p);
        if (list.isEmpty()) return "";
        BankAccount a = list.get(0);
        return switch (field) {
            case "number" -> a.accountNumber == null ? "" : a.accountNumber;
            case "name" -> a.accountName == null ? "" : a.accountName;
            case "status" -> a.status == null ? "" : a.status.name();
            default -> "";
        };
    }

    private static String savings(BankService service, Player p) {
        long total = 0;
        for (BankAccount a : accounts(service, p)) {
            if (a.accountType == com.arlcraft.bank.model.AccountType.SAVINGS) total += a.balance;
        }
        return String.valueOf(total);
    }

    private static String total(BankService service, Player p) {
        long total = 0;
        for (BankAccount a : accounts(service, p)) total += a.balance;
        return String.valueOf(total);
    }
}
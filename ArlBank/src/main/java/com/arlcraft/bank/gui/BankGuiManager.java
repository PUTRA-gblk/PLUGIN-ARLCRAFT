package com.arlcraft.bank.gui;

import com.arlcraft.bank.ArlBank;
import com.arlcraft.bank.model.BankAccount;
import com.arlcraft.bank.model.BankTransaction;
import com.arlcraft.bank.service.BankService;
import com.arlcraft.gui.api.ArlGUIAPI;
import com.arlcraft.gui.core.GuiInstance;
import com.arlcraft.gui.pagination.Pagination;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class BankGuiManager implements Listener {
    private final ArlBank plugin;

    private com.arlcraft.bank.model.BankAccount defaultAccount(Player p) {
        java.util.List<com.arlcraft.bank.model.BankAccount> accs = service.getPlayerAccounts(p.getUniqueId());
        if (accs.isEmpty()) {
            return service.createAccount(p.getUniqueId(), "PERSONAL", "MONEY");
        }
        return accs.get(0);
    }
    private final BankService service;
    private final ArlGUIAPI api;

    private final Map<UUID, String> pendingInput = new HashMap<>();
    private final Map<UUID, UUID> transferTarget = new HashMap<>();
    private final Map<UUID, Long> transferAmount = new HashMap<>();
    private final Map<UUID, Runnable> pendingConfirm = new HashMap<>();
    private final Map<UUID, String> confirmPrevious = new HashMap<>();

    private final Map<UUID, Pagination> historyPagination = new HashMap<>();

    private GuiInstance mainGui, depositGui, withdrawGui, transferGui, historyGui, confirmGui, interestGui;

    private static final long[] FIXED_AMOUNTS = {100, 500, 1000, 5000};
    private static final int[] FIXED_SLOTS = {10, 12, 14, 16};

    public BankGuiManager(ArlBank plugin, BankService service) {
        this.plugin = plugin;
        this.service = service;
        this.api = ArlGUIAPI.get();
        if (api == null || !api.isReady()) return;
        build();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    // ------------------------------------------------------------------
    // Item helpers
    // ------------------------------------------------------------------

    private ItemStack item(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
            if (lore.length > 0) {
                List<String> l = new ArrayList<>();
                for (String s : lore) l.add(ChatColor.translateAlternateColorCodes('&', s));
                meta.setLore(l);
            }
            it.setItemMeta(meta);
        }
        return it;
    }

    private ItemStack headItem(String name, String lore) {
        ItemStack it = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
            if (lore != null) {
                List<String> l = new ArrayList<>();
                l.add(ChatColor.translateAlternateColorCodes('&', lore));
                meta.setLore(l);
            }
            it.setItemMeta(meta);
        }
        return it;
    }

    private ItemStack paginatedButton(Material m, String name, String lore, boolean enabled) {
        ItemStack it = item(m, name, lore);
        if (!enabled) {
            ItemMeta meta = it.getItemMeta();
            if (meta != null) {
                List<String> loreList = meta.hasLore() ? meta.getLore() : new ArrayList<>();
                loreList.add(ChatColor.GRAY + "Unavailable");
                meta.setLore(loreList);
                it.setItemMeta(meta);
            }
        }
        return it;
    }

    // ------------------------------------------------------------------
    // Build all GUIs
    // ------------------------------------------------------------------

    private void build() {
        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, " ");
        ItemStack backBtn = item(Material.ARROW, "&7Back", "&7Return to previous menu");
        ItemStack closeBtn = item(Material.BARRIER, "&cClose", "&7Close menu");

        // ---- Main Menu ----
        mainGui = api.createGui("arlbank_main", 54, "Bank Menu");
        for (int i = 0; i < 54; i++) mainGui.setItem(i, filler);

        mainGui.setItem(4, item(Material.GOLD_INGOT, "&6Balance", "&7Click to view full account info"),
                (p, e) -> { for (com.arlcraft.bank.model.BankAccount a : service.getPlayerAccounts(p.getUniqueId())) p.sendMessage(a.accountName + " bal=" + a.balance + " " + a.status); });

        mainGui.setItem(10, item(Material.EMERALD, "&aDeposit", "&7Open deposit menu"),
                (p, e) -> api.open(p, depositGui));
        mainGui.setItem(12, item(Material.REDSTONE, "&cWithdraw", "&7Open withdraw menu"),
                (p, e) -> api.open(p, withdrawGui));
        mainGui.setItem(14, item(Material.PAPER, "&bTransfer", "&7Open transfer menu"),
                (p, e) -> api.open(p, transferGui));

        // Interest: open info panel first, then confirm to apply
        mainGui.setItem(16, item(Material.EXPERIENCE_BOTTLE, "&dInterest", "&7View interest info & apply"),
                (p, e) -> api.open(p, interestGui));

        // Quick actions on main
        mainGui.setItem(19, item(Material.EMERALD, "&aDeposit 100"),
                (p, e) -> performDeposit(p, 100, "arlbank_main"));
        mainGui.setItem(21, item(Material.REDSTONE, "&cWithdraw 100"),
                (p, e) -> performWithdraw(p, 100, "arlbank_main"));
        mainGui.setItem(23, item(Material.EMERALD_BLOCK, "&aDeposit All"),
                (p, e) -> confirm(p, "Deposit all wallet balance?", () -> performDepositAll(p), "arlbank_main"));
        mainGui.setItem(25, item(Material.REDSTONE_BLOCK, "&cWithdraw All"),
                (p, e) -> confirm(p, "Withdraw all bank balance?", () -> performWithdrawAll(p), "arlbank_main"));

        mainGui.setItem(29, item(Material.BOOK, "&eHistory", "&7View transaction history"),
                (p, e) -> openHistory(p));
        mainGui.setItem(31, item(Material.NETHER_STAR, "&6Rank & Rates", "&7View rank and interest rates"),
                (p, e) -> { for (com.arlcraft.bank.model.BankAccount a : service.getPlayerAccounts(p.getUniqueId())) p.sendMessage(a.accountName + " bal=" + a.balance); });
        mainGui.setItem(33, item(Material.CLOCK, "&eRefresh", "&7Refresh balance display"),
                (p, e) -> {
                    for (com.arlcraft.bank.model.BankAccount a : service.getPlayerAccounts(p.getUniqueId())) p.sendMessage(a.accountName + " bal=" + a.balance);
                    api.update(p);
                });
        mainGui.setItem(40, item(Material.ANVIL, "&6Interest Info", "&7Detailed interest information"),
                (p, e) -> api.open(p, interestGui));
        mainGui.setItem(49, closeBtn, (p, e) -> api.close(p));

        // ---- Deposit GUI ----
        depositGui = api.createGui("arlbank_deposit", 27, "Deposit");
        for (int i = 0; i < 27; i++) depositGui.setItem(i, filler);
        for (int i = 0; i < FIXED_AMOUNTS.length; i++) {
            final long a = FIXED_AMOUNTS[i];
            depositGui.setItem(FIXED_SLOTS[i],
                    item(Material.EMERALD, "&aDeposit " + a, "&7Click to deposit this amount"),
                    (p, e) -> performDeposit(p, a, "arlbank_deposit"));
        }
        depositGui.setItem(13, item(Material.EMERALD_BLOCK, "&aDeposit All", "&7Deposit entire wallet balance"),
                (p, e) -> confirm(p, "Deposit all wallet balance?", () -> performDepositAll(p), "arlbank_deposit"));
        depositGui.setItem(15, item(Material.NAME_TAG, "&eCustom Amount", "&7Type amount in chat"),
                (p, e) -> {
                    pendingInput.put(p.getUniqueId(), "deposit");
                    p.sendMessage(ChatColor.YELLOW + "Type deposit amount in chat. Type cancel to abort.");
                    api.close(p);
                });
        depositGui.setItem(22, backBtn, (p, e) -> api.open(p, mainGui));

        // ---- Withdraw GUI ----
        withdrawGui = api.createGui("arlbank_withdraw", 27, "Withdraw");
        for (int i = 0; i < 27; i++) withdrawGui.setItem(i, filler);
        for (int i = 0; i < FIXED_AMOUNTS.length; i++) {
            final long a = FIXED_AMOUNTS[i];
            withdrawGui.setItem(FIXED_SLOTS[i],
                    item(Material.REDSTONE, "&cWithdraw " + a, "&7Click to withdraw this amount"),
                    (p, e) -> performWithdraw(p, a, "arlbank_withdraw"));
        }
        withdrawGui.setItem(13, item(Material.REDSTONE_BLOCK, "&cWithdraw All", "&7Withdraw entire bank balance"),
                (p, e) -> confirm(p, "Withdraw all bank balance?", () -> performWithdrawAll(p), "arlbank_withdraw"));
        withdrawGui.setItem(15, item(Material.NAME_TAG, "&eCustom Amount", "&7Type amount in chat"),
                (p, e) -> {
                    pendingInput.put(p.getUniqueId(), "withdraw");
                    p.sendMessage(ChatColor.YELLOW + "Type withdraw amount in chat. Type cancel to abort.");
                    api.close(p);
                });
        withdrawGui.setItem(22, backBtn, (p, e) -> api.open(p, mainGui));

        // ---- Transfer GUI ----
        transferGui = api.createGui("arlbank_transfer", 27, "Transfer");
        for (int i = 0; i < 27; i++) transferGui.setItem(i, filler);

        transferGui.setItem(10, item(Material.PLAYER_HEAD, "&bSet Target", "&7Type target name in chat"),
                (p, e) -> {
                    pendingInput.put(p.getUniqueId(), "transfer_target");
                    p.sendMessage(ChatColor.YELLOW + "Type target player name in chat. Type cancel to abort.");
                    api.close(p);
                });

        transferGui.setItem(12, item(Material.GOLD_NUGGET, "&bSet Amount", "&7Type amount in chat"),
                (p, e) -> {
                    pendingInput.put(p.getUniqueId(), "transfer_amount");
                    p.sendMessage(ChatColor.YELLOW + "Type transfer amount in chat. Type cancel to abort.");
                    api.close(p);
                });

        transferGui.setItem(14, item(Material.PAPER, "&aConfirm Transfer", "&7Execute the transfer"),
                (p, e) -> handleTransferConfirm(p));

        transferGui.setItem(16, item(Material.BARRIER, "&7Clear", "&7Clear target and amount"),
                (p, e) -> {
                    transferTarget.remove(p.getUniqueId());
                    transferAmount.remove(p.getUniqueId());
                    p.sendMessage(ChatColor.YELLOW + "Cleared.");
                    api.update(p);
                });

        transferGui.setItem(22, backBtn, (p, e) -> api.open(p, mainGui));

        // ---- History GUI (paginated) ----
        historyGui = api.createGui("arlbank_history", 54, "History");
        for (int i = 0; i < 54; i++) historyGui.setItem(i, filler);

        // Content area: slots 11-44 (34 slots for items)
        // Navigation: previous(48), page info(49-50), next(51), close(53)
        historyGui.setItem(48, item(Material.ARROW, "&bPrevious Page", "&7Go to previous page"),
                (p, e) -> navigateHistoryPage(p, -1));
        historyGui.setItem(51, item(Material.ARROW, "&bNext Page", "&7Go to next page"),
                (p, e) -> navigateHistoryPage(p, 1));
        historyGui.setItem(49, item(Material.CLOCK, "", "&7Page placeholder"),
                (p, e) -> { /* updated dynamically */ });
        historyGui.setItem(50, item(Material.CLOCK, "", "&7of placeholder"),
                (p, e) -> { /* updated dynamically */ });
        historyGui.setItem(53, closeBtn, (p, e) -> api.close(p));

        // ---- Confirm GUI ----
        confirmGui = api.createGui("arlbank_confirm", 27, "Confirm Action");
        for (int i = 0; i < 27; i++) confirmGui.setItem(i, filler);
        confirmGui.setItem(11, item(Material.LIME_WOOL, "&aYes", "&7Confirm and execute"),
                (p, e) -> runConfirm(p, true));
        confirmGui.setItem(15, item(Material.RED_WOOL, "&cNo", "&7Cancel action"),
                (p, e) -> runConfirm(p, false));

        // ---- Interest Info GUI ----
        interestGui = api.createGui("arlbank_interest", 27, "Interest Info");
        for (int i = 0; i < 27; i++) interestGui.setItem(i, filler);

        interestGui.setItem(11, item(Material.WRITTEN_BOOK, "&dApply Interest", "&7Apply daily interest to your account"),
                (p, e) -> {
                    com.arlcraft.bank.model.BankAccount acc = defaultAccount(p);
                    String r = acc == null ? "No account" : service.applyInterest(acc.accountId, p.getUniqueId().toString()).name();
                    p.sendMessage(r.startsWith("OK") ? ChatColor.GREEN + r : ChatColor.RED + r);
                    api.open(p, interestGui);
                });

        interestGui.setItem(15, item(Material.WRITTEN_BOOK, "&6Your Interest Rates", "&7Detailed rate information"),
                (p, e) -> { for (com.arlcraft.bank.model.BankAccount a : service.getPlayerAccounts(p.getUniqueId())) p.sendMessage(a.accountName + " bal=" + a.balance); });

        interestGui.setItem(22, backBtn, (p, e) -> api.open(p, mainGui));
    }

    // ------------------------------------------------------------------
    // Confirmation flow
    // ------------------------------------------------------------------

    private void confirm(Player p, String msg, Runnable action, String previousGuiId) {
        pendingConfirm.put(p.getUniqueId(), action);
        confirmPrevious.put(p.getUniqueId(), previousGuiId);
        p.sendMessage(ChatColor.YELLOW + msg);
        api.open(p, confirmGui);
    }

    private void runConfirm(Player p, boolean approve) {
        Runnable action = pendingConfirm.remove(p.getUniqueId());
        String previous = confirmPrevious.remove(p.getUniqueId());
        if (approve && action != null) {
            action.run();
        } else {
            p.sendMessage(ChatColor.YELLOW + "Action cancelled.");
        }
        // Return to previous GUI or main
        if (previous != null) {
            GuiInstance g = api.get(previous);
            if (g != null) api.open(p, g);
        } else {
            api.open(p, mainGui);
        }
    }

    // ------------------------------------------------------------------
    // Deposit / Withdraw actions with validation
    // ------------------------------------------------------------------

    private void performDeposit(Player p, long amount, String backGuiId) {
        if (amount <= 0) {
            p.sendMessage(ChatColor.RED + "Amount must be positive.");
            return;
        }
        com.arlcraft.bank.model.BankAccount acc = defaultAccount(p);
        if (acc == null) { p.sendMessage(ChatColor.RED + "No account."); return; }
        com.arlcraft.bank.model.BankResult r = service.deposit(acc.accountId, amount, p.getUniqueId(), null);
        String result = r == com.arlcraft.bank.model.BankResult.SUCCESS ? "OK" : r.name();
        if (result.equals("OK")) {
            p.sendMessage(ChatColor.GREEN + "Deposited " + amount + " coins.");
        } else {
            p.sendMessage(ChatColor.RED + result);
        }
        navigateTo(p, backGuiId);
    }

    private void performDepositAll(Player p) {
        com.arlcraft.bank.model.BankResult r = service.depositAll(p.getUniqueId());
        String result = r == com.arlcraft.bank.model.BankResult.SUCCESS ? "OK" : r.name();
        if (result.equals("OK")) {
            p.sendMessage(ChatColor.GREEN + "Deposited all wallet balance.");
        } else {
            p.sendMessage(ChatColor.RED + result);
        }
        navigateTo(p, "arlbank_main");
    }

    private void performWithdraw(Player p, long amount, String backGuiId) {
        if (amount <= 0) {
            p.sendMessage(ChatColor.RED + "Amount must be positive.");
            return;
        }
        com.arlcraft.bank.model.BankAccount acc = defaultAccount(p);
        if (acc == null) { p.sendMessage(ChatColor.RED + "No account."); return; }
        com.arlcraft.bank.model.BankResult r = service.withdraw(acc.accountId, amount, p.getUniqueId(), null);
        String result = r == com.arlcraft.bank.model.BankResult.SUCCESS ? "OK" : r.name();
        if (result.equals("OK")) {
            p.sendMessage(ChatColor.GREEN + "Withdrew " + amount + " coins.");
        } else {
            p.sendMessage(ChatColor.RED + result);
        }
        navigateTo(p, backGuiId);
    }

    private void performWithdrawAll(Player p) {
        com.arlcraft.bank.model.BankResult r = service.withdrawAll(p.getUniqueId());
        String result = r == com.arlcraft.bank.model.BankResult.SUCCESS ? "OK" : r.name();
        if (result.equals("OK")) {
            p.sendMessage(ChatColor.GREEN + "Withdrew all bank balance.");
        } else {
            p.sendMessage(ChatColor.RED + result);
        }
        navigateTo(p, "arlbank_main");
    }

    // ------------------------------------------------------------------
    // Transfer flow with validation
    // ------------------------------------------------------------------

    private void handleTransferConfirm(Player p) {
        UUID targetUuid = transferTarget.get(p.getUniqueId());
        Long amount = transferAmount.get(p.getUniqueId());

        if (targetUuid == null) {
            p.sendMessage(ChatColor.RED + "No target set. Use 'Set Target' first.");
            return;
        }
        if (amount == null) {
            p.sendMessage(ChatColor.RED + "No amount set. Use 'Set Amount' first.");
            return;
        }
        if (amount <= 0) {
            p.sendMessage(ChatColor.RED + "Amount must be positive.");
            return;
        }

        // Check not self
        if (targetUuid.equals(p.getUniqueId())) {
            p.sendMessage(ChatColor.RED + "You cannot transfer to yourself.");
            return;
        }

        // Check target has account / exists
        java.util.List<com.arlcraft.bank.model.BankAccount> targetAccs = service.getPlayerAccounts(targetUuid);
        if (targetAccs.isEmpty()) {
            p.sendMessage(ChatColor.RED + "Target player has no bank account.");
            return;
        }
        com.arlcraft.bank.model.BankAccount targetAccount = targetAccs.get(0);

        com.arlcraft.bank.model.BankAccount senderAccount = defaultAccount(p);
        if (senderAccount == null) {
            p.sendMessage(ChatColor.RED + "Your bank account is missing.");
            return;
        }

        com.arlcraft.bank.model.BankResult r = service.transfer(senderAccount.accountId, targetAccount.accountId, amount, p.getUniqueId(), null);
        String result = r == com.arlcraft.bank.model.BankResult.SUCCESS ? "OK" : r.name();

        if (result.startsWith("OK")) {
            String targetName = Bukkit.getOfflinePlayer(targetUuid).getName();
            p.sendMessage(ChatColor.GREEN + "Transferred " + amount + " to " + targetName + ". " + result);
        } else {
            p.sendMessage(ChatColor.RED + result);
        }

        // Clear transfer state
        transferTarget.remove(p.getUniqueId());
        transferAmount.remove(p.getUniqueId());
        navigateTo(p, "arlbank_transfer");
    }

    // ------------------------------------------------------------------
    // History with pagination
    // ------------------------------------------------------------------

    private void openHistory(Player p) {
        com.arlcraft.bank.model.BankAccount acc = defaultAccount(p);
        List<BankTransaction> all = acc == null ? java.util.List.of() : service.history(acc.accountId, 100);
        Pagination pagination = new Pagination(historyGui,
                List.of(11, 12, 13, 14, 15, 16, 17, 18, 19, 20,
                        21, 22, 23, 24, 25, 26, 27, 28, 29, 30,
                        31, 32, 33, 34, 35, 36, 37, 38, 39, 40,
                        41, 42, 43, 44));

        List<ItemStack> items = new ArrayList<>();
        for (BankTransaction t : all) {
            String typeColor = switch (t.type) {
                case DEPOSIT -> ChatColor.GREEN.toString();
                case WITHDRAW -> ChatColor.RED.toString();
                case TRANSFER_IN, TRANSFER_OUT -> ChatColor.BLUE.toString();
                case INTEREST -> ChatColor.GOLD.toString();
                case ADMIN_SET, ADMIN_ADD, ADMIN_REMOVE, ADMIN_RESET, ADMIN_ADJUSTMENT -> ChatColor.DARK_PURPLE.toString();
                default -> ChatColor.WHITE.toString();
            };

            List<String> lore = new ArrayList<>();
            lore.add(typeColor + t.type);
            lore.add(ChatColor.GRAY + "Amount: " + ChatColor.WHITE + String.format("%,d", t.amount));
            if (t.fee > 0) {
                lore.add(ChatColor.GRAY + "Fee: " + ChatColor.WHITE + String.format("%,d", t.fee));
            }
            lore.add(ChatColor.GRAY + "Status: " + ChatColor.WHITE + t.status);
            lore.add(ChatColor.GRAY + "ID: " + ChatColor.DARK_GRAY + t.transactionId.substring(0, 8));


            items.add(item(Material.PAPER, typeColor + t.type, lore.toArray(new String[0])));
        }

        pagination.setItems(items);
        historyPagination.put(p.getUniqueId(), pagination);
        renderHistoryPage(p);
        api.open(p, historyGui);
    }

    private void renderHistoryPage(Player p) {
        Pagination pagination = historyPagination.get(p.getUniqueId());
        if (pagination == null) return;

        int currentPage = pagination.getPage();
        int maxPage = pagination.getMaxPage();

        // Update page info display
        GuiInstance gui = historyGui;
        gui.setItem(49, item(Material.CLOCK, "&ePage " + (currentPage + 1), "&7Current page"));
        gui.setItem(50, item(Material.CLOCK, "&7of " + (maxPage + 1), "&7Total pages"));

        // Disable nav buttons on boundaries
        gui.setItem(48, paginatedButton(
                Material.ARROW,
                "&bPrevious Page",
                "&7Go to previous page",
                currentPage > 0));
        gui.setItem(51, paginatedButton(
                Material.ARROW,
                "&bNext Page",
                "&7Go to next page",
                currentPage < maxPage));

        gui.update();
    }

    private void navigateHistoryPage(Player p, int direction) {
        Pagination pagination = historyPagination.get(p.getUniqueId());
        if (pagination == null) return;

        if (direction < 0) {
            pagination.prevPage();
        } else {
            pagination.nextPage();
        }
        renderHistoryPage(p);
    }

    // ------------------------------------------------------------------
    // Navigation helper
    // ------------------------------------------------------------------

    private void navigateTo(Player p, String guiId) {
        if (guiId == null) return;
        GuiInstance g = api.get(guiId);
        if (g != null) {
            api.open(p, g);
        } else {
            p.sendMessage(ChatColor.RED + "Menu error: gui not found.");
            api.open(p, mainGui);
        }
    }

    // ------------------------------------------------------------------
    // Chat input handling
    // ------------------------------------------------------------------

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        String mode = pendingInput.get(p.getUniqueId());
        if (mode == null) return;
        e.setCancelled(true);
        String msg = e.getMessage().trim();
        pendingInput.remove(p.getUniqueId());

        if (msg.equalsIgnoreCase("cancel")) {
            p.sendMessage(ChatColor.YELLOW + "Cancelled.");
            return;
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            switch (mode) {
                case "deposit" -> handleNumericInput(p, msg, "deposit");
                case "withdraw" -> handleNumericInput(p, msg, "withdraw");
                case "transfer_target" -> handleTransferTarget(p, msg);
                case "transfer_amount" -> handleTransferAmount(p, msg);
            }
        });
    }

    private void handleNumericInput(Player p, String msg, String mode) {
        try {
            long amt = Long.parseLong(msg);
            if (amt <= 0) {
                p.sendMessage(ChatColor.RED + "Amount must be positive.");
                reopenGui(p, mode);
                return;
            }
            if (mode.equals("deposit")) {
                performDeposit(p, amt, "arlbank_deposit");
            } else {
                performWithdraw(p, amt, "arlbank_withdraw");
            }
        } catch (NumberFormatException ex) {
            p.sendMessage(ChatColor.RED + "Invalid number. Use digits only.");
            reopenGui(p, mode);
        }
    }

    private void reopenGui(Player p, String mode) {
        String guiId = mode.equals("deposit") ? "arlbank_deposit" :
                       mode.equals("withdraw") ? "arlbank_withdraw" : null;
        if (guiId != null) {
            GuiInstance g = api.get(guiId);
            if (g != null) api.open(p, g);
        }
    }

    private void handleTransferTarget(Player p, String msg) {
        Player online = Bukkit.getPlayerExact(msg);
        UUID targetUuid;
        if (online != null) {
            targetUuid = online.getUniqueId();
            p.sendMessage(ChatColor.GREEN + "Target set: " + msg + " (online)");
        } else {
            OfflinePlayer off = Bukkit.getOfflinePlayer(msg);
            if (off == null || off.getUniqueId() == null) {
                p.sendMessage(ChatColor.RED + "Player not found: " + msg);
                api.open(p, transferGui);
                return;
            }
            targetUuid = off.getUniqueId();
            p.sendMessage(ChatColor.GREEN + "Target set: " + msg + " (offline)");
        }
        transferTarget.put(p.getUniqueId(), targetUuid);
        api.open(p, transferGui);
    }

    private void handleTransferAmount(Player p, String msg) {
        try {
            long amt = Long.parseLong(msg);
            if (amt <= 0) {
                p.sendMessage(ChatColor.RED + "Amount must be positive.");
                api.open(p, transferGui);
                return;
            }
            transferAmount.put(p.getUniqueId(), amt);
            p.sendMessage(ChatColor.GREEN + "Amount set: " + amt);
            api.open(p, transferGui);
        } catch (NumberFormatException ex) {
            p.sendMessage(ChatColor.RED + "Invalid number. Use digits only.");
            api.open(p, transferGui);
        }
    }

    // ------------------------------------------------------------------
    // Public entry point
    // ------------------------------------------------------------------

    public void openMain(Player p) {
        if (api != null && mainGui != null) {
            api.open(p, mainGui);
        } else {
            p.sendMessage(ChatColor.RED + "Bank GUI is not available.");
            for (com.arlcraft.bank.model.BankAccount a : service.getPlayerAccounts(p.getUniqueId())) p.sendMessage(a.accountName + " bal=" + a.balance);
        }
    }

    // ------------------------------------------------------------------
    // Cleanup on disable
    // ------------------------------------------------------------------

    public void cleanup() {
        pendingInput.clear();
        transferTarget.clear();
        transferAmount.clear();
        pendingConfirm.clear();
        confirmPrevious.clear();
        historyPagination.clear();
    }
}

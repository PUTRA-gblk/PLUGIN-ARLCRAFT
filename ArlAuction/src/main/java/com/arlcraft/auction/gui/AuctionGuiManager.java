package com.arlcraft.auction.gui;

import com.arlcraft.auction.ArlAuction;
import com.arlcraft.auction.config.ConfigManager;
import com.arlcraft.auction.model.Listing;
import com.arlcraft.auction.model.MailboxItem;
import com.arlcraft.auction.model.TransactionRecord;
import com.arlcraft.auction.service.AuctionService;
import com.arlcraft.gui.api.ArlGUIAPI;
import com.arlcraft.gui.core.GuiInstance;
import com.arlcraft.gui.core.GuiSession;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class AuctionGuiManager {
    private final ArlAuction plugin;
    private final ConfigManager config;
    private final AuctionService service;
    private final ArlGUIAPI gui;
    private GuiInstance mainGui;
    private GuiInstance detailsGui;
    private GuiInstance sellGui;
    private GuiInstance myListingsGui;
    private GuiInstance mailboxGui;
    private GuiInstance historyGui;
    private GuiInstance adminGui;
    private GuiInstance confirmGui;

    private final Map<UUID, String> selectedListing = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> mainPage = new ConcurrentHashMap<>();
    private final Map<UUID, String> mainCategory = new ConcurrentHashMap<>();
    private final Map<UUID, String> mainSort = new ConcurrentHashMap<>();
    private final Map<UUID, String> mainKeyword = new ConcurrentHashMap<>();
    private final Map<UUID, Long> pendingSellPrice = new ConcurrentHashMap<>();
    private com.arlcraft.auction.gui.BidInputListener bidInputListener;

    public void setPendingSellPrice(UUID u, long price) { pendingSellPrice.put(u, price); }
    public void setBidInputListener(com.arlcraft.auction.gui.BidInputListener l) { this.bidInputListener = l; }
    public void requestBidInput(Player p, String listingId) {
        if (bidInputListener != null) bidInputListener.request(p, listingId);
        else p.sendMessage(color("&7Use /ah bid " + listingId + " <amount>"));
    }

    public AuctionGuiManager(ArlAuction plugin, ConfigManager config, AuctionService service) {
        this.plugin = plugin;
        this.config = config;
        this.service = service;
        this.gui = ArlGUIAPI.get();
    }

    public void init() {
        if (gui == null) return;
        mainGui = gui.createGui("auction_main", 54, color(config.title("main-title")));
        detailsGui = gui.createGui("auction_details", 54, color(config.title("details-title")));
        sellGui = gui.createGui("auction_sell", 54, color(config.title("sell-title")));
        myListingsGui = gui.createGui("auction_my", 54, color(config.title("my-listings-title")));
        mailboxGui = gui.createGui("auction_mailbox", 54, color(config.title("mailbox-title")));
        historyGui = gui.createGui("auction_history", 54, color(config.title("history-title")));
        adminGui = gui.createGui("auction_admin", 54, color(config.title("admin-title")));
        confirmGui = gui.createGui("auction_confirm", 27, color(config.title("confirm-title")));
    }

    public void shutdown() {
        if (gui != null) {
            for (String id : List.of("auction_main","auction_details","auction_sell","auction_my","auction_mailbox","auction_history","auction_admin","auction_confirm")) {
                gui.unregister(id);
            }
        }
    }

    private String color(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    private List<String> categoryKeys() {
        List<String> out = new ArrayList<>();
        try {
            var sec = config.getCategories().getConfigurationSection("categories");
            if (sec != null) for (String k : sec.getKeys(false)) if (sec.getBoolean(k + ".enabled", true)) out.add(k);
        } catch (Throwable ignored) {}
        if (out.isEmpty()) out.add("all");
        return out;
    }

    private String nextCategory(String current) {
        List<String> keys = categoryKeys();
        List<String> all = new ArrayList<>();
        all.add("all");
        all.addAll(keys);
        int idx = all.indexOf(current == null ? "all" : current);
        if (idx < 0) idx = 0;
        return all.get((idx + 1) % all.size());
    }

    private String nextSort(String current) {
        List<String> sorts = List.of("newest", "cheapest", "expensive", "oldest", "expiry", "amount");
        int idx = sorts.indexOf(current == null ? "newest" : current);
        if (idx < 0) idx = 0;
        return sorts.get((idx + 1) % sorts.size());
    }

    private ItemStack item(Material m, String name, List<String> lore) {
        ItemStack it = new ItemStack(m == null ? Material.STONE : m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(name));
            if (lore != null) meta.setLore(lore.stream().map(this::color).toList());
            it.setItemMeta(meta);
        }
        return it;
    }

    private ItemStack listingItem(Listing l) {
        ItemStack base = service.decodeItem(l.itemData);
        if (base == null) base = new ItemStack(Material.STONE);
        base = base.clone();
        base.setAmount(l.quantity);
        ItemMeta meta = base.getItemMeta();
        if (meta != null) {
            List<String> lore = new ArrayList<>();
            lore.add("&7Listing ID: &f" + l.listingId);
            lore.add("&7Seller: &f" + (l.sellerName == null ? l.sellerUuid : l.sellerName));
            lore.add("&7Rank: &f" + rankOf(l.sellerUuid));
            lore.add("&7Price: &a" + l.price);
            if (l.buyoutPrice > 0) lore.add("&7Buyout: &a" + l.buyoutPrice);
            if (l.highestBidder != null && !l.highestBidder.isBlank()) lore.add("&7Highest Bid: &a" + l.price + " by " + l.highestBidder);
            lore.add("&7Per unit: &a" + (l.quantity > 0 ? (l.price / l.quantity) : l.price));
            lore.add("&7Expires: &f" + (l.expiresAt - System.currentTimeMillis()) / 1000 + "s");
            meta.setLore(lore.stream().map(this::color).toList());
            base.setItemMeta(meta);
        }
        return base;
    }

    private String rankOf(UUID u) {
        try { return com.arlcraft.ranks.api.ArlRanksAPI.get().getRank(u); } catch (Throwable t) { return "ARLNEW"; }
    }

    // ---------- Main ----------
    public void openMain(Player p) {
        openMain(p, mainPage.getOrDefault(p.getUniqueId(), 1));
    }

    public void setMainKeyword(Player p, String kw) { mainKeyword.put(p.getUniqueId(), kw == null ? "" : kw); }

    public void openMain(Player p, int page) {
        if (gui == null) { p.sendMessage("GUI unavailable."); return; }
        mainPage.put(p.getUniqueId(), page);
        String cat = mainCategory.getOrDefault(p.getUniqueId(), "all");
        String sort = mainSort.getOrDefault(p.getUniqueId(), "newest");
        String kw = mainKeyword.getOrDefault(p.getUniqueId(), "");
        gui.open(p, mainGui, session -> renderMain(session, p, page, cat, sort, kw));
    }

    private void renderMain(GuiSession session, Player p, int page, String category, String sort, String keyword) {
        for (int i = 0; i < 54; i++) session.setItem(i, null);
        // listings
        List<Listing> listings = service.listActive(page, 45, category, sort, (keyword == null || keyword.isBlank()) ? null : keyword, null, null);
        int slot = 0;
        for (Listing l : listings) {
            if (slot >= 45) break;
            ItemStack it = listingItem(l);
            final String lid = l.listingId;
            session.setItem(slot, it);
            session.setClickHandler(slot, (player, e) -> {
                e.setCancelled(true);
                selectedListing.put(player.getUniqueId(), lid);
                openDetails(player, lid);
            });
            slot++;
        }
        // nav
        session.setItem(45, item(Material.ARROW, "&7Previous Page", List.of("&7Page " + (page-1))));
        session.setClickHandler(45, (player, e) -> { e.setCancelled(true); if (page > 1) openMain(player, page-1); });
        session.setItem(46, item(Material.CHEST, "&7Categories", List.of("&7Current: " + category)));
        session.setClickHandler(46, (player, e) -> {
            e.setCancelled(true);
            String next = nextCategory(category);
            mainCategory.put(player.getUniqueId(), next);
            openMain(player, page);
        });
        session.setItem(47, item(Material.COMPASS, "&7Search", List.of("&7Use /ah search <keyword>")));
        session.setClickHandler(47, (player, e) -> { e.setCancelled(true); player.sendMessage(color("&7Use /ah search <keyword>")); });
        session.setItem(48, item(Material.BOOK, "&7My Listings", List.of("&7Your listings")));
        session.setClickHandler(48, (player, e) -> { e.setCancelled(true); openMyListings(player); });
        session.setItem(49, item(Material.EMERALD, "&7Sell Item", List.of("&7Use /ah sell <price>")));
        session.setClickHandler(49, (player, e) -> { e.setCancelled(true); openSell(player); });
        session.setItem(50, item(Material.HOPPER, "&7Sort", List.of("&7Current: " + sort)));
        session.setClickHandler(50, (player, e) -> {
            e.setCancelled(true);
            String next = nextSort(sort);
            mainSort.put(player.getUniqueId(), next);
            openMain(player, page);
        });
        session.setItem(51, item(Material.HOPPER, "&7Filter", List.of("&7Keyword: " + (keyword == null || keyword.isBlank() ? "none" : keyword))));
        session.setItem(52, item(Material.CLOCK, "&7Refresh", List.of("&7Refresh")));
        session.setClickHandler(52, (player, e) -> { e.setCancelled(true); openMain(player, page); });
        session.setItem(53, item(Material.ARROW, "&7Next Page", List.of("&7Page " + (page+1))));
        session.setClickHandler(53, (player, e) -> { e.setCancelled(true); openMain(player, page+1); });
        // cancel all clicks on empty
        for (int i = 0; i < 54; i++) {
            if (session.getHandler(i) == null) {
                session.setClickHandler(i, (player, e) -> e.setCancelled(true));
            }
        }
    }

    // ---------- Details ----------
    public void openDetails(Player p, String listingId) {
        selectedListing.put(p.getUniqueId(), listingId);
        if (gui == null) return;
        gui.open(p, detailsGui, session -> renderDetails(session, p, listingId));
    }

    private void renderDetails(GuiSession session, Player p, String listingId) {
        for (int i = 0; i < 54; i++) session.setItem(i, null);
        Listing l = service.getListing(listingId);
        if (l == null) {
            session.setItem(22, item(Material.BARRIER, "&cListing not found", null));
            return;
        }
        ItemStack base = service.decodeItem(l.itemData);
        if (base != null) {
            base = base.clone(); base.setAmount(l.quantity);
            session.setItem(22, base);
        }
        session.setItem(11, item(Material.PAPER, "&7Name", List.of("&f" + (base==null?"Unknown":base.getType().name()))));
        session.setItem(12, item(Material.PAPER, "&7Amount", List.of("&f" + l.quantity)));
        session.setItem(13, item(Material.GOLD_INGOT, "&7Total Price", List.of("&a" + l.price)));
        if (l.buyoutPrice > 0) session.setItem(17, item(Material.DIAMOND, "&7Buyout Price", List.of("&a" + l.buyoutPrice)));
        if (l.highestBidder != null && !l.highestBidder.isBlank()) session.setItem(18, item(Material.GOLD_INGOT, "&7Highest Bid", List.of("&a" + l.price)));
        session.setItem(14, item(Material.GOLD_NUGGET, "&7Per Unit", List.of("&a" + (l.quantity>0?l.price/l.quantity:l.price))));
        session.setItem(15, item(Material.PLAYER_HEAD, "&7Seller", List.of("&f" + (l.sellerName==null?l.sellerUuid:l.sellerName))));
        session.setItem(16, item(Material.SHIELD, "&7Rank", List.of("&f" + rankOf(l.sellerUuid))));
        session.setItem(19, item(Material.CLOCK, "&7Created", List.of("&f" + l.createdAt)));
        session.setItem(20, item(Material.CLOCK, "&7Expires", List.of("&f" + l.expiresAt)));
        session.setItem(21, item(Material.BOOK, "&7Status", List.of("&f" + l.status)));
        // buttons
        session.setItem(38, item(Material.LIME_WOOL, "&aBuy", List.of("&7Click to buy")));
        session.setClickHandler(38, (player, e) -> { e.setCancelled(true); openConfirm(player, listingId); });
        session.setItem(39, item(Material.GOLD_INGOT, "&6Bid", List.of("&7Click to bid", "&7Then type amount in chat")));
        session.setClickHandler(39, (player, e) -> { e.setCancelled(true); requestBidInput(player, listingId); });
        if (l.buyoutPrice > 0) {
            session.setItem(41, item(Material.DIAMOND, "&bBuyout", List.of("&7Price: " + l.buyoutPrice)));
            session.setClickHandler(41, (player, e) -> {
                e.setCancelled(true);
                String res = service.buyout(player, listingId, player.getUniqueId() + ":" + listingId + ":buyout");
                player.sendMessage(color("&6[Auction] &r" + res));
                player.closeInventory();
                openMain(player);
            });
        }
        session.setItem(40, item(Material.ARROW, "&7Back", List.of()));
        session.setClickHandler(40, (player, e) -> { e.setCancelled(true); openMain(player); });
        session.setItem(42, item(Material.BARRIER, "&cClose", List.of()));
        session.setClickHandler(42, (player, e) -> { e.setCancelled(true); player.closeInventory(); });
        for (int i = 0; i < 54; i++) if (session.getHandler(i) == null) session.setClickHandler(i, (player, e) -> e.setCancelled(true));
    }

    // ---------- Confirm ----------
    public void openConfirm(Player p, String listingId) {
        selectedListing.put(p.getUniqueId(), listingId);
        if (gui == null) return;
        gui.open(p, confirmGui, session -> renderConfirm(session, p, listingId));
    }

    private void renderConfirm(GuiSession session, Player p, String listingId) {
        for (int i = 0; i < 27; i++) session.setItem(i, null);
        Listing l = service.getListing(listingId);
        if (l == null) { session.setItem(13, item(Material.BARRIER, "&cNot found", null)); return; }
        ItemStack base = service.decodeItem(l.itemData);
        if (base != null) { base = base.clone(); base.setAmount(l.quantity); session.setItem(13, base); }
        session.setItem(10, item(Material.GOLD_INGOT, "&7Price", List.of("&a" + l.price)));
        long tax = serviceComputeTax(l.price);
        session.setItem(11, item(Material.PAPER, "&7Tax", List.of("&a" + tax)));
        session.setItem(12, item(Material.GOLD_BLOCK, "&7Total", List.of("&a" + (l.price + (config.taxSellerPays()?0:tax)))));
        org.bukkit.entity.Player pl = p;
        long[] bal = economyBalance(pl.getUniqueId());
        session.setItem(14, item(Material.EMERALD, "&7Your Balance", List.of("&a" + bal[0])));
        session.setItem(15, item(Material.EMERALD_BLOCK, "&7After", List.of("&a" + (bal[0] - (l.price + (config.taxSellerPays()?0:tax))))));
        session.setItem(16, item(Material.PLAYER_HEAD, "&7Seller", List.of("&f" + (l.sellerName==null?l.sellerUuid:l.sellerName))));
        // confirm
        session.setItem(20, item(Material.LIME_WOOL, "&aConfirm", List.of("&7Click to confirm")));
        session.setClickHandler(20, (player, e) -> {
            e.setCancelled(true);
            String res = service.buy(player, listingId, player.getUniqueId() + ":" + listingId);
            player.sendMessage(color("&6[Auction] &r" + res));
            player.closeInventory();
            openMain(player);
        });
        session.setItem(22, item(Material.RED_WOOL, "&cCancel", List.of()));
        session.setClickHandler(22, (player, e) -> { e.setCancelled(true); openDetails(player, listingId); });
        for (int i = 0; i < 27; i++) if (session.getHandler(i) == null) session.setClickHandler(i, (player, e) -> e.setCancelled(true));
    }

    private long serviceComputeTax(long price) {
        if (!config.taxEnabled()) return 0;
        java.math.BigDecimal t = java.math.BigDecimal.valueOf(price)
                .multiply(java.math.BigDecimal.valueOf(config.taxRate()))
                .divide(java.math.BigDecimal.valueOf(100), java.math.RoundingMode.HALF_UP);
        long tax = t.longValue();
        if (tax < config.taxMin()) tax = config.taxMin();
        if (tax > config.taxMax()) tax = config.taxMax();
        return tax;
    }

    private long[] economyBalance(UUID u) {
        try {
            com.arlcraft.economy.service.EconomyService eco = com.arlcraft.economy.api.ArlEconomyAPI.get().getService();
            if (eco != null) return eco.getBalance(u);
        } catch (Throwable ignored) {}
        return new long[]{0,0,0};
    }

    // ---------- Sell ----------
    public void openSell(Player p) {
        if (gui == null) return;
        gui.open(p, sellGui, session -> renderSell(session, p));
    }

    private void renderSell(GuiSession session, Player p) {
        for (int i = 0; i < 54; i++) session.setItem(i, null);
        session.setItem(22, null);
        session.setItem(20, item(Material.PAPER, "&7Price", List.of("&f" + pendingSellPrice.getOrDefault(p.getUniqueId(), 0L))));
        session.setItem(24, item(Material.LIME_WOOL, "&aConfirm", List.of("&7Place item in slot 22 and click")));
        session.setClickHandler(24, (player, e) -> {
            e.setCancelled(true);
            ItemStack it = session.getInventory().getItem(22);
            if (it == null || it.getType() == Material.AIR) { player.sendMessage(color("&cPlace an item first.")); return; }
            long price = pendingSellPrice.getOrDefault(player.getUniqueId(), 0L);
            if (price <= 0) { player.sendMessage(color("&cSet price with /ah sell <price> first.")); return; }
            int amount = it.getAmount();
            // remove from session inventory (escrow)
            session.setItem(22, null);
            String res = service.createListing(player, it.clone(), price, config.defaultDurationHours(), "misc");
            player.sendMessage(color("&6[Auction] &r" + res));
            player.closeInventory();
            openMain(player);
        });
        session.setItem(49, item(Material.ARROW, "&7Back", List.of()));
        session.setClickHandler(49, (player, e) -> { e.setCancelled(true); openMain(player); });
        for (int i = 0; i < 54; i++) if (session.getHandler(i) == null) session.setClickHandler(i, (player, e) -> e.setCancelled(true));
    }

    // ---------- My Listings ----------
    public void openMyListings(Player p) {
        if (gui == null) return;
        gui.open(p, myListingsGui, session -> renderMyListings(session, p));
    }

    private void renderMyListings(GuiSession session, Player p) {
        for (int i = 0; i < 54; i++) session.setItem(i, null);
        List<Listing> list = service.myListings(p.getUniqueId());
        int slot = 0;
        for (Listing l : list) {
            if (slot >= 45) break;
            ItemStack it = service.decodeItem(l.itemData);
            if (it != null) { it = it.clone(); it.setAmount(l.quantity); }
            else it = new ItemStack(Material.STONE);
            ItemMeta m = it.getItemMeta();
            if (m != null) {
                m.setLore(List.of(color("&7" + l.listingId), color("&7Status: " + l.status), color("&7Price: " + l.price)).stream().toList());
                it.setItemMeta(m);
            }
            final String lid = l.listingId;
            session.setItem(slot, it);
            session.setClickHandler(slot, (player, e) -> {
                e.setCancelled(true);
                // cancel
                String res = service.cancel(player, lid, "player", false);
                player.sendMessage(color("&6[Auction] &r" + res));
                openMyListings(player);
            });
            slot++;
        }
        session.setItem(49, item(Material.ARROW, "&7Back", List.of()));
        session.setClickHandler(49, (player, e) -> { e.setCancelled(true); openMain(player); });
        for (int i = 0; i < 54; i++) if (session.getHandler(i) == null) session.setClickHandler(i, (player, e) -> e.setCancelled(true));
    }

    // ---------- Mailbox ----------
    public void openMailbox(Player p) {
        if (gui == null) return;
        gui.open(p, mailboxGui, session -> renderMailbox(session, p));
    }

    private void renderMailbox(GuiSession session, Player p) {
        for (int i = 0; i < 54; i++) session.setItem(i, null);
        List<MailboxItem> items = service.getMailbox(p.getUniqueId());
        int slot = 0;
        for (MailboxItem mb : items) {
            if (slot >= 45) break;
            ItemStack it = service.decodeItem(mb.itemData);
            if (it == null) it = new ItemStack(Material.CHEST);
            it = it.clone(); it.setAmount(mb.quantity);
            final String mid = mb.mailboxId;
            session.setItem(slot, it);
            session.setClickHandler(slot, (player, e) -> {
                e.setCancelled(true);
                boolean ok = service.takeMailbox(player, mid);
                player.sendMessage(color(ok ? "&aTaken." : "&cFailed."));
                openMailbox(player);
            });
            slot++;
        }
        session.setItem(45, item(Material.CHEST, "&7Take All", List.of()));
        session.setClickHandler(45, (player, e) -> { e.setCancelled(true); service.takeAllMailbox(player); openMailbox(player); });
        session.setItem(49, item(Material.ARROW, "&7Back", List.of()));
        session.setClickHandler(49, (player, e) -> { e.setCancelled(true); openMain(player); });
        for (int i = 0; i < 54; i++) if (session.getHandler(i) == null) session.setClickHandler(i, (player, e) -> e.setCancelled(true));
    }

    // ---------- History ----------
    public void openHistory(Player p) {
        if (gui == null) return;
        gui.open(p, historyGui, session -> renderHistory(session, p));
    }

    private void renderHistory(GuiSession session, Player p) {
        for (int i = 0; i < 54; i++) session.setItem(i, null);
        List<TransactionRecord> txs = service.history(p.getUniqueId(), "all");
        int slot = 0;
        for (TransactionRecord t : txs) {
            if (slot >= 45) break;
            session.setItem(slot, item(Material.PAPER, "&7Tx " + t.transactionId, List.of(
                    "&7Listing: " + t.listingId,
                    "&7Price: " + t.price,
                    "&7Tax: " + t.tax,
                    "&7Status: " + t.status)));
            slot++;
        }
        session.setItem(49, item(Material.ARROW, "&7Back", List.of()));
        session.setClickHandler(49, (player, e) -> { e.setCancelled(true); openMain(player); });
        for (int i = 0; i < 54; i++) if (session.getHandler(i) == null) session.setClickHandler(i, (player, e) -> e.setCancelled(true));
    }

    // ---------- Admin ----------
    public void openAdmin(Player p) {
        if (gui == null) return;
        gui.open(p, adminGui, session -> renderAdmin(session, p));
    }

    private void renderAdmin(GuiSession session, Player p) {
        for (int i = 0; i < 54; i++) session.setItem(i, null);
        session.setItem(10, item(Material.BOOK, "&7View Listings", List.of()));
        session.setItem(11, item(Material.BARRIER, "&7Remove Listing", List.of("&7Use /ah admin")));
        session.setItem(12, item(Material.CLOCK, "&7Force Expire", List.of("&7Use /ah admin")));
        session.setItem(13, item(Material.EMERALD, "&7Refund Tx", List.of("&7Use /ah admin")));
        session.setItem(14, item(Material.CHEST, "&7Mailbox", List.of("&7Use /ah admin")));
        session.setItem(15, item(Material.PAPER, "&7Reload", List.of()));
        session.setClickHandler(15, (player, e) -> { e.setCancelled(true); plugin.getConfigManager().reload(); player.sendMessage(color("&aReloaded.")); });
        session.setItem(49, item(Material.ARROW, "&7Back", List.of()));
        session.setClickHandler(49, (player, e) -> { e.setCancelled(true); openMain(player); });
        for (int i = 0; i < 54; i++) if (session.getHandler(i) == null) session.setClickHandler(i, (player, e) -> e.setCancelled(true));
    }
}

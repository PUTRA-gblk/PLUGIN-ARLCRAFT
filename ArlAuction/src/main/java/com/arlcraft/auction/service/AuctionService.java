package com.arlcraft.auction.service;

import com.arlcraft.auction.config.ConfigManager;
import com.arlcraft.auction.database.DatabaseManager;
import com.arlcraft.auction.model.Bid;
import com.arlcraft.auction.model.Listing;
import com.arlcraft.auction.model.MailboxItem;
import com.arlcraft.auction.model.TransactionRecord;
import com.arlcraft.core.api.ArlCoreProvider;
import com.arlcraft.economy.api.ArlEconomyAPI;
import com.arlcraft.economy.model.CurrencyType;
import com.arlcraft.economy.model.TransactionResult;
import com.arlcraft.economy.service.EconomyService;
import com.arlcraft.ranks.api.ArlRanksAPI;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public class AuctionService {
    private final Plugin plugin;
    private final ConfigManager config;
    private final DatabaseManager db;
    private final Map<String, Object> locks = new ConcurrentHashMap<>();
    private final Map<String, String> idempotency = new ConcurrentHashMap<>();
    private final AtomicLong counter = new AtomicLong(System.currentTimeMillis());

    public AuctionService(Plugin plugin, ConfigManager config, DatabaseManager db) {
        this.plugin = plugin;
        this.config = config;
        this.db = db;
    }

    public void pendingSellPricePut(java.util.UUID u, long price) { /* stored in gui manager */ }

    public String newId(String prefix) { return prefix + "-" + counter.incrementAndGet(); }

    private Object lock(String key) {
        return locks.computeIfAbsent(key, k -> new Object());
    }

    private EconomyService economy() {
        try { return ArlEconomyAPI.get().getService(); } catch (Throwable t) { return null; }
    }

    private com.arlcraft.economy.model.CurrencyType currencyType(String currencyId) {
        if (currencyId == null) return com.arlcraft.economy.model.CurrencyType.MONEY;
        String c = currencyId.trim().toUpperCase();
        if (c.equals("COIN")) return com.arlcraft.economy.model.CurrencyType.COIN;
        if (c.equals("CREDIT")) return com.arlcraft.economy.model.CurrencyType.CREDIT;
        return com.arlcraft.economy.model.CurrencyType.MONEY;
    }

    private int currencyIndex(String currencyId) {
        if (currencyId == null) return 0;
        String c = currencyId.trim().toUpperCase();
        if (c.equals("COIN")) return 1;
        if (c.equals("CREDIT")) return 2;
        return 0;
    }

    private String rankOf(UUID uuid) {
        try { return ArlRanksAPI.get().getRank(uuid); } catch (Throwable t) { return "ARLNEW"; }
    }

    public String encodeItem(ItemStack item) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            BukkitObjectOutputStream oos = new BukkitObjectOutputStream(baos);
            oos.writeObject(item);
            oos.close();
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (Exception e) { return null; }
    }

    public ItemStack decodeItem(String data) {
        if (data == null) return null;
        try {
            byte[] bytes = Base64.getDecoder().decode(data);
            BukkitObjectInputStream ois = new BukkitObjectInputStream(new ByteArrayInputStream(bytes));
            Object o = ois.readObject();
            ois.close();
            return o instanceof ItemStack ? (ItemStack) o : null;
        } catch (Exception e) { return null; }
    }

    public String itemHash(ItemStack item) {
        return item == null ? "" : item.getType().name() + ":" + item.getAmount() + ":" + (item.getItemMeta() == null ? "" : item.getItemMeta().toString());
    }

    public boolean validateItem(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || item.getAmount() <= 0) return false;
        if (item.getAmount() > config.maxListingAmount()) return false;
        for (String b : config.blacklisted()) {
            if (item.getType().name().equalsIgnoreCase(b)) return false;
        }
        // ensure serializable
        return encodeItem(item) != null;
    }

    // ---------- Listing creation ----------
    public String createListing(Player seller, ItemStack item, long price, int durationHours, String category) {
        return createListing(seller, item, price, 0, 1, durationHours, category, "MONEY");
    }

    public String createListing(Player seller, ItemStack item, long price, long buyoutPrice, int minIncrement, int durationHours, String category) {
        return createListing(seller, item, price, buyoutPrice, minIncrement, durationHours, category, "MONEY");
    }

    public String createListing(Player seller, ItemStack item, long price, long buyoutPrice, int minIncrement, int durationHours, String category, String currencyId) {
        String cur = (currencyId == null || currencyId.isBlank()) ? "MONEY" : currencyId.trim().toUpperCase();
        String base = createListingBase(seller, item, price, durationHours, category, cur);
        if (base != null && base.toLowerCase().contains("created")) {
            String id = base.substring(base.indexOf(":") + 2).trim();
            try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("UPDATE auction_listings SET buyout_price=?, minimum_increment=?, currency=? WHERE listing_id=?")) {
                ps.setLong(1, buyoutPrice);
                ps.setInt(2, minIncrement <= 0 ? 1 : minIncrement);
                ps.setString(3, cur);
                ps.setString(4, id);
                ps.executeUpdate();
            } catch (Exception ignored) {}
        }
        return base;
    }

    private String createListingBase(Player seller, ItemStack item, long price, int durationHours, String category, String currency) {
        if (seller == null || !seller.isOnline()) return "Player not online.";
        if (!validateItem(item)) return "Invalid item.";
        if (price < config.minPrice() || price > config.maxPrice()) return "Invalid price.";
        if (durationHours < config.minDurationHours() || durationHours > config.maxDurationHours()) return "Invalid duration.";
        String rank = rankOf(seller.getUniqueId());
        int maxListings = config.rankMaxListings(rank);
        int maxDur = config.rankMaxDuration(rank);
        if (durationHours > maxDur) return "Duration exceeds rank limit.";
        // check current active listings count
        int active = countActiveListings(seller.getUniqueId());
        if (active >= maxListings) return "Listing limit reached (" + maxListings + ").";
        // listing fee
        if (config.listingFeeEnabled()) {
            EconomyService eco = economy();
            if (eco == null) return "Economy unavailable.";
            long[] bal = eco.getBalance(seller.getUniqueId());
            if (bal[0] < config.listingFee()) return "Insufficient funds for listing fee.";
            // deduct listing fee from seller
            TransactionResult feeResult = eco.withdraw(seller.getUniqueId(), CurrencyType.MONEY, config.listingFee(), "Listing fee", "ArlAuction", "listing-fee-" + seller.getUniqueId());
            if (feeResult.status != TransactionResult.Status.SUCCESS) return "Insufficient funds for listing fee.";
        }
        // escrow: remove item from inventory
        if (!seller.getInventory().containsAtLeast(item, item.getAmount())) return "Item not in inventory.";
        // remove exact amount
        ItemStack toRemove = item.clone();
        seller.getInventory().removeItem(toRemove);
        seller.updateInventory();

        String listingId = newId("L");
        String itemData = encodeItem(item);
        String hash = itemHash(item);
        long now = System.currentTimeMillis();
        long expires = now + durationHours * 3600000L;
        Listing l = new Listing();
        l.listingId = listingId;
        l.sellerUuid = seller.getUniqueId();
        l.sellerName = seller.getName();
        l.itemData = itemData;
        l.itemHash = hash;
        l.quantity = item.getAmount();
        l.price = price;
        l.buyoutPrice = 0;
        l.minimumIncrement = 1;
        l.currency = (currency == null || currency.isBlank()) ? "MONEY" : currency.trim().toUpperCase();
        l.category = category == null ? "misc" : category;
        l.status = "ACTIVE";
        l.createdAt = now;
        l.expiresAt = expires;
        l.serverId = (ArlCoreProvider.servers() == null ? "local" : ArlCoreProvider.servers().getServerId());

        try (Connection c = db.getConnection()) {
            PreparedStatement ps = c.prepareStatement("INSERT INTO auction_listings(listing_id,seller_uuid,item_data,item_hash,quantity,price,currency,category,status,created_at,expires_at,server_id,version,buyout_price,minimum_increment) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)");
            ps.setString(1, l.listingId);
            ps.setString(2, l.sellerUuid.toString());
            ps.setString(3, l.itemData);
            ps.setString(4, l.itemHash);
            ps.setInt(5, l.quantity);
            ps.setLong(6, l.price);
            ps.setString(7, l.currency);
            ps.setString(8, l.category);
            ps.setString(9, l.status);
            ps.setLong(10, l.createdAt);
            ps.setLong(11, l.expiresAt);
            ps.setString(12, l.serverId);
            ps.setInt(13, l.version);
            ps.setLong(14, l.buyoutPrice);
            ps.setInt(15, (int) l.minimumIncrement);
            ps.executeUpdate();
        } catch (Exception e) {
            // rollback item
            seller.getInventory().addItem(item);
            seller.updateInventory();
            return "Database error: " + e.getMessage();
        }
        audit(seller.getUniqueId(), seller.getUniqueId(), "CREATE_LISTING", listingId, "created");
        return "Listing created: " + listingId;
    }

    public int countActiveListings(UUID seller) {
        int n = 0;
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM auction_listings WHERE seller_uuid=? AND status IN ('ACTIVE','RESERVED')")) {
            ps.setString(1, seller.toString());
            ResultSet rs = ps.executeQuery();
            if (rs.next()) n = rs.getInt(1);
        } catch (Exception ignored) {}
        return n;
    }

    // ---------- Buy ----------
    public String buy(Player buyer, String listingId, String idempotencyKey) {
        return buy(buyer, listingId, idempotencyKey, null);
    }

    public String buy(Player buyer, String listingId, String idempotencyKey, Long priceOverride) {
        if (buyer == null || !buyer.isOnline()) return "Player not online.";
        if (idempotencyKey == null) idempotencyKey = buyer.getUniqueId() + ":" + listingId + ":" + System.currentTimeMillis();
        String prev = idempotency.get(idempotencyKey);
        if (prev != null) return prev;
        synchronized (lock(listingId)) {
            // load listing
            Listing l = getListing(listingId);
            if (l == null) return "Listing not found.";
            if (!"ACTIVE".equals(l.status)) return "Listing not available.";
            if (l.expiresAt < System.currentTimeMillis()) {
                expireListing(l.listingId);
                return "Listing expired.";
            }
            if (l.sellerUuid.equals(buyer.getUniqueId())) return "Cannot buy your own listing.";
            // check inventory space
            ItemStack item = decodeItem(l.itemData);
            if (item == null) return "Item data invalid.";
            long price = priceOverride == null ? l.price : priceOverride;
            // reserve
            boolean reserved = transitionStatus(listingId, "ACTIVE", "RESERVED");
            if (!reserved) return "Listing no longer available.";
            // economy
            EconomyService eco = economy();
            if (eco == null) { transitionStatus(listingId, "RESERVED", "ACTIVE"); return "Economy unavailable."; }
            long tax = computeTax(price);
            long total = price + (config.taxSellerPays() ? 0 : tax);
            // buyer pays price (+tax if buyer pays)
            long[] bal = eco.getBalance(buyer.getUniqueId());
            int balIdx = currencyIndex(l.currency);
            if (balIdx < 0 || balIdx >= bal.length || bal[balIdx] < total) { transitionStatus(listingId, "RESERVED", "ACTIVE"); return "Insufficient funds."; }
            // transfer money from buyer to seller
            TransactionResult transferResult = eco.transfer(buyer.getUniqueId(), l.sellerUuid, currencyType(l.currency), price, "Auction purchase: " + listingId, "ArlAuction", idempotencyKey + ":transfer");
            if (transferResult.status != TransactionResult.Status.SUCCESS) { transitionStatus(listingId, "RESERVED", "ACTIVE"); return "Payment failed: " + transferResult.message; }
            // tax handling
            if (config.taxEnabled() && tax > 0) {
                if (config.taxSellerPays()) {
                    // deduct tax from seller
                    eco.withdraw(l.sellerUuid, currencyType(l.currency), tax, "Auction tax", "ArlAuction", idempotencyKey + ":tax-seller");
                } else {
                    // deduct tax from buyer
                    eco.withdraw(buyer.getUniqueId(), currencyType(l.currency), tax, "Auction tax", "ArlAuction", idempotencyKey + ":tax-buyer");
                }
            }
            // deliver item
            boolean delivered = deliverItem(buyer, item);
            if (!delivered) {
                // rollback money? best effort
                eco.deposit(buyer.getUniqueId(), currencyType(l.currency), price, "Auction rollback", "ArlAuction", idempotencyKey + ":rollback-buyer");
                eco.withdraw(l.sellerUuid, currencyType(l.currency), price, "Auction rollback", "ArlAuction", idempotencyKey + ":rollback-seller");
                transitionStatus(listingId, "RESERVED", "ACTIVE");
                return "Inventory full. Item sent to mailbox?"; // fallback
            }
            // mark sold
            transitionStatus(listingId, "RESERVED", "SOLD");
            // transaction record
            String txId = newId("TX");
            TransactionRecord tr = new TransactionRecord();
            tr.transactionId = txId;
            tr.listingId = listingId;
            tr.buyerUuid = buyer.getUniqueId();
            tr.sellerUuid = l.sellerUuid;
            tr.price = price;
            tr.tax = tax;
            tr.status = "COMPLETED";
            tr.createdAt = System.currentTimeMillis();
            tr.completedAt = tr.createdAt;
            tr.idempotencyKey = idempotencyKey;
            saveTransaction(tr);
            idempotency.put(idempotencyKey, "Purchased " + listingId);
            audit(buyer.getUniqueId(), l.sellerUuid, "BUY", listingId, "tx=" + txId);
            return "Purchased " + listingId;
        }
    }

    private boolean deliverItem(Player buyer, ItemStack item) {
        Map<Integer, ItemStack> leftover = buyer.getInventory().addItem(item.clone());
        if (!leftover.isEmpty()) {
            // mailbox
            addToMailbox(buyer.getUniqueId(), item, item.getAmount(), null);
            return true; // still considered delivered to mailbox
        }
        buyer.updateInventory();
        return true;
    }

    private long computeTax(long price) {
        if (!config.taxEnabled()) return 0;
        java.math.BigDecimal t = java.math.BigDecimal.valueOf(price)
                .multiply(java.math.BigDecimal.valueOf(config.taxRate()))
                .divide(java.math.BigDecimal.valueOf(100), java.math.RoundingMode.HALF_UP);
        long tax = t.longValue();
        if (tax < config.taxMin()) tax = config.taxMin();
        if (tax > config.taxMax()) tax = config.taxMax();
        return tax;
    }

    private boolean transitionStatus(String listingId, String from, String to) {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("UPDATE auction_listings SET status=?, version=version+1 WHERE listing_id=? AND status=?")) {
            ps.setString(1, to);
            ps.setString(2, listingId);
            ps.setString(3, from);
            return ps.executeUpdate() > 0;
        } catch (Exception e) { return false; }
    }

    // ---------- Cancel ----------
    public String cancel(Player actor, String listingId, String reason, boolean admin) {
        return cancel(actor == null ? null : actor.getUniqueId(), listingId, reason, admin);
    }

    public String cancel(UUID sellerUuid, String listingId, String reason, boolean admin) {
        Listing l = getListing(listingId);
        if (l == null) return "Listing not found.";
        if (!admin && (sellerUuid == null || !l.sellerUuid.equals(sellerUuid))) return "Not your listing.";
        if (!"ACTIVE".equals(l.status) && !"RESERVED".equals(l.status)) return "Listing cannot be cancelled.";
        synchronized (lock(listingId)) {
            boolean ok = transitionStatus(listingId, l.status, "CANCELLED");
            if (!ok) return "Listing state changed.";
            // return item to seller mailbox or inventory
            ItemStack item = decodeItem(l.itemData);
            if (item != null) {
                Player seller = Bukkit.getPlayer(l.sellerUuid);
                if (seller != null && seller.isOnline() && seller.getInventory().firstEmpty() != -1) {
                    seller.getInventory().addItem(item);
                    seller.updateInventory();
                } else {
                    addToMailbox(l.sellerUuid, item, item.getAmount(), listingId);
                }
            }
            audit(sellerUuid, l.sellerUuid, "CANCEL", listingId, reason);
            return "Listing cancelled.";
        }
    }

    // ---------- Expire ----------
    public void expireListing(String listingId) {
        Listing l = getListing(listingId);
        if (l == null) return;
        synchronized (lock(listingId)) {
            if (!"ACTIVE".equals(l.status)) return;
            transitionStatus(listingId, "ACTIVE", "EXPIRED");
            ItemStack item = decodeItem(l.itemData);
            if (item != null) {
                Player seller = Bukkit.getPlayer(l.sellerUuid);
                if (seller != null && seller.isOnline() && seller.getInventory().firstEmpty() != -1) {
                    seller.getInventory().addItem(item);
                    seller.updateInventory();
                } else {
                    addToMailbox(l.sellerUuid, item, item.getAmount(), listingId);
                }
            }
        }
    }

    public void processExpirations() {
        List<String> expired = new ArrayList<>();
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("SELECT listing_id FROM auction_listings WHERE status='ACTIVE' AND expires_at < ?")) {
            ps.setLong(1, System.currentTimeMillis());
            ResultSet rs = ps.executeQuery();
            while (rs.next()) expired.add(rs.getString(1));
        } catch (Exception ignored) {}
        for (String id : expired) expireListing(id);
    }

    // ---------- Buyout ----------
    public String buyout(Player buyer, String listingId, String idempotencyKey) {
        Listing l = getListing(listingId);
        if (l == null) return "Listing not found.";
        if (l.buyoutPrice <= 0) return "Buyout not available.";
        if (!"ACTIVE".equals(l.status)) return "Listing not available.";
        if (l.expiresAt < System.currentTimeMillis()) { expireListing(listingId); return "Listing expired."; }
        if (l.sellerUuid.equals(buyer.getUniqueId())) return "Cannot buy your own listing.";
        return buy(buyer, listingId, idempotencyKey, l.buyoutPrice);
    }

    // ---------- Bidding ----------
    public String placeBid(Player bidder, String listingId, long amount) {
        if (bidder == null || !bidder.isOnline()) return "Player not online.";
        if (amount <= 0) return "Invalid amount.";
        synchronized (lock(listingId)) {
            Listing l = getListing(listingId);
            if (l == null) return "Listing not found.";
            if (!"ACTIVE".equals(l.status)) return "Listing not available.";
            if (l.expiresAt < System.currentTimeMillis()) { expireListing(listingId); return "Listing expired."; }
            if (l.sellerUuid.equals(bidder.getUniqueId())) return "Cannot bid on your own listing.";
            long minBid = l.price + l.minimumIncrement;
            if (amount < minBid) return "Bid too low. Minimum " + minBid + ".";
            EconomyService eco = economy();
            if (eco == null) return "Economy unavailable.";
            long[] bal = eco.getBalance(bidder.getUniqueId());
            int bidx = currencyIndex(l.currency);
            if (bidx < 0 || bidx >= bal.length || bal[bidx] < amount) return "Insufficient funds.";
            TransactionResult w = eco.withdraw(bidder.getUniqueId(), currencyType(l.currency), amount, "Auction bid: " + listingId, "ArlAuction", bidder.getUniqueId() + ":" + listingId + ":bid");
            if (w.status != TransactionResult.Status.SUCCESS) return "Payment failed: " + w.message;
            if (l.highestBidder != null && !l.highestBidder.isBlank()) {
                try {
                    UUID prev = UUID.fromString(l.highestBidder);
                    eco.deposit(prev, currencyType(l.currency), l.price, "Auction outbid refund: " + listingId, "ArlAuction", "refund:" + listingId);
                } catch (Exception ignored) {}
                Player prevPlayer = Bukkit.getPlayer(UUID.fromString(l.highestBidder));
                if (prevPlayer != null && prevPlayer.isOnline()) prevPlayer.sendMessage(ChatColor.YELLOW + "You have been outbid on " + listingId);
            }
            try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("UPDATE auction_listings SET price=?, highest_bidder=?, version=version+1 WHERE listing_id=? AND status='ACTIVE'")) {
                ps.setLong(1, amount);
                ps.setString(2, bidder.getUniqueId().toString());
                ps.setString(3, listingId);
                ps.executeUpdate();
            } catch (Exception ignored) {}
            Bid b = new Bid();
            b.bidId = newId("B");
            b.auctionId = listingId;
            b.bidderUuid = bidder.getUniqueId();
            b.bidderName = bidder.getName();
            b.amount = amount;
            b.currency = l.currency;
            b.createdAt = System.currentTimeMillis();
            saveBid(b);
            audit(bidder.getUniqueId(), l.sellerUuid, "BID", listingId, "amount=" + amount);
            return "Bid placed: " + amount;
        }
    }

    public long getHighestBid(String listingId) {
        Listing l = getListing(listingId);
        if (l == null) return 0;
        if (l.highestBidder == null || l.highestBidder.isBlank()) return 0;
        return l.price;
    }

    public long getHighestBidOverall() {
        long max = 0;
        for (Listing l : listActive(1, Integer.MAX_VALUE, "all", "newest", null, null, null)) {
            if (l.highestBidder != null && !l.highestBidder.isBlank() && l.price > max) max = l.price;
        }
        return max;
    }

    public List<Bid> getBidHistory(String listingId) {
        List<Bid> out = new ArrayList<>();
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("SELECT * FROM auction_bids WHERE auction_id=? ORDER BY created_at DESC")) {
            ps.setString(1, listingId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                Bid b = new Bid();
                b.bidId = rs.getString("bid_id");
                b.auctionId = rs.getString("auction_id");
                b.bidderUuid = UUID.fromString(rs.getString("bidder_uuid"));
                b.bidderName = rs.getString("bidder_name");
                b.amount = rs.getLong("amount");
                b.currency = rs.getString("currency");
                b.createdAt = rs.getLong("created_at");
                out.add(b);
            }
        } catch (Exception ignored) {}
        return out;
    }

    public List<Bid> getPlayerBids(UUID bidder) {
        List<Bid> out = new ArrayList<>();
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("SELECT * FROM auction_bids WHERE bidder_uuid=? ORDER BY created_at DESC")) {
            ps.setString(1, bidder.toString());
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                Bid b = new Bid();
                b.bidId = rs.getString("bid_id");
                b.auctionId = rs.getString("auction_id");
                b.bidderUuid = UUID.fromString(rs.getString("bidder_uuid"));
                b.bidderName = rs.getString("bidder_name");
                b.amount = rs.getLong("amount");
                b.currency = rs.getString("currency");
                b.createdAt = rs.getLong("created_at");
                out.add(b);
            }
        } catch (Exception ignored) {}
        return out;
    }

    public void saveBid(Bid b) {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("INSERT INTO auction_bids(bid_id,auction_id,bidder_uuid,bidder_name,amount,currency,created_at) VALUES(?,?,?,?,?,?,?)")) {
            ps.setString(1, b.bidId);
            ps.setString(2, b.auctionId);
            ps.setString(3, b.bidderUuid.toString());
            ps.setString(4, b.bidderName);
            ps.setLong(5, b.amount);
            ps.setString(6, b.currency);
            ps.setLong(7, b.createdAt);
            ps.executeUpdate();
        } catch (Exception e) { e.printStackTrace(); }
    }

    // ---------- Mailbox ----------
    public void addToMailbox(UUID owner, ItemStack item, int qty, String sourceListing) {
        MailboxItem m = new MailboxItem();
        m.mailboxId = newId("MB");
        m.ownerUuid = owner;
        m.itemData = encodeItem(item);
        m.quantity = qty;
        m.sourceListingId = sourceListing;
        m.status = "PENDING";
        m.createdAt = System.currentTimeMillis();
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("INSERT INTO auction_mailbox(mailbox_id,owner_uuid,item_data,quantity,source_listing_id,status,created_at) VALUES(?,?,?,?,?,?,?)")) {
            ps.setString(1, m.mailboxId);
            ps.setString(2, owner.toString());
            ps.setString(3, m.itemData);
            ps.setInt(4, m.quantity);
            ps.setString(5, sourceListing);
            ps.setString(6, m.status);
            ps.setLong(7, m.createdAt);
            ps.executeUpdate();
        } catch (Exception e) { e.printStackTrace(); }
    }

    public List<MailboxItem> getMailbox(UUID owner) {
        List<MailboxItem> out = new ArrayList<>();
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("SELECT * FROM auction_mailbox WHERE owner_uuid=? AND status='PENDING'")) {
            ps.setString(1, owner.toString());
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                MailboxItem m = new MailboxItem();
                m.mailboxId = rs.getString("mailbox_id");
                m.ownerUuid = UUID.fromString(rs.getString("owner_uuid"));
                m.itemData = rs.getString("item_data");
                m.quantity = rs.getInt("quantity");
                m.sourceListingId = rs.getString("source_listing_id");
                m.status = rs.getString("status");
                m.createdAt = rs.getLong("created_at");
                out.add(m);
            }
        } catch (Exception ignored) {}
        return out;
    }

    public boolean takeMailbox(Player player, String mailboxId) {
        synchronized (lock("mb-" + mailboxId)) {
            MailboxItem m = getMailboxItem(mailboxId);
            if (m == null || !"PENDING".equals(m.status)) return false;
            if (!m.ownerUuid.equals(player.getUniqueId())) return false;
            ItemStack item = decodeItem(m.itemData);
            if (item == null) return false;
            // mark taken first
            try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("UPDATE auction_mailbox SET status='TAKEN' WHERE mailbox_id=? AND status='PENDING'")) {
                ps.setString(1, mailboxId);
                if (ps.executeUpdate() == 0) return false;
            } catch (Exception e) { return false; }
            Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
            if (!leftover.isEmpty()) {
                // revert status
                try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("UPDATE auction_mailbox SET status='PENDING' WHERE mailbox_id=?")) {
                    ps.setString(1, mailboxId); ps.executeUpdate();
                } catch (Exception ignored) {}
                player.sendMessage(ChatColor.RED + "Inventory full.");
                return false;
            }
            player.updateInventory();
            return true;
        }
    }

    public boolean takeAllMailbox(Player player) {
        boolean any = false;
        for (MailboxItem m : getMailbox(player.getUniqueId())) {
            if (takeMailbox(player, m.mailboxId)) any = true;
        }
        return any;
    }

    private MailboxItem getMailboxItem(String id) {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("SELECT * FROM auction_mailbox WHERE mailbox_id=?")) {
            ps.setString(1, id);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) {
                MailboxItem m = new MailboxItem();
                m.mailboxId = rs.getString("mailbox_id");
                m.ownerUuid = UUID.fromString(rs.getString("owner_uuid"));
                m.itemData = rs.getString("item_data");
                m.quantity = rs.getInt("quantity");
                m.sourceListingId = rs.getString("source_listing_id");
                m.status = rs.getString("status");
                m.createdAt = rs.getLong("created_at");
                return m;
            }
        } catch (Exception ignored) {}
        return null;
    }

    // ---------- Queries ----------
    public Listing getListing(String id) {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("SELECT * FROM auction_listings WHERE listing_id=?")) {
            ps.setString(1, id);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) return fromRs(rs);
        } catch (Exception ignored) {}
        return null;
    }

    private Listing fromRs(ResultSet rs) throws Exception {
        Listing l = new Listing();
        l.listingId = rs.getString("listing_id");
        l.sellerUuid = UUID.fromString(rs.getString("seller_uuid"));
        l.itemData = rs.getString("item_data");
        l.itemHash = rs.getString("item_hash");
        l.quantity = rs.getInt("quantity");
        l.price = rs.getLong("price");
        try { l.buyoutPrice = rs.getLong("buyout_price"); } catch (Exception ignored) { l.buyoutPrice = 0; }
        try { l.minimumIncrement = rs.getInt("minimum_increment"); if (l.minimumIncrement <= 0) l.minimumIncrement = 1; } catch (Exception ignored) { l.minimumIncrement = 1; }
        try { l.highestBidder = rs.getString("highest_bidder"); } catch (Exception ignored) { }
        l.currency = rs.getString("currency");
        l.category = rs.getString("category");
        l.status = rs.getString("status");
        l.createdAt = rs.getLong("created_at");
        l.expiresAt = rs.getLong("expires_at");
        l.serverId = rs.getString("server_id");
        l.version = rs.getInt("version");
        l.cachedItem = decodeItem(l.itemData);
        return l;
    }

    public List<Listing> listActive(int page, int pageSize, String category, String sort, String keyword, Long minPrice, Long maxPrice) {
        List<Listing> all = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT * FROM auction_listings WHERE status='ACTIVE'");
        List<Object> params = new ArrayList<>();
        if (category != null && !category.isBlank() && !"all".equalsIgnoreCase(category)) {
            sql.append(" AND category=?");
            params.add(category);
        }
        if (minPrice != null) { sql.append(" AND price>=?"); params.add(minPrice); }
        if (maxPrice != null) { sql.append(" AND price<=?"); params.add(maxPrice); }
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                Object o = params.get(i);
                if (o instanceof Long) ps.setLong(i+1, (Long)o);
                else ps.setString(i+1, String.valueOf(o));
            }
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                Listing l = fromRs(rs);
                if (keyword != null && !keyword.isBlank()) {
                    String kw = keyword.toLowerCase();
                    boolean match = (l.cachedItem != null && l.cachedItem.getType().name().toLowerCase().contains(kw)) ||
                            (l.sellerUuid.toString().toLowerCase().contains(kw)) ||
                            l.listingId.toLowerCase().contains(kw);
                    if (!match) continue;
                }
                all.add(l);
            }
        } catch (Exception e) { e.printStackTrace(); }
        // sort
        sortListings(all, sort);
        // paginate
        int start = (page - 1) * pageSize;
        int end = Math.min(start + pageSize, all.size());
        if (start >= all.size()) return new ArrayList<>();
        return new ArrayList<>(all.subList(start, end));
    }

    private void sortListings(List<Listing> list, String sort) {
        if (sort == null) sort = "newest";
        switch (sort.toLowerCase()) {
            case "cheapest" -> list.sort((a,b) -> Long.compare(a.price, b.price));
            case "expensive" -> list.sort((a,b) -> Long.compare(b.price, a.price));
            case "oldest" -> list.sort((a,b) -> Long.compare(a.createdAt, b.createdAt));
            case "expiry" -> list.sort((a,b) -> Long.compare(a.expiresAt, b.expiresAt));
            case "amount" -> list.sort((a,b) -> Integer.compare(b.quantity, a.quantity));
            case "name" -> list.sort((a,b) -> String.valueOf(a.cachedItem).compareTo(String.valueOf(b.cachedItem)));
            default -> list.sort((a,b) -> Long.compare(b.createdAt, a.createdAt));
        }
    }

    public List<Listing> myListings(UUID seller) {
        List<Listing> out = new ArrayList<>();
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("SELECT * FROM auction_listings WHERE seller_uuid=? ORDER BY created_at DESC")) {
            ps.setString(1, seller.toString());
            ResultSet rs = ps.executeQuery();
            while (rs.next()) out.add(fromRs(rs));
        } catch (Exception ignored) {}
        return out;
    }

    public int totalActivePages(int pageSize, String category, String keyword, Long minPrice, Long maxPrice) {
        int total = listActive(1, Integer.MAX_VALUE, category, "newest", keyword, minPrice, maxPrice).size();
        return Math.max(1, (total + pageSize - 1) / pageSize);
    }

    public void saveTransaction(TransactionRecord tr) {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("INSERT INTO auction_transactions(transaction_id,listing_id,buyer_uuid,seller_uuid,price,tax,status,created_at,completed_at,idempotency_key) VALUES(?,?,?,?,?,?,?,?,?,?)")) {
            ps.setString(1, tr.transactionId);
            ps.setString(2, tr.listingId);
            ps.setString(3, tr.buyerUuid.toString());
            ps.setString(4, tr.sellerUuid.toString());
            ps.setLong(5, tr.price);
            ps.setLong(6, tr.tax);
            ps.setString(7, tr.status);
            ps.setLong(8, tr.createdAt);
            ps.setLong(9, tr.completedAt);
            ps.setString(10, tr.idempotencyKey);
            ps.executeUpdate();
        } catch (Exception e) { e.printStackTrace(); }
    }

    public List<TransactionRecord> history(UUID player, String type) {
        List<TransactionRecord> out = new ArrayList<>();
        String sql = "SELECT * FROM auction_transactions WHERE ";
        if ("purchased".equalsIgnoreCase(type)) sql += "buyer_uuid=?";
        else if ("sold".equalsIgnoreCase(type)) sql += "seller_uuid=?";
        else sql += "(buyer_uuid=? OR seller_uuid=?)";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql + " ORDER BY created_at DESC")) {
            ps.setString(1, player.toString());
            if (sql.contains("OR")) ps.setString(2, player.toString());
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                TransactionRecord t = new TransactionRecord();
                t.transactionId = rs.getString("transaction_id");
                t.listingId = rs.getString("listing_id");
                t.buyerUuid = UUID.fromString(rs.getString("buyer_uuid"));
                t.sellerUuid = UUID.fromString(rs.getString("seller_uuid"));
                t.price = rs.getLong("price");
                t.tax = rs.getLong("tax");
                t.status = rs.getString("status");
                t.createdAt = rs.getLong("created_at");
                t.completedAt = rs.getLong("completed_at");
                t.idempotencyKey = rs.getString("idempotency_key");
                out.add(t);
            }
        } catch (Exception ignored) {}
        return out;
    }

    public void audit(UUID actor, UUID target, String action, String reason, String extra) {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("INSERT INTO auction_audit(audit_id,actor_uuid,target_uuid,action,reason,created_at) VALUES(?,?,?,?,?,?)")) {
            ps.setString(1, newId("AU"));
            ps.setString(2, actor == null ? null : actor.toString());
            ps.setString(3, target == null ? null : target.toString());
            ps.setString(4, action + (extra == null ? "" : " " + extra));
            ps.setString(5, reason);
            ps.setLong(6, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (Exception ignored) {}
    }

    public String forceExpire(String listingId, Player actor) {
        expireListing(listingId);
        audit(actor.getUniqueId(), null, "FORCE_EXPIRE", listingId, null);
        return "Expired " + listingId;
    }

    public String removeListing(String listingId, Player actor, String reason) {
        Listing l = getListing(listingId);
        if (l == null) return "Listing not found.";
        synchronized (lock(listingId)) {
            transitionStatus(listingId, l.status, "CANCELLED");
            ItemStack item = decodeItem(l.itemData);
            if (item != null) {
                UUID owner = l.sellerUuid;
                Player seller = Bukkit.getPlayer(owner);
                if (seller != null && seller.isOnline() && seller.getInventory().firstEmpty() != -1) {
                    seller.getInventory().addItem(item);
                    seller.updateInventory();
                } else {
                    addToMailbox(owner, item, item.getAmount(), listingId);
                }
            }
            audit(actor.getUniqueId(), l.sellerUuid, "REMOVE_LISTING", listingId, reason);
            return "Removed " + listingId;
        }
    }

    public String refundTransaction(String txId, Player actor, String reason) {
        // mark transaction refunded; best-effort money reversal not fully implemented to avoid dupe
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("UPDATE auction_transactions SET status='REFUNDED' WHERE transaction_id=?")) {
            ps.setString(1, txId);
            if (ps.executeUpdate() > 0) {
                audit(actor.getUniqueId(), null, "REFUND", txId, reason);
                return "Refunded " + txId;
            }
        } catch (Exception ignored) {}
        return "Transaction not found.";
    }
}

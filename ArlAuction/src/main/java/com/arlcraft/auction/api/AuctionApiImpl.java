package com.arlcraft.auction.api;

import com.arlcraft.auction.ArlAuction;
import com.arlcraft.auction.model.Listing;
import com.arlcraft.auction.service.AuctionService;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class AuctionApiImpl implements AuctionAPI {

    private final ArlAuction plugin;
    private final AuctionService service;

    public AuctionApiImpl(ArlAuction plugin) {
        this.plugin = plugin;
        this.service = plugin.getService();
    }

    private AuctionListing toView(Listing l) {
        if (l == null) return null;
        return new AuctionListing(
                l.listingId, l.sellerUuid, l.sellerName,
                l.cachedItem == null ? "" : l.cachedItem.getType().name(),
                l.quantity, BigDecimal.valueOf(l.price), BigDecimal.valueOf(l.buyoutPrice),
                l.currency, l.highestBidder, l.status, l.createdAt, l.expiresAt);
    }

    @Override
    public CompletableFuture<AuctionResult> createListing(Player player, ItemStack item, BigDecimal startingPrice,
                                                         BigDecimal buyoutPrice, int durationHours, String currencyId, String category) {
        return CompletableFuture.supplyAsync(() -> {
            if (player == null) return AuctionResult.fail("Player required.");
            if (startingPrice == null) return AuctionResult.fail("Price required.");
            String res = service.createListing(player, item, startingPrice.longValue(), buyoutPrice == null ? 0 : buyoutPrice.longValue(), 1, durationHours, category, currencyId);
            boolean ok = res != null && res.toLowerCase().contains("created");
            String id = ok ? res.substring(res.indexOf(":") + 2).trim() : null;
            return new AuctionResult(ok, res, id);
        });
    }

    @Override
    public CompletableFuture<AuctionListing> getListing(String auctionId) {
        return CompletableFuture.supplyAsync(() -> toView(service.getListing(auctionId)));
    }

    @Override
    public CompletableFuture<List<AuctionListing>> getActiveListings(int page, int pageSize, String category, String sort,
                                                                     String keyword, BigDecimal minPrice, BigDecimal maxPrice) {
        return CompletableFuture.supplyAsync(() -> {
            List<AuctionListing> out = new ArrayList<>();
            Long mn = minPrice == null ? null : minPrice.longValue();
            Long mx = maxPrice == null ? null : maxPrice.longValue();
            for (Listing l : service.listActive(page, pageSize, category, sort, keyword, mn, mx)) out.add(toView(l));
            return out;
        });
    }

    @Override
    public CompletableFuture<List<AuctionListing>> searchListings(String keyword) {
        return getActiveListings(1, 45, "all", "newest", keyword, null, null);
    }

    @Override
    public CompletableFuture<AuctionResult> cancelListing(String auctionId, UUID seller) {
        return CompletableFuture.supplyAsync(() -> {
            String res = service.cancel(seller, auctionId, "api", false);
            boolean ok = res != null && res.toLowerCase().contains("cancel");
            return new AuctionResult(ok, res, auctionId);
        });
    }

    @Override
    public CompletableFuture<AuctionResult> placeBid(String auctionId, UUID bidder, BigDecimal amount) {
        return CompletableFuture.supplyAsync(() -> {
            Player p = bidder == null ? null : Bukkit.getPlayer(bidder);
            if (p == null) return AuctionResult.fail("Bidder not online.");
            String res = service.placeBid(p, auctionId, amount == null ? 0 : amount.longValue());
            boolean ok = res != null && res.toLowerCase().contains("placed");
            return new AuctionResult(ok, res, auctionId);
        });
    }

    @Override
    public CompletableFuture<BigDecimal> getHighestBid(String auctionId) {
        return CompletableFuture.supplyAsync(() -> BigDecimal.valueOf(service.getHighestBid(auctionId)));
    }

    @Override
    public CompletableFuture<List<AuctionBid>> getBidHistory(String auctionId) {
        return CompletableFuture.supplyAsync(() -> {
            List<AuctionBid> out = new ArrayList<>();
            for (com.arlcraft.auction.model.Bid b : service.getBidHistory(auctionId)) {
                out.add(new AuctionBid(b.bidId, b.auctionId, b.bidderUuid, b.bidderName, BigDecimal.valueOf(b.amount), b.currency, b.createdAt));
            }
            return out;
        });
    }

    @Override
    public CompletableFuture<AuctionResult> buyout(String auctionId, UUID buyer) {
        return CompletableFuture.supplyAsync(() -> {
            Player p = buyer == null ? null : Bukkit.getPlayer(buyer);
            if (p == null) return AuctionResult.fail("Buyer not online.");
            String res = service.buyout(p, auctionId, buyer + ":" + auctionId);
            boolean ok = res != null && res.toLowerCase().contains("purchased");
            return new AuctionResult(ok, res, auctionId);
        });
    }

    @Override
    public CompletableFuture<List<AuctionListing>> getPlayerListings(UUID uuid) {
        return CompletableFuture.supplyAsync(() -> {
            List<AuctionListing> out = new ArrayList<>();
            for (Listing l : service.myListings(uuid)) out.add(toView(l));
            return out;
        });
    }

    @Override
    public CompletableFuture<List<AuctionBid>> getPlayerBids(UUID uuid) {
        return CompletableFuture.supplyAsync(() -> {
            List<AuctionBid> out = new ArrayList<>();
            for (com.arlcraft.auction.model.Bid b : service.getPlayerBids(uuid)) {
                out.add(new AuctionBid(b.bidId, b.auctionId, b.bidderUuid, b.bidderName, BigDecimal.valueOf(b.amount), b.currency, b.createdAt));
            }
            return out;
        });
    }

    @Override
    public CompletableFuture<List<AuctionTransaction>> getAuctionHistory(UUID uuid) {
        return CompletableFuture.supplyAsync(() -> {
            List<AuctionTransaction> out = new ArrayList<>();
            for (com.arlcraft.auction.model.TransactionRecord t : service.history(uuid, "all")) {
                out.add(new AuctionTransaction(t.transactionId, t.listingId, t.buyerUuid, t.sellerUuid,
                        BigDecimal.valueOf(t.price), BigDecimal.valueOf(t.tax), t.status, t.createdAt, t.completedAt));
            }
            return out;
        });
    }

    @Override
    public CompletableFuture<String> getAuctionStatus() {
        return CompletableFuture.completedFuture("OK");
    }
}
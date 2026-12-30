package com.arlcraft.auction.api;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface AuctionAPI {

    CompletableFuture<AuctionResult> createListing(Player player, ItemStack item, BigDecimal startingPrice,
                                                   BigDecimal buyoutPrice, int durationHours, String currencyId, String category);

    CompletableFuture<AuctionListing> getListing(String auctionId);

    CompletableFuture<List<AuctionListing>> getActiveListings(int page, int pageSize, String category, String sort,
                                                             String keyword, BigDecimal minPrice, BigDecimal maxPrice);

    CompletableFuture<List<AuctionListing>> searchListings(String keyword);

    CompletableFuture<AuctionResult> cancelListing(String auctionId, UUID seller);

    CompletableFuture<AuctionResult> placeBid(String auctionId, UUID bidder, BigDecimal amount);

    CompletableFuture<BigDecimal> getHighestBid(String auctionId);

    CompletableFuture<List<AuctionBid>> getBidHistory(String auctionId);

    CompletableFuture<AuctionResult> buyout(String auctionId, UUID buyer);

    CompletableFuture<List<AuctionListing>> getPlayerListings(UUID uuid);

    CompletableFuture<List<AuctionBid>> getPlayerBids(UUID uuid);

    CompletableFuture<List<AuctionTransaction>> getAuctionHistory(UUID uuid);

    CompletableFuture<String> getAuctionStatus();
}
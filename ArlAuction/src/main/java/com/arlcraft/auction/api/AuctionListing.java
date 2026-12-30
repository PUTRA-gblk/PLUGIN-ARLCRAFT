package com.arlcraft.auction.api;

import java.math.BigDecimal;
import java.util.UUID;

public record AuctionListing(
        String auctionId,
        UUID sellerUuid,
        String sellerName,
        String itemSummary,
        int quantity,
        BigDecimal price,
        BigDecimal buyoutPrice,
        String currencyId,
        String highestBidder,
        String status,
        long createdAt,
        long expiresAt
) { }
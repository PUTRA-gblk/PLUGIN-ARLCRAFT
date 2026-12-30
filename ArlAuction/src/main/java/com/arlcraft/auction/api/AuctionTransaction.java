package com.arlcraft.auction.api;

import java.math.BigDecimal;
import java.util.UUID;

public record AuctionTransaction(
        String transactionId,
        String auctionId,
        UUID buyerUuid,
        UUID sellerUuid,
        BigDecimal price,
        BigDecimal fee,
        String status,
        long createdAt,
        long completedAt
) { }
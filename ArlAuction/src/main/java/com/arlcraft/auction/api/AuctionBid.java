package com.arlcraft.auction.api;

import java.math.BigDecimal;
import java.util.UUID;

public record AuctionBid(
        String bidId,
        String auctionId,
        UUID bidderUuid,
        String bidderName,
        BigDecimal amount,
        String currencyId,
        long createdAt
) { }
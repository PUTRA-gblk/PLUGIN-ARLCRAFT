package com.arlcraft.auction.model;

import java.util.UUID;

public class TransactionRecord {
    public String transactionId;
    public String listingId;
    public UUID buyerUuid;
    public UUID sellerUuid;
    public long price;
    public long tax;
    public String status;
    public long createdAt;
    public long completedAt;
    public String idempotencyKey;
}

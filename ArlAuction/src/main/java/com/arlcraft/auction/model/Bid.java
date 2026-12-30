package com.arlcraft.auction.model;

import java.util.UUID;

public class Bid {
    public String bidId;
    public String auctionId;
    public UUID bidderUuid;
    public String bidderName;
    public long amount;
    public String currency = "MONEY";
    public long createdAt;
}
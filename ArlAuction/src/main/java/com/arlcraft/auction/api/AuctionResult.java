package com.arlcraft.auction.api;

public record AuctionResult(boolean success, String message, String auctionId) {
    public static AuctionResult ok(String message, String auctionId) { return new AuctionResult(true, message, auctionId); }
    public static AuctionResult fail(String message) { return new AuctionResult(false, message, null); }
}
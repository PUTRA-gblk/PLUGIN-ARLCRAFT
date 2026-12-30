package com.arlcraft.shop.model;

/** Transaction types and states shared by the service, the repository and the recovery routine. */
public final class TxStatus {
    private TxStatus() { }

    public static final String TYPE_BUY = "BUY";
    public static final String TYPE_SELL = "SELL";
    public static final String TYPE_SELL_ALL = "SELL_ALL";

    /** Row stored; stock (for BUY) reserved; no money moved, no items moved. */
    public static final String PENDING = "PENDING";
    /** BUY only: money has been withdrawn from ArlEconomy. */
    public static final String PAID = "PAID";
    /** SELL only: items have been removed from the player inventory. */
    public static final String ITEMS_REMOVED = "ITEMS_REMOVED";
    public static final String COMPLETED = "COMPLETED";
    /** Nothing was exchanged; safe final state. */
    public static final String FAILED = "FAILED";
    /** Money was returned (BUY) or paid out for removed items (SELL); safe final state. */
    public static final String REFUNDED = "REFUNDED";
}

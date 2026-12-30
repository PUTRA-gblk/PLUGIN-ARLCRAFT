package com.arlcraft.shop.model;

/** One shop transaction row (arlshop_transactions). */
public final class TxRecord {
    public String txnId = "";
    public String idempotencyKey = "";
    public String playerUuid = "";
    public String playerName = "";
    public String type = "";
    public String itemId = "";
    public String material = "";
    public int amount = 0;
    public long unitPrice = 0;
    public long total = 0;
    public String currency = "MONEY";
    public String status = TxStatus.PENDING;
    public String serverId = "";
    public String worldName = "";
    public String economyTxnId = "";
    /** BUY: stock scope key (prefixed "stock:") when stock was reserved. SELL: "ID:amount,ID:amount". */
    public String details = "";
    public long createdAt = 0;
    public long updatedAt = 0;

    public boolean isBuy() { return TxStatus.TYPE_BUY.equals(type); }
    public boolean isSell() { return TxStatus.TYPE_SELL.equals(type) || TxStatus.TYPE_SELL_ALL.equals(type); }

    public String stockScopeKey() {
        return details != null && details.startsWith("stock:") ? details.substring(6) : "";
    }
}

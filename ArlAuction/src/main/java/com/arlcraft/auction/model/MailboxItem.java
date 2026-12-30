package com.arlcraft.auction.model;

import java.util.UUID;

public class MailboxItem {
    public String mailboxId;
    public UUID ownerUuid;
    public String itemData;
    public int quantity;
    public String sourceListingId;
    public String status = "PENDING";
    public long createdAt;
}

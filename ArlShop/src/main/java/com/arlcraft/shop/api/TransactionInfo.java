package com.arlcraft.shop.api;

import java.math.BigDecimal;
import java.util.UUID;

public record TransactionInfo(String transactionId, UUID playerUuid, String shopId, String itemId, String type,
                              int quantity, BigDecimal unitPrice, BigDecimal total, String currency, String status,
                              long createdAt) { }
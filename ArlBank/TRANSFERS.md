# Transfers

Between accounts (same currency). Fee, min/max, daily limit, cooldown, confirmation. Database transaction for balance changes. Two transaction records (TRANSFER_OUT/TRANSFER_IN) share reference id. Duplicate protection via idempotency key.
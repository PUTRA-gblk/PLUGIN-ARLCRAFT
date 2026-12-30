# Accounts

Account types: PERSONAL, SAVINGS, BUSINESS (if enabled). Status: ACTIVE, FROZEN, CLOSED. Fields: accountId, accountNumber (unique), ownerUuid, name, type, currencyId, status, timestamps, lastTransactionAt. Close requires zero balance. Frozen blocks normal transactions.
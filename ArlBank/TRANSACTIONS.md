# Transactions

Fields: transactionId, referenceId, accountId, playerUuid, type, currencyId, amount, fee, balanceBefore, balanceAfter, status, actor, reason, sourcePlugin, sourceServer, createdAt. Types: DEPOSIT, WITHDRAW, TRANSFER_IN, TRANSFER_OUT, INTEREST, FEE, ADMIN_ADJUSTMENT. Status: PENDING, SUCCESS, FAILED, COMPENSATED. History preserved on balance reset.
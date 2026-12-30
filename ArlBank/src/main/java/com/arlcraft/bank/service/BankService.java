package com.arlcraft.bank.service;

import com.arlcraft.bank.config.BankConfig;
import com.arlcraft.bank.database.BankRepository;
import com.arlcraft.bank.database.StorageException;
import com.arlcraft.bank.model.AccountStatus;
import com.arlcraft.bank.model.AccountType;
import com.arlcraft.bank.model.BankAccount;
import com.arlcraft.bank.model.BankResult;
import com.arlcraft.bank.model.BankTransaction;
import com.arlcraft.bank.model.InterestRecord;
import com.arlcraft.bank.model.JournalEntry;
import com.arlcraft.bank.model.TransactionStatus;
import com.arlcraft.bank.model.TransactionType;
import com.arlcraft.bank.network.BankNetwork;
import com.arlcraft.bank.util.CoreLog;
import com.arlcraft.economy.api.ArlEconomyAPI;
import com.arlcraft.economy.model.CurrencyType;
import com.arlcraft.economy.model.TransactionResult;
import com.arlcraft.economy.service.EconomyService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

public class BankService implements com.arlcraft.bank.api.BankAPI {

    private final BankRepository repo;
    private final BankConfig config;
    private final String serverId;
    private final Executor executor;
    private final java.util.function.LongSupplier clock;
    private BankNetwork network;

    private final Map<String, Object> accountLocks = new ConcurrentHashMap<>();
    private final Map<UUID, Long> transferCooldown = new ConcurrentHashMap<>();
    private final Map<String, BigDecimal> savingsTargets = new HashMap<>();

    public BankService(BankRepository repo, BankConfig config, String serverId,
                       java.util.function.LongSupplier clock, Executor executor) {
        this.repo = repo;
        this.config = config;
        this.serverId = serverId == null || serverId.isBlank() ? "server-01" : serverId;
        this.clock = clock == null ? System::currentTimeMillis : clock;
        this.executor = executor == null ? Runnable::run : executor;
    }

    public void setNetwork(BankNetwork n) { this.network = n; }
    public BankConfig getConfig() { return config; }
    public BankRepository getRepo() { return repo; }

    private Object lock(String id) {
        return accountLocks.computeIfAbsent(id, k -> new Object());
    }

    private EconomyService econ() {
        try { return ArlEconomyAPI.get().getService(); } catch (Throwable t) { return null; }
    }

    private long now() { return clock.getAsLong(); }

    // ---------- account management ----------

    public BankAccount createAccount(UUID owner, AccountType type, String currencyId, String name) {
        if (owner == null) return null;
        if (type == AccountType.BUSINESS && !config.businessAccountsEnabled) return null;
        if (currencyId == null || currencyId.isBlank()) currencyId = "MONEY";
        BankAccount a = new BankAccount();
        a.ownerUuid = owner;
        a.accountType = type;
        a.currencyId = currencyId;
        a.accountName = name == null || name.isBlank() ? (type.name() + " Account") : name;
        a.status = AccountStatus.ACTIVE;
        a.accountNumber = generateAccountNumber();
        a.createdAt = now();
        a.updatedAt = now();
        a.balance = 0;
        try {
            repo.insertAccount(a);
            invalidateAccountCache(owner);
        } catch (Exception e) {
            CoreLog.error("createAccount failed", e);
            return null;
        }
        if (network != null) network.publishAccountCreated(a.accountId, owner);
        return a;
    }

    private String generateAccountNumber() {
        String num;
        do {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < config.accountNumberLength; i++) {
                sb.append((int) (Math.random() * 10));
            }
            num = sb.toString();
            try {
                if (!repo.accountNumberExists(num)) break;
            } catch (Exception e) { break; }
        } while (true);
        return num;
    }

    public BankAccount getAccount(String accountId) {
        if (accountId == null) return null;
        try { return repo.getAccount(accountId); } catch (Exception e) { return null; }
    }

    public BankAccount getAccountByNumber(String number) {
        if (number == null) return null;
        try { return repo.getAccountByNumber(number); } catch (Exception e) { return null; }
    }

    private final Map<UUID, List<BankAccount>> accountCache = new ConcurrentHashMap<>();
    public List<BankAccount> getPlayerAccounts(UUID owner) {
        if (owner == null) return List.of();
        List<BankAccount> cached = accountCache.get(owner);
        if (cached != null) return cached;
        try {
            List<BankAccount> list = repo.getAccountsByOwner(owner);
            accountCache.put(owner, list);
            return list;
        } catch (Exception e) { return List.of(); }
    }
    private void invalidateAccountCache(UUID owner) { if (owner != null) accountCache.remove(owner); }

    public BankResult renameAccount(String accountId, UUID requester, String newName) {
        BankAccount a = getAccount(accountId);
        if (a == null) return BankResult.ACCOUNT_NOT_FOUND;
        if (!a.ownerUuid.equals(requester)) return BankResult.OWNERSHIP_VIOLATION;
        if (a.status == AccountStatus.CLOSED) return BankResult.ACCOUNT_CLOSED;
        if (newName == null || newName.isBlank()) return BankResult.INVALID_AMOUNT;
        a.accountName = newName;
        try { repo.updateAccount(a); invalidateAccountCache(a.ownerUuid); } catch (Exception e) { return BankResult.DATABASE_ERROR; }
        return BankResult.SUCCESS;
    }

    public BankResult closeAccount(String accountId, UUID requester) {
        BankAccount a = getAccount(accountId);
        if (a == null) return BankResult.ACCOUNT_NOT_FOUND;
        if (!a.ownerUuid.equals(requester)) return BankResult.OWNERSHIP_VIOLATION;
        if (a.balance != 0) return BankResult.INVALID_AMOUNT; // must settle balance
        a.status = AccountStatus.CLOSED;
        try { repo.updateAccount(a); invalidateAccountCache(a.ownerUuid); } catch (Exception e) { return BankResult.DATABASE_ERROR; }
        return BankResult.SUCCESS;
    }

    public BankResult freezeAccount(String accountId, String actor) {
        BankAccount a = getAccount(accountId);
        if (a == null) return BankResult.ACCOUNT_NOT_FOUND;
        a.status = AccountStatus.FROZEN;
        try { repo.updateAccount(a); invalidateAccountCache(a.ownerUuid); } catch (Exception e) { return BankResult.DATABASE_ERROR; }
        if (network != null) network.publishStatusChanged(a.accountId, a.ownerUuid, "FROZEN");
        return BankResult.SUCCESS;
    }

    public BankResult unfreezeAccount(String accountId, String actor) {
        BankAccount a = getAccount(accountId);
        if (a == null) return BankResult.ACCOUNT_NOT_FOUND;
        a.status = AccountStatus.ACTIVE;
        try { repo.updateAccount(a); invalidateAccountCache(a.ownerUuid); } catch (Exception e) { return BankResult.DATABASE_ERROR; }
        if (network != null) network.publishStatusChanged(a.accountId, a.ownerUuid, "ACTIVE");
        return BankResult.SUCCESS;
    }

    public boolean ownsAccount(UUID owner, String accountId) {
        BankAccount a = getAccount(accountId);
        return a != null && a.ownerUuid.equals(owner);
    }

    // ---------- fees ----------
    private long fee(long amount, double rate, boolean enabled) {
        if (!enabled || rate <= 0) return 0;
        return BigDecimal.valueOf(amount).multiply(BigDecimal.valueOf(rate)).setScale(0, RoundingMode.HALF_UP).longValue();
    }

    // ---------- limits ----------
    private long periodStartDay() {
        return LocalDate.now().toEpochDay();
    }

    private BankResult checkLimit(String accountId, long amount) {
        long day = periodStartDay();
        long periodStart = day;
        try {
            long curAmt = repo.getDailyAmount(accountId, "TRANSFER", periodStart);
            int curCnt = repo.getDailyCount(accountId, "TRANSFER", periodStart);
            if (curCnt + 1 > config.dailyLimitCount) return BankResult.LIMIT_EXCEEDED;
            if (curAmt + amount > config.dailyLimitAmount) return BankResult.LIMIT_EXCEEDED;
        } catch (Exception e) { }
        return BankResult.SUCCESS;
    }

    // ---------- deposit ----------

    public BankResult deposit(String accountId, long amount, UUID actor, String idempotencyKey, String sourcePlugin, String reason) {
        if (amount <= 0) return BankResult.INVALID_AMOUNT;
        BankAccount a = getAccount(accountId);
        if (a == null) return BankResult.ACCOUNT_NOT_FOUND;
        if (a.status != AccountStatus.ACTIVE) return BankResult.ACCOUNT_FROZEN;
        if (amount < config.minDeposit || amount > config.maxDeposit) return BankResult.LIMIT_EXCEEDED;
        EconomyService e = econ();
        if (e == null) return BankResult.TRANSACTION_FAILED;

        // idempotency
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            try {
                JournalEntry existing = repo.getJournal(idempotencyKey);
                if (existing != null) return BankResult.DUPLICATE_TRANSACTION;
            } catch (Exception ignored) { }
        }

        Object l = lock(accountId);
        synchronized (l) {
            // wallet balance check
            long[] w = e.getBalance(a.ownerUuid);
            int idx = currencyIndex(a.currencyId);
            if (idx < 0 || idx >= w.length) return BankResult.CURRENCY_MISMATCH;
            if (w[idx] < amount) return BankResult.INSUFFICIENT_FUNDS;

            long feeAmt = fee(amount, config.depositFee, config.depositFeeEnabled);
            long journalId = System.nanoTime();
            String jId = "J-" + journalId;
            JournalEntry j = new JournalEntry();
            j.journalId = jId;
            j.idempotencyKey = idempotencyKey;
            j.operationType = "DEPOSIT";
            j.sourceAccount = null;
            j.targetAccount = accountId;
            j.amount = amount;
            j.status = "PENDING";
            j.createdAt = now();
            j.updatedAt = now();
            try { repo.insertJournal(j); } catch (Exception ex) {
                // idempotency duplicate
                if (idempotencyKey != null) {
                    try { if (repo.getJournal(idempotencyKey) != null) return BankResult.DUPLICATE_TRANSACTION; } catch (Exception ignored) { }
                }
                return BankResult.DATABASE_ERROR;
            }

            // wallet withdraw
            TransactionResult wr = e.withdraw(a.ownerUuid, currencyType(a.currencyId), amount, reason == null ? "Bank deposit" : reason, sourcePlugin == null ? "ArlBank" : sourcePlugin, idempotencyKey == null ? jId : idempotencyKey);
            if (wr == null || wr.status != TransactionResult.Status.SUCCESS) {
                try { repo.updateJournalStatus(jId, "FAILED", "wallet withdraw failed"); } catch (Exception ignored) { }
                return BankResult.TRANSACTION_FAILED;
            }

            // bank update
            long before = a.balance;
            long newBal = a.balance + (amount - feeAmt);
            if (newBal < a.balance) {
                // overflow: compensate wallet
                e.deposit(a.ownerUuid, currencyType(a.currencyId), amount, "deposit overflow rollback", "ArlBank", "rollback-" + jId);
                try { repo.updateJournalStatus(jId, "COMPENSATED", "overflow"); } catch (Exception ignored) { }
                return BankResult.TRANSACTION_FAILED;
            }
            a.balance = newBal;
            a.lastTransactionAt = now();
            try { repo.updateAccount(a); invalidateAccountCache(a.ownerUuid); } catch (Exception ex) {
                // compensate wallet
                e.deposit(a.ownerUuid, currencyType(a.currencyId), amount, "deposit db fail rollback", "ArlBank", "rollback-" + jId);
                try { repo.updateJournalStatus(jId, "COMPENSATED", "db fail"); } catch (Exception ignored) { }
                return BankResult.DATABASE_ERROR;
            }

            // transaction record
            BankTransaction t = new BankTransaction();
            t.accountId = accountId;
            t.playerUuid = a.ownerUuid;
            t.type = TransactionType.DEPOSIT;
            t.currencyId = a.currencyId;
            t.amount = amount;
            t.fee = feeAmt;
            t.balanceBefore = before;
            t.balanceAfter = a.balance;
            t.status = TransactionStatus.SUCCESS.name();
            t.actor = actor == null ? "player" : actor.toString();
            t.reason = reason;
            t.sourcePlugin = sourcePlugin == null ? "ArlBank" : sourcePlugin;
            t.sourceServer = serverId;
            t.referenceId = idempotencyKey;
            try { repo.addTransaction(t); } catch (Exception ignored) { }

            try { repo.updateJournalStatus(jId, "SUCCESS", null); } catch (Exception ignored) { }

            if (network != null) network.publishBalanceChanged(a.ownerUuid, a.currencyId);
            return BankResult.SUCCESS;
        }
    }

    public BankResult withdraw(String accountId, long amount, UUID actor, String idempotencyKey, String sourcePlugin, String reason) {
        if (amount <= 0) return BankResult.INVALID_AMOUNT;
        BankAccount a = getAccount(accountId);
        if (a == null) return BankResult.ACCOUNT_NOT_FOUND;
        if (a.status != AccountStatus.ACTIVE) return BankResult.ACCOUNT_FROZEN;
        if (amount < config.minWithdraw || amount > config.maxWithdraw) return BankResult.LIMIT_EXCEEDED;

        EconomyService e = econ();

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            try {
                JournalEntry existing = repo.getJournal(idempotencyKey);
                if (existing != null) return BankResult.DUPLICATE_TRANSACTION;
            } catch (Exception ignored) { }
        }

        Object l = lock(accountId);
        synchronized (l) {
            long feeAmt = fee(amount, config.withdrawFee, config.withdrawFeeEnabled);
            long total = amount + feeAmt;
            if (a.balance < total) return BankResult.INSUFFICIENT_FUNDS;

            String jId = "J-" + System.nanoTime();
            JournalEntry j = new JournalEntry();
            j.journalId = jId;
            j.idempotencyKey = idempotencyKey;
            j.operationType = "WITHDRAW";
            j.sourceAccount = accountId;
            j.amount = amount;
            j.status = "PENDING";
            j.createdAt = now();
            j.updatedAt = now();
            try { repo.insertJournal(j); } catch (Exception ex) {
                if (idempotencyKey != null) {
                    try { if (repo.getJournal(idempotencyKey) != null) return BankResult.DUPLICATE_TRANSACTION; } catch (Exception ignored) { }
                }
                return BankResult.DATABASE_ERROR;
            }

            long before = a.balance;
            a.balance -= total;
            a.lastTransactionAt = now();
            try { repo.updateAccount(a); invalidateAccountCache(a.ownerUuid); } catch (Exception ex) {
                try { repo.updateJournalStatus(jId, "FAILED", "db fail"); } catch (Exception ignored) { }
                return BankResult.DATABASE_ERROR;
            }

            if (e != null) {
                TransactionResult wr = e.deposit(a.ownerUuid, currencyType(a.currencyId), amount, reason == null ? "Bank withdraw" : reason, sourcePlugin == null ? "ArlBank" : sourcePlugin, idempotencyKey == null ? jId : idempotencyKey);
                if (wr == null || wr.status != TransactionResult.Status.SUCCESS) {
                    // compensate bank
                    a.balance = before;
                    try { repo.updateAccount(a); } catch (Exception ignored) { }
                    try { repo.updateJournalStatus(jId, "COMPENSATED", "wallet deposit failed"); } catch (Exception ignored) { }
                    return BankResult.TRANSACTION_FAILED;
                }
            }

            BankTransaction t = new BankTransaction();
            t.accountId = accountId;
            t.playerUuid = a.ownerUuid;
            t.type = TransactionType.WITHDRAW;
            t.currencyId = a.currencyId;
            t.amount = amount;
            t.fee = feeAmt;
            t.balanceBefore = before;
            t.balanceAfter = a.balance;
            t.status = TransactionStatus.SUCCESS.name();
            t.actor = actor == null ? "player" : actor.toString();
            t.reason = reason;
            t.sourcePlugin = sourcePlugin == null ? "ArlBank" : sourcePlugin;
            t.sourceServer = serverId;
            t.referenceId = idempotencyKey;
            try { repo.addTransaction(t); } catch (Exception ignored) { }

            try { repo.updateJournalStatus(jId, "SUCCESS", null); } catch (Exception ignored) { }
            if (network != null) network.publishBalanceChanged(a.ownerUuid, a.currencyId);
            return BankResult.SUCCESS;
        }
    }

    // ---------- transfer ----------

    public BankResult transfer(String sourceAccountId, String targetAccountIdOrNumber, long amount, UUID actor, String idempotencyKey, String sourcePlugin, String reason) {
        if (amount <= 0) return BankResult.INVALID_AMOUNT;
        BankAccount src = getAccount(sourceAccountId);
        if (src == null) return BankResult.ACCOUNT_NOT_FOUND;
        BankAccount tgt = getAccount(targetAccountIdOrNumber);
        if (tgt == null) tgt = getAccountByNumber(targetAccountIdOrNumber);
        if (tgt == null) return BankResult.ACCOUNT_NOT_FOUND;
        if (src.accountId.equals(tgt.accountId)) return BankResult.SAME_ACCOUNT;
        if (src.status != AccountStatus.ACTIVE || tgt.status != AccountStatus.ACTIVE) return BankResult.ACCOUNT_FROZEN;
        if (!src.currencyId.equals(tgt.currencyId)) return BankResult.CURRENCY_MISMATCH;
        if (amount < config.minTransfer || amount > config.maxTransfer) return BankResult.LIMIT_EXCEEDED;

        // cooldown
        if (config.transactionCooldown > 0) {
            long now = now();
            Long last = transferCooldown.get(src.ownerUuid);
            if (last != null && now - last < config.transactionCooldown * 1000L) return BankResult.LIMIT_EXCEEDED;
        }

        // limit check
        if (checkLimit(src.accountId, amount) != BankResult.SUCCESS) return BankResult.LIMIT_EXCEEDED;

        long feeAmt = fee(amount, config.transferFee, config.transferFeeEnabled);
        long total = amount + feeAmt;
        if (src.balance < total) return BankResult.INSUFFICIENT_FUNDS;

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            try {
                JournalEntry existing = repo.getJournal(idempotencyKey);
                if (existing != null) return BankResult.DUPLICATE_TRANSACTION;
            } catch (Exception ignored) { }
        }

        String first = src.accountId.compareTo(tgt.accountId) <= 0 ? src.accountId : tgt.accountId;
        String second = first.equals(src.accountId) ? tgt.accountId : src.accountId;
        Object l1 = lock(first);
        Object l2 = lock(second);
        synchronized (l1) {
            synchronized (l2) {
                // re-read
                src = getAccount(src.accountId);
                tgt = getAccount(tgt.accountId);
                if (src == null || tgt == null) return BankResult.ACCOUNT_NOT_FOUND;
                if (src.balance < total) return BankResult.INSUFFICIENT_FUNDS;

                String jId = "J-" + System.nanoTime();
                JournalEntry j = new JournalEntry();
                j.journalId = jId;
                j.idempotencyKey = idempotencyKey;
                j.operationType = "TRANSFER";
                j.sourceAccount = src.accountId;
                j.targetAccount = tgt.accountId;
                j.amount = amount;
                j.status = "PENDING";
                j.createdAt = now();
                j.updatedAt = now();
                try { repo.insertJournal(j); } catch (Exception ex) {
                    if (idempotencyKey != null) {
                        try { if (repo.getJournal(idempotencyKey) != null) return BankResult.DUPLICATE_TRANSACTION; } catch (Exception ignored) { }
                    }
                    return BankResult.DATABASE_ERROR;
                }

                long srcBefore = src.balance;
                long tgtBefore = tgt.balance;
                src.balance -= total;
                tgt.balance += amount;
                src.lastTransactionAt = now();
                tgt.lastTransactionAt = now();
                try {
                    repo.updateAccount(src);
                    repo.updateAccount(tgt);
                    invalidateAccountCache(src.ownerUuid);
                    invalidateAccountCache(tgt.ownerUuid);
                } catch (Exception ex) {
                    // compensate
                    src.balance = srcBefore;
                    tgt.balance = tgtBefore;
                    try { repo.updateAccount(src); repo.updateAccount(tgt); } catch (Exception ignored) { }
                    try { repo.updateJournalStatus(jId, "COMPENSATED", "db fail"); } catch (Exception ignored) { }
                    return BankResult.DATABASE_ERROR;
                }

                // transactions: TRANSFER_OUT and TRANSFER_IN with same reference
                String ref = idempotencyKey == null ? jId : idempotencyKey;
                BankTransaction outTx = new BankTransaction();
                outTx.accountId = src.accountId;
                outTx.playerUuid = src.ownerUuid;
                outTx.type = TransactionType.TRANSFER_OUT;
                outTx.currencyId = src.currencyId;
                outTx.amount = amount;
                outTx.fee = feeAmt;
                outTx.balanceBefore = srcBefore;
                outTx.balanceAfter = src.balance;
                outTx.status = TransactionStatus.SUCCESS.name();
                outTx.actor = actor == null ? "player" : actor.toString();
                outTx.reason = reason;
                outTx.sourcePlugin = sourcePlugin == null ? "ArlBank" : sourcePlugin;
                outTx.sourceServer = serverId;
                outTx.referenceId = ref;
                BankTransaction inTx = new BankTransaction();
                inTx.transactionId = UUID.randomUUID().toString();
                inTx.accountId = tgt.accountId;
                inTx.playerUuid = tgt.ownerUuid;
                inTx.type = TransactionType.TRANSFER_IN;
                inTx.currencyId = tgt.currencyId;
                inTx.amount = amount;
                inTx.fee = 0;
                inTx.balanceBefore = tgtBefore;
                inTx.balanceAfter = tgt.balance;
                inTx.status = TransactionStatus.SUCCESS.name();
                inTx.actor = actor == null ? "player" : actor.toString();
                inTx.reason = reason;
                inTx.sourcePlugin = sourcePlugin == null ? "ArlBank" : sourcePlugin;
                inTx.sourceServer = serverId;
                inTx.referenceId = ref;
                try { repo.addTransaction(outTx); repo.addTransaction(inTx); } catch (Exception ignored) { }

                try { repo.updateJournalStatus(jId, "SUCCESS", null); } catch (Exception ignored) { }

                // update limits
                try {
                    long day = periodStartDay();
                    long periodStart = day;
                    long curAmt = repo.getDailyAmount(src.accountId, "TRANSFER", periodStart);
                    int curCnt = repo.getDailyCount(src.accountId, "TRANSFER", periodStart);
                    repo.upsertLimit(src.accountId, "TRANSFER", periodStart, curAmt + amount, curCnt + 1);
                } catch (Exception ignored) { }

                if (config.transactionCooldown > 0) transferCooldown.put(src.ownerUuid, now());

                if (network != null) {
                    network.publishBalanceChanged(src.ownerUuid, src.currencyId);
                    network.publishBalanceChanged(tgt.ownerUuid, tgt.currencyId);
                }
                return BankResult.SUCCESS;
            }
        }
    }

    // ---------- savings ----------

    public BankAccount createSavingsAccount(UUID owner, String currencyId, String name, String targetAmount) {
        BankAccount a = createAccount(owner, AccountType.SAVINGS, currencyId, name);
        if (a != null) {
            a.targetAmount = targetAmount;
            try { repo.updateAccount(a); } catch (Exception ignored) { }
        }
        return a;
    }

    public BankResult setSavingsTarget(String accountId, UUID requester, String target) {
        BankAccount a = getAccount(accountId);
        if (a == null) return BankResult.ACCOUNT_NOT_FOUND;
        if (!a.ownerUuid.equals(requester)) return BankResult.OWNERSHIP_VIOLATION;
        if (a.accountType != AccountType.SAVINGS) return BankResult.NOT_ALLOWED;
        a.targetAmount = target;
        try { repo.updateAccount(a); } catch (Exception e) { return BankResult.DATABASE_ERROR; }
        return BankResult.SUCCESS;
    }

    // ---------- interest ----------

    public BankResult applyInterest(String accountId, String actor) {
        BankAccount a = getAccount(accountId);
        if (a == null) return BankResult.ACCOUNT_NOT_FOUND;
        if (a.accountType != AccountType.SAVINGS) return BankResult.NOT_ALLOWED;
        if (a.status != AccountStatus.ACTIVE) return BankResult.ACCOUNT_FROZEN;
        if (!config.interestEnabled && !config.savingsInterestEnabled) return BankResult.NOT_ALLOWED;
        if (a.balance < config.interestMinBalance) return BankResult.NOT_ALLOWED;

        String periodId = LocalDate.now().toString();
        try {
            if (repo.interestExists(accountId, periodId)) return BankResult.DUPLICATE_TRANSACTION;
        } catch (Exception e) { return BankResult.DATABASE_ERROR; }

        double rate = config.interestRate;
        long cap = config.interestMax;
        long interest = BigDecimal.valueOf(a.balance).multiply(BigDecimal.valueOf(rate)).setScale(0, RoundingMode.DOWN).longValue();
        if (interest > cap) interest = cap;
        if (interest < 0) interest = 0;
        if (interest == 0) return BankResult.SUCCESS;

        Object l = lock(accountId);
        synchronized (l) {
            try {
                if (repo.interestExists(accountId, periodId)) return BankResult.DUPLICATE_TRANSACTION;
            } catch (Exception e) { return BankResult.DATABASE_ERROR; }

            long before = a.balance;
            a.balance += interest;
            a.lastTransactionAt = now();
            try { repo.updateAccount(a); invalidateAccountCache(a.ownerUuid); } catch (Exception e) { return BankResult.DATABASE_ERROR; }

            InterestRecord ir = new InterestRecord();
            ir.interestId = "I-" + System.nanoTime();
            ir.accountId = accountId;
            ir.periodId = periodId;
            ir.rate = BigDecimal.valueOf(rate);
            ir.amount = interest;
            ir.createdAt = now();
            try { repo.addInterest(ir); } catch (Exception ignored) { }

            BankTransaction t = new BankTransaction();
            t.accountId = accountId;
            t.playerUuid = a.ownerUuid;
            t.type = TransactionType.INTEREST;
            t.currencyId = a.currencyId;
            t.amount = interest;
            t.fee = 0;
            t.balanceBefore = before;
            t.balanceAfter = a.balance;
            t.status = TransactionStatus.SUCCESS.name();
            t.actor = actor == null ? "system" : actor;
            t.reason = "Interest " + periodId;
            t.sourcePlugin = "ArlBank";
            t.sourceServer = serverId;
            try { repo.addTransaction(t); } catch (Exception ignored) { }

            if (network != null) network.publishBalanceChanged(a.ownerUuid, a.currencyId);
            return BankResult.SUCCESS;
        }
    }

    public BankResult manualInterestPreview(String accountId) {
        BankAccount a = getAccount(accountId);
        if (a == null) return BankResult.ACCOUNT_NOT_FOUND;
        double rate = config.interestRate;
        long interest = BigDecimal.valueOf(a.balance).multiply(BigDecimal.valueOf(rate)).setScale(0, RoundingMode.DOWN).longValue();
        long cap = config.interestMax;
        if (interest > cap) interest = cap;
        CoreLog.info("Interest preview account=" + accountId + " balance=" + a.balance + " interest=" + interest);
        return BankResult.SUCCESS;
    }

    // ---------- admin ----------

    public BankResult adminAdjust(String accountId, long amount, String actor, String reason) {
        BankAccount a = getAccount(accountId);
        if (a == null) return BankResult.ACCOUNT_NOT_FOUND;
        long before = a.balance;
        a.balance += amount;
        if (a.balance < 0) a.balance = 0;
        a.lastTransactionAt = now();
        try { repo.updateAccount(a); invalidateAccountCache(a.ownerUuid); } catch (Exception e) { return BankResult.DATABASE_ERROR; }
        BankTransaction t = new BankTransaction();
        t.accountId = accountId;
        t.playerUuid = a.ownerUuid;
        t.type = TransactionType.ADMIN_ADJUSTMENT;
        t.currencyId = a.currencyId;
        t.amount = amount;
        t.fee = 0;
        t.balanceBefore = before;
        t.balanceAfter = a.balance;
        t.status = TransactionStatus.SUCCESS.name();
        t.actor = actor == null ? "admin" : actor;
        t.reason = reason;
        t.sourcePlugin = "ArlBank";
        t.sourceServer = serverId;
        try { repo.addTransaction(t); } catch (Exception ignored) { }
        if (network != null) network.publishBalanceChanged(a.ownerUuid, a.currencyId);
        return BankResult.SUCCESS;
    }

    public BankResult adminSetBalance(String accountId, long amount, String actor) {
        BankAccount a = getAccount(accountId);
        if (a == null) return BankResult.ACCOUNT_NOT_FOUND;
        long before = a.balance;
        a.balance = amount;
        a.lastTransactionAt = now();
        try { repo.updateAccount(a); invalidateAccountCache(a.ownerUuid); } catch (Exception e) { return BankResult.DATABASE_ERROR; }
        BankTransaction t = new BankTransaction();
        t.accountId = accountId;
        t.playerUuid = a.ownerUuid;
        t.type = TransactionType.ADMIN_SET;
        t.currencyId = a.currencyId;
        t.amount = amount;
        t.fee = 0;
        t.balanceBefore = before;
        t.balanceAfter = a.balance;
        t.status = TransactionStatus.SUCCESS.name();
        t.actor = actor == null ? "admin" : actor;
        t.sourcePlugin = "ArlBank";
        t.sourceServer = serverId;
        try { repo.addTransaction(t); } catch (Exception ignored) { }
        if (network != null) network.publishBalanceChanged(a.ownerUuid, a.currencyId);
        return BankResult.SUCCESS;
    }

    // ---------- history ----------

    public List<BankTransaction> history(String accountId, int limit) {
        try { return repo.history(accountId, limit); } catch (Exception e) { return List.of(); }
    }

    public List<BankTransaction> historyByPlayer(UUID player, int limit) {
        try { return repo.historyByPlayer(player, limit); } catch (Exception e) { return List.of(); }
    }

    public BankTransaction getTransaction(String id) {
        try { return repo.getTransaction(id); } catch (Exception e) { return null; }
    }

    public BankResult depositAll(UUID player) {
        List<BankAccount> accs = getPlayerAccounts(player);
        if (accs.isEmpty()) return BankResult.ACCOUNT_NOT_FOUND;
        BankAccount a = accs.get(0);
        com.arlcraft.economy.service.EconomyService e = econ();
        if (e == null) return BankResult.TRANSACTION_FAILED;
        long[] w = e.getBalance(player);
        if (w == null || w.length == 0 || w[0] <= 0) return BankResult.INSUFFICIENT_FUNDS;
        return deposit(a.accountId, w[0], player, null);
    }

    public BankResult withdrawAll(UUID player) {
        List<BankAccount> accs = getPlayerAccounts(player);
        if (accs.isEmpty()) return BankResult.ACCOUNT_NOT_FOUND;
        BankAccount a = accs.get(0);
        if (a.balance <= 0) return BankResult.INSUFFICIENT_FUNDS;
        return withdraw(a.accountId, a.balance, player, null);
    }

    // ---------- status ----------

    public List<BankAccount> getAllAccounts() {
        try { return repo.allAccounts(10000); } catch (Exception e) { return List.of(); }
    }

    public String getBankStatus() {
        return "ArlBank OK server=" + serverId + " interest=" + config.interestEnabled;
    }

    // ---------- BankAPI bridge ----------

    @Override
    public BankAccount createAccount(UUID owner, String type, String currency) {
        AccountType t = AccountType.fromString(type);
        return createAccount(owner, t, currency, null);
    }

    @Override
    public long getBankBalance(String accountId) {
        BankAccount a = getAccount(accountId);
        return a == null ? 0 : a.balance;
    }

    @Override
    public BankResult deposit(String accountId, long amount, UUID actor, String idempotencyKey) {
        return deposit(accountId, amount, actor, idempotencyKey, "API", null);
    }

    @Override
    public BankResult withdraw(String accountId, long amount, UUID actor, String idempotencyKey) {
        return withdraw(accountId, amount, actor, idempotencyKey, "API", null);
    }

    @Override
    public BankResult transfer(String sourceAccountId, String target, long amount, UUID actor, String idempotencyKey) {
        return transfer(sourceAccountId, target, amount, actor, idempotencyKey, "API", null);
    }

    @Override
    public List<BankTransaction> getTransactions(String accountId, int limit) {
        return history(accountId, limit);
    }

    @Override
    public List<BankAccount> getSavingsAccounts(UUID owner) {
        List<BankAccount> out = new ArrayList<>();
        for (BankAccount a : getPlayerAccounts(owner)) {
            if (a.accountType == AccountType.SAVINGS) out.add(a);
        }
        return out;
    }

    @Override
    public BankResult calculateInterest(String accountId) {
        return applyInterest(accountId, "API");
    }

    // ---------- currency helpers ----------

    private int currencyIndex(String currencyId) {
        // bank only supports MONEY mapping to economy index 0
        if ("MONEY".equalsIgnoreCase(currencyId)) return 0;
        if ("COIN".equalsIgnoreCase(currencyId)) return 1;
        if ("CREDIT".equalsIgnoreCase(currencyId)) return 2;
        return 0;
    }

    private CurrencyType currencyType(String currencyId) {
        if ("COIN".equalsIgnoreCase(currencyId)) return CurrencyType.COIN;
        if ("CREDIT".equalsIgnoreCase(currencyId)) return CurrencyType.CREDIT;
        return CurrencyType.MONEY;
    }

    // ---------- network remote handlers ----------

    public void applyRemoteBalanceChanged(UUID uuid, String currencyId) {
        // drop caches if any (none) - placeholder invalidation handled by placeholder cache
    }

    public void clearCaches() { }
}
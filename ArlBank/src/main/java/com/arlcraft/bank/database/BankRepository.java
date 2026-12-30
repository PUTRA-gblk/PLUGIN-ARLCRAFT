package com.arlcraft.bank.database;

import com.arlcraft.bank.model.AccountStatus;
import com.arlcraft.bank.model.AccountType;
import com.arlcraft.bank.model.BankAccount;
import com.arlcraft.bank.model.BankTransaction;
import com.arlcraft.bank.model.InterestRecord;
import com.arlcraft.bank.model.JournalEntry;
import com.arlcraft.bank.model.TransactionStatus;
import com.arlcraft.bank.model.TransactionType;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class BankRepository {
    private final ConnectionProvider db;

    public BankRepository(ConnectionProvider db) { this.db = db; }

    // ---------- accounts ----------
    public void insertAccount(BankAccount a) throws SQLException {
        String sql = "INSERT INTO arl_bank_accounts (account_id,account_number,owner_uuid,account_name,account_type,currency_id,status,created_at,updated_at,last_transaction_at,target_amount,period_end) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, a.accountId);
            ps.setString(2, a.accountNumber);
            ps.setString(3, a.ownerUuid.toString());
            ps.setString(4, a.accountName);
            ps.setString(5, a.accountType.name());
            ps.setString(6, a.currencyId);
            ps.setString(7, a.status.name());
            ps.setLong(8, a.createdAt);
            ps.setLong(9, a.updatedAt);
            if (a.lastTransactionAt > 0) ps.setLong(10, a.lastTransactionAt); else ps.setNull(10, Types.BIGINT);
            ps.setString(11, a.targetAmount);
            if (a.periodEnd > 0) ps.setLong(12, a.periodEnd); else ps.setNull(12, Types.BIGINT);
            ps.executeUpdate();
        }
        // balance row
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO arl_bank_balances (account_id,balance,updated_at) VALUES (?,?,?)")) {
            ps.setString(1, a.accountId);
            ps.setLong(2, a.balance);
            ps.setLong(3, a.updatedAt);
            ps.executeUpdate();
        }
    }

    public BankAccount getAccount(String accountId) throws SQLException {
        String sql = "SELECT a.account_id,a.account_number,a.owner_uuid,a.account_name,a.account_type,a.currency_id,a.status,a.created_at,a.updated_at,a.last_transaction_at,a.target_amount,a.period_end,b.balance " +
                "FROM arl_bank_accounts a LEFT JOIN arl_bank_balances b ON a.account_id=b.account_id WHERE a.account_id=?";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, accountId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return mapAccount(rs);
            }
        }
        return null;
    }

    public BankAccount getAccountByNumber(String number) throws SQLException {
        String sql = "SELECT a.account_id,a.account_number,a.owner_uuid,a.account_name,a.account_type,a.currency_id,a.status,a.created_at,a.updated_at,a.last_transaction_at,a.target_amount,a.period_end,b.balance " +
                "FROM arl_bank_accounts a LEFT JOIN arl_bank_balances b ON a.account_id=b.account_id WHERE a.account_number=?";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, number);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return mapAccount(rs);
            }
        }
        return null;
    }

    public List<BankAccount> getAccountsByOwner(UUID owner) throws SQLException {
        List<BankAccount> out = new ArrayList<>();
        String sql = "SELECT a.account_id,a.account_number,a.owner_uuid,a.account_name,a.account_type,a.currency_id,a.status,a.created_at,a.updated_at,a.last_transaction_at,a.target_amount,a.period_end,b.balance " +
                "FROM arl_bank_accounts a LEFT JOIN arl_bank_balances b ON a.account_id=b.account_id WHERE a.owner_uuid=? ORDER BY a.created_at";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, owner.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(mapAccount(rs));
            }
        }
        return out;
    }

    private BankAccount mapAccount(ResultSet rs) throws SQLException {
        BankAccount a = new BankAccount(rs.getString(1));
        a.accountNumber = rs.getString(2);
        a.ownerUuid = UUID.fromString(rs.getString(3));
        a.accountName = rs.getString(4);
        a.accountType = AccountType.fromString(rs.getString(5));
        a.currencyId = rs.getString(6);
        a.status = AccountStatus.fromString(rs.getString(7));
        a.createdAt = rs.getLong(8);
        a.updatedAt = rs.getLong(9);
        a.lastTransactionAt = rs.getLong(10);
        a.targetAmount = rs.getString(11);
        a.periodEnd = rs.getLong(12);
        a.balance = rs.getLong(13);
        return a;
    }

    public void updateAccount(BankAccount a) throws SQLException {
        a.updatedAt = System.currentTimeMillis();
        String sql = "UPDATE arl_bank_accounts SET account_name=?,account_type=?,currency_id=?,status=?,updated_at=?,last_transaction_at=?,target_amount=?,period_end=? WHERE account_id=?";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, a.accountName);
            ps.setString(2, a.accountType.name());
            ps.setString(3, a.currencyId);
            ps.setString(4, a.status.name());
            ps.setLong(5, a.updatedAt);
            if (a.lastTransactionAt > 0) ps.setLong(6, a.lastTransactionAt); else ps.setNull(6, Types.BIGINT);
            ps.setString(7, a.targetAmount);
            if (a.periodEnd > 0) ps.setLong(8, a.periodEnd); else ps.setNull(8, Types.BIGINT);
            ps.setString(9, a.accountId);
            ps.executeUpdate();
        }
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "UPDATE arl_bank_balances SET balance=?,updated_at=? WHERE account_id=?")) {
            ps.setLong(1, a.balance);
            ps.setLong(2, a.updatedAt);
            ps.setString(3, a.accountId);
            ps.executeUpdate();
        }
    }

    public void updateBalance(String accountId, long balance) throws SQLException {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "UPDATE arl_bank_balances SET balance=?,updated_at=? WHERE account_id=?")) {
            ps.setLong(1, balance);
            ps.setLong(2, System.currentTimeMillis());
            ps.setString(3, accountId);
            ps.executeUpdate();
        }
    }

    public long getBalance(String accountId) throws SQLException {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "SELECT balance FROM arl_bank_balances WHERE account_id=?")) {
            ps.setString(1, accountId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getLong(1);
            }
        }
        return 0;
    }

    public boolean accountNumberExists(String number) throws SQLException {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "SELECT 1 FROM arl_bank_accounts WHERE account_number=?")) {
            ps.setString(1, number);
            try (ResultSet rs = ps.executeQuery()) { return rs.next(); }
        }
    }

    // ---------- transactions ----------
    public void addTransaction(BankTransaction t) throws SQLException {
        String sql = "INSERT INTO arl_bank_transactions (transaction_id,reference_id,account_id,player_uuid,transaction_type,currency_id,amount,fee,balance_before,balance_after,status,actor,reason,source_plugin,source_server,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, t.transactionId);
            if (t.referenceId != null) ps.setString(2, t.referenceId); else ps.setNull(2, Types.VARCHAR);
            ps.setString(3, t.accountId);
            ps.setString(4, t.playerUuid.toString());
            ps.setString(5, t.type.name());
            ps.setString(6, t.currencyId);
            ps.setLong(7, t.amount);
            ps.setLong(8, t.fee);
            ps.setLong(9, t.balanceBefore);
            ps.setLong(10, t.balanceAfter);
            ps.setString(11, t.status);
            ps.setString(12, t.actor);
            ps.setString(13, t.reason);
            ps.setString(14, t.sourcePlugin);
            ps.setString(15, t.sourceServer);
            ps.setLong(16, t.createdAt);
            ps.executeUpdate();
        }
    }

    public boolean transactionExists(String id) throws SQLException {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "SELECT 1 FROM arl_bank_transactions WHERE transaction_id=?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) { return rs.next(); }
        }
    }

    public List<BankTransaction> history(String accountId, int limit) throws SQLException {
        List<BankTransaction> out = new ArrayList<>();
        String sql = "SELECT transaction_id,reference_id,account_id,player_uuid,transaction_type,currency_id,amount,fee,balance_before,balance_after,status,actor,reason,source_plugin,source_server,created_at FROM arl_bank_transactions WHERE account_id=? ORDER BY created_at DESC LIMIT ?";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, accountId);
            ps.setInt(2, Math.max(1, Math.min(limit, 500)));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(mapTx(rs));
            }
        }
        return out;
    }

    public List<BankTransaction> historyByPlayer(UUID player, int limit) throws SQLException {
        List<BankTransaction> out = new ArrayList<>();
        String sql = "SELECT transaction_id,reference_id,account_id,player_uuid,transaction_type,currency_id,amount,fee,balance_before,balance_after,status,actor,reason,source_plugin,source_server,created_at FROM arl_bank_transactions WHERE player_uuid=? ORDER BY created_at DESC LIMIT ?";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, player.toString());
            ps.setInt(2, Math.max(1, Math.min(limit, 500)));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(mapTx(rs));
            }
        }
        return out;
    }

    private BankTransaction mapTx(ResultSet rs) throws SQLException {
        BankTransaction t = new BankTransaction(rs.getString(1));
        t.referenceId = rs.getString(2);
        t.accountId = rs.getString(3);
        t.playerUuid = UUID.fromString(rs.getString(4));
        t.type = TransactionType.fromString(rs.getString(5));
        t.currencyId = rs.getString(6);
        t.amount = rs.getLong(7);
        t.fee = rs.getLong(8);
        t.balanceBefore = rs.getLong(9);
        t.balanceAfter = rs.getLong(10);
        t.status = rs.getString(11);
        t.actor = rs.getString(12);
        t.reason = rs.getString(13);
        t.sourcePlugin = rs.getString(14);
        t.sourceServer = rs.getString(15);
        t.createdAt = rs.getLong(16);
        return t;
    }

    public BankTransaction getTransaction(String id) throws SQLException {
        String sql = "SELECT transaction_id,reference_id,account_id,player_uuid,transaction_type,currency_id,amount,fee,balance_before,balance_after,status,actor,reason,source_plugin,source_server,created_at FROM arl_bank_transactions WHERE transaction_id=?";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return mapTx(rs);
            }
        }
        return null;
    }

    public void insertJournal(JournalEntry j) throws SQLException {
        String sql = "INSERT INTO arl_bank_journal (journal_id,idempotency_key,operation_type,source_account,target_account,amount,status,recovery_data,created_at,updated_at) VALUES (?,?,?,?,?,?,?,?,?,?)";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, j.journalId);
            if (j.idempotencyKey != null) ps.setString(2, j.idempotencyKey); else ps.setNull(2, Types.VARCHAR);
            ps.setString(3, j.operationType);
            ps.setString(4, j.sourceAccount);
            ps.setString(5, j.targetAccount);
            ps.setLong(6, j.amount);
            ps.setString(7, j.status);
            ps.setString(8, j.recoveryData);
            ps.setLong(9, j.createdAt);
            ps.setLong(10, j.updatedAt);
            ps.executeUpdate();
        }
    }

    public JournalEntry getJournal(String idempotencyKey) throws SQLException {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "SELECT journal_id,idempotency_key,operation_type,source_account,target_account,amount,status,recovery_data,created_at,updated_at FROM arl_bank_journal WHERE idempotency_key=?")) {
            ps.setString(1, idempotencyKey);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return mapJournal(rs);
            }
        }
        return null;
    }

    public void updateJournalStatus(String journalId, String status, String recoveryData) throws SQLException {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "UPDATE arl_bank_journal SET status=?,recovery_data=?,updated_at=? WHERE journal_id=?")) {
            ps.setString(1, status);
            ps.setString(2, recoveryData);
            ps.setLong(3, System.currentTimeMillis());
            ps.setString(4, journalId);
            ps.executeUpdate();
        }
    }

    private JournalEntry mapJournal(ResultSet rs) throws SQLException {
        JournalEntry j = new JournalEntry();
        j.journalId = rs.getString(1);
        j.idempotencyKey = rs.getString(2);
        j.operationType = rs.getString(3);
        j.sourceAccount = rs.getString(4);
        j.targetAccount = rs.getString(5);
        j.amount = rs.getLong(6);
        j.status = rs.getString(7);
        j.recoveryData = rs.getString(8);
        j.createdAt = rs.getLong(9);
        j.updatedAt = rs.getLong(10);
        return j;
    }

    // ---------- interest ----------
    public void addInterest(InterestRecord r) throws SQLException {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO arl_bank_interest_history (interest_id,account_id,period_id,rate,amount,created_at) VALUES (?,?,?,?,?,?)")) {
            ps.setString(1, r.interestId);
            ps.setString(2, r.accountId);
            ps.setString(3, r.periodId);
            ps.setString(4, r.rate.toPlainString());
            ps.setLong(5, r.amount);
            ps.setLong(6, r.createdAt);
            ps.executeUpdate();
        }
    }

    public boolean interestExists(String accountId, String periodId) throws SQLException {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "SELECT 1 FROM arl_bank_interest_history WHERE account_id=? AND period_id=?")) {
            ps.setString(1, accountId);
            ps.setString(2, periodId);
            try (ResultSet rs = ps.executeQuery()) { return rs.next(); }
        }
    }

    // ---------- limits ----------
    public long getDailyAmount(String accountId, String limitType, long periodStart) throws SQLException {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "SELECT current_amount FROM arl_bank_limits WHERE account_id=? AND limit_type=? AND period_start=?")) {
            ps.setString(1, accountId);
            ps.setString(2, limitType);
            ps.setLong(3, periodStart);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getLong(1);
            }
        }
        return 0;
    }

    public int getDailyCount(String accountId, String limitType, long periodStart) throws SQLException {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "SELECT current_count FROM arl_bank_limits WHERE account_id=? AND limit_type=? AND period_start=?")) {
            ps.setString(1, accountId);
            ps.setString(2, limitType);
            ps.setLong(3, periodStart);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        }
        return 0;
    }

    public void upsertLimit(String accountId, String limitType, long periodStart, long amount, int count) throws SQLException {
        // try update first
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "UPDATE arl_bank_limits SET current_amount=?,current_count=?,updated_at=? WHERE account_id=? AND limit_type=? AND period_start=?")) {
            ps.setLong(1, amount);
            ps.setInt(2, count);
            ps.setLong(3, System.currentTimeMillis());
            ps.setString(4, accountId);
            ps.setString(5, limitType);
            ps.setLong(6, periodStart);
            int u = ps.executeUpdate();
            if (u > 0) return;
        }
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO arl_bank_limits (account_id,limit_type,current_amount,current_count,period_start,updated_at) VALUES (?,?,?,?,?,?)")) {
            ps.setString(1, accountId);
            ps.setString(2, limitType);
            ps.setLong(3, amount);
            ps.setInt(4, count);
            ps.setLong(5, periodStart);
            ps.setLong(6, System.currentTimeMillis());
            ps.executeUpdate();
        }
    }

    public List<BankAccount> allAccounts(int limit) throws SQLException {
        List<BankAccount> out = new ArrayList<>();
        String sql = "SELECT a.account_id,a.account_number,a.owner_uuid,a.account_name,a.account_type,a.currency_id,a.status,a.created_at,a.updated_at,a.last_transaction_at,a.target_amount,a.period_end,b.balance " +
                "FROM arl_bank_accounts a LEFT JOIN arl_bank_balances b ON a.account_id=b.account_id ORDER BY a.created_at LIMIT ?";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, Math.max(1, Math.min(limit, 1000)));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(mapAccount(rs));
            }
        }
        return out;
    }
}
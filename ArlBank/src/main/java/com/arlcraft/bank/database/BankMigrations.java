package com.arlcraft.bank.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class BankMigrations {
    private final ConnectionProvider db;
    private final List<String> log = new ArrayList<>();

    public BankMigrations(ConnectionProvider db) { this.db = db; }

    public List<String> getLog() { return List.copyOf(log); }

    public int migrate() throws SQLException {
        ensureVersionTable();
        int applied = 0;
        if (!isApplied(1)) {
            Connection c = null;
            try {
                c = db.getConnection();
                c.setAutoCommit(false);
                for (String sql : statements()) {
                    try (Statement s = c.createStatement()) { s.execute(sql); }
                }
                try (var ps = c.prepareStatement("INSERT INTO arlbank_schema_migrations (version,name,applied_at) VALUES (?,?,?)")) {
                    ps.setInt(1, 1); ps.setString(2, "bank schema"); ps.setLong(3, System.currentTimeMillis()); ps.executeUpdate();
                }
                c.commit();
                applied++;
                log.add("Migration 1 applied");
            } catch (Exception e) {
                if (c != null) try { c.rollback(); } catch (SQLException ignored) { }
                throw new SQLException("Migration 1 failed: " + e.getMessage(), e);
            } finally {
                if (c != null) { try { c.setAutoCommit(true); } catch (SQLException ignored) { } try { c.close(); } catch (SQLException ignored) { } }
            }
        }
        return applied;
    }

    private void ensureVersionTable() throws SQLException {
        try (Connection c = db.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS arlbank_schema_migrations (version INT PRIMARY KEY, name VARCHAR(64), applied_at BIGINT NOT NULL)");
        }
    }

    private boolean isApplied(int v) throws SQLException {
        try (Connection c = db.getConnection(); var ps = c.prepareStatement("SELECT 1 FROM arlbank_schema_migrations WHERE version=?")) {
            ps.setInt(1, v);
            try (var rs = ps.executeQuery()) { return rs.next(); }
        }
    }

    private List<String> statements() {
        List<String> s = new ArrayList<>();
        s.add("CREATE TABLE IF NOT EXISTS arl_bank_accounts (" +
                "account_id VARCHAR(64) PRIMARY KEY," +
                "account_number VARCHAR(64) NOT NULL UNIQUE," +
                "owner_uuid VARCHAR(36) NOT NULL," +
                "account_name VARCHAR(128)," +
                "account_type VARCHAR(16) NOT NULL DEFAULT 'PERSONAL'," +
                "currency_id VARCHAR(32) NOT NULL DEFAULT 'MONEY'," +
                "status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE'," +
                "created_at BIGINT NOT NULL," +
                "updated_at BIGINT NOT NULL," +
                "last_transaction_at BIGINT," +
                "target_amount VARCHAR(64)," +
                "period_end BIGINT)");
        s.add("CREATE TABLE IF NOT EXISTS arl_bank_balances (" +
                "account_id VARCHAR(64) PRIMARY KEY," +
                "balance BIGINT NOT NULL DEFAULT 0," +
                "updated_at BIGINT NOT NULL)");
        s.add("CREATE TABLE IF NOT EXISTS arl_bank_transactions (" +
                "transaction_id VARCHAR(64) PRIMARY KEY," +
                "reference_id VARCHAR(64)," +
                "account_id VARCHAR(64) NOT NULL," +
                "player_uuid VARCHAR(36) NOT NULL," +
                "transaction_type VARCHAR(32) NOT NULL," +
                "currency_id VARCHAR(32) NOT NULL," +
                "amount BIGINT NOT NULL," +
                "fee BIGINT NOT NULL DEFAULT 0," +
                "balance_before BIGINT NOT NULL," +
                "balance_after BIGINT NOT NULL," +
                "status VARCHAR(16) NOT NULL," +
                "actor VARCHAR(64)," +
                "reason VARCHAR(512)," +
                "source_plugin VARCHAR(64)," +
                "source_server VARCHAR(64)," +
                "created_at BIGINT NOT NULL)");
        s.add("CREATE TABLE IF NOT EXISTS arl_bank_journal (" +
                "journal_id VARCHAR(64) PRIMARY KEY," +
                "idempotency_key VARCHAR(128) UNIQUE," +
                "operation_type VARCHAR(32) NOT NULL," +
                "source_account VARCHAR(64)," +
                "target_account VARCHAR(64)," +
                "amount BIGINT NOT NULL," +
                "status VARCHAR(16) NOT NULL," +
                "recovery_data VARCHAR(4000)," +
                "created_at BIGINT NOT NULL," +
                "updated_at BIGINT NOT NULL)");
        s.add("CREATE TABLE IF NOT EXISTS arl_bank_interest_history (" +
                "interest_id VARCHAR(64) PRIMARY KEY," +
                "account_id VARCHAR(64) NOT NULL," +
                "period_id VARCHAR(32) NOT NULL," +
                "rate VARCHAR(32) NOT NULL," +
                "amount BIGINT NOT NULL," +
                "created_at BIGINT NOT NULL)");
        s.add("CREATE TABLE IF NOT EXISTS arl_bank_limits (" +
                "account_id VARCHAR(64) NOT NULL," +
                "limit_type VARCHAR(32) NOT NULL," +
                "current_amount BIGINT NOT NULL DEFAULT 0," +
                "current_count INT NOT NULL DEFAULT 0," +
                "period_start BIGINT NOT NULL," +
                "updated_at BIGINT NOT NULL," +
                "PRIMARY KEY (account_id, limit_type, period_start))");
        s.add("CREATE INDEX IF NOT EXISTS idx_bank_acct_owner ON arl_bank_accounts(owner_uuid)");
        s.add("CREATE INDEX IF NOT EXISTS idx_bank_acct_number ON arl_bank_accounts(account_number)");
        s.add("CREATE INDEX IF NOT EXISTS idx_bank_tx_account ON arl_bank_transactions(account_id, created_at)");
        s.add("CREATE INDEX IF NOT EXISTS idx_bank_tx_player ON arl_bank_transactions(player_uuid, created_at)");
        s.add("CREATE INDEX IF NOT EXISTS idx_bank_journal_idem ON arl_bank_journal(idempotency_key)");
        s.add("CREATE INDEX IF NOT EXISTS idx_bank_interest_acct ON arl_bank_interest_history(account_id, created_at)");
        return s;
    }
}
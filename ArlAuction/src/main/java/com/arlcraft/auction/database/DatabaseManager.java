package com.arlcraft.auction.database;

import com.arlcraft.core.api.ArlCoreProvider;
import com.arlcraft.core.api.ArlDatabaseAPI;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public class DatabaseManager {
    private final com.arlcraft.auction.config.ConfigManager config;
    private HikariDataSource fallback;
    private ArlDatabaseAPI arlDb;

    public DatabaseManager(com.arlcraft.auction.config.ConfigManager config) {
        this.config = config;
        this.arlDb = ArlCoreProvider.database();
        if (arlDb == null || !arlDb.isReady()) {
            initFallback();
        }
        createSchema();
    }

    private void initFallback() {
        HikariConfig cfg = new HikariConfig();
        String url = config.getDatabase().getString("database.fallback-url", "jdbc:sqlite:plugins/ArlAuction/arlAuction.db");
        cfg.setJdbcUrl(url);
        if (url.startsWith("jdbc:sqlite")) cfg.setDriverClassName("org.sqlite.JDBC");
        cfg.setMaximumPoolSize(5);
        cfg.setPoolName("ArlAuctionPool");
        fallback = new HikariDataSource(cfg);
    }

    public Connection getConnection() throws SQLException {
        if (arlDb != null && arlDb.isReady()) {
            try { return arlDb.getConnection(); } catch (Exception e) { /* fallback */ }
        }
        if (fallback == null) initFallback();
        return fallback.getConnection();
    }

    public void createSchema() {
        String[] sqls = new String[] {
            "CREATE TABLE IF NOT EXISTS auction_listings (listing_id TEXT PRIMARY KEY, seller_uuid TEXT NOT NULL, item_data TEXT NOT NULL, item_hash TEXT, quantity INTEGER NOT NULL, price INTEGER NOT NULL, currency TEXT NOT NULL, category TEXT, status TEXT NOT NULL, created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL, server_id TEXT, version INTEGER NOT NULL DEFAULT 1, buyout_price INTEGER NOT NULL DEFAULT 0, highest_bidder TEXT, minimum_increment INTEGER NOT NULL DEFAULT 1)",
            "CREATE INDEX IF NOT EXISTS idx_listings_status ON auction_listings(status)",
            "CREATE INDEX IF NOT EXISTS idx_listings_seller ON auction_listings(seller_uuid)",
            "CREATE INDEX IF NOT EXISTS idx_listings_category ON auction_listings(category)",
            "CREATE TABLE IF NOT EXISTS auction_transactions (transaction_id TEXT PRIMARY KEY, listing_id TEXT, buyer_uuid TEXT, seller_uuid TEXT, price INTEGER, tax INTEGER, status TEXT, created_at INTEGER, completed_at INTEGER, idempotency_key TEXT)",
            "CREATE INDEX IF NOT EXISTS idx_tx_buyer ON auction_transactions(buyer_uuid)",
            "CREATE INDEX IF NOT EXISTS idx_tx_seller ON auction_transactions(seller_uuid)",
            "CREATE TABLE IF NOT EXISTS auction_mailbox (mailbox_id TEXT PRIMARY KEY, owner_uuid TEXT NOT NULL, item_data TEXT NOT NULL, quantity INTEGER NOT NULL, source_listing_id TEXT, status TEXT NOT NULL, created_at INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS idx_mailbox_owner ON auction_mailbox(owner_uuid)",
            "CREATE TABLE IF NOT EXISTS auction_bids (bid_id TEXT PRIMARY KEY, auction_id TEXT NOT NULL, bidder_uuid TEXT NOT NULL, bidder_name TEXT, amount INTEGER NOT NULL, currency TEXT NOT NULL, created_at INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS idx_bids_auction ON auction_bids(auction_id)",
            "CREATE INDEX IF NOT EXISTS idx_bids_bidder ON auction_bids(bidder_uuid)",
            "CREATE TABLE IF NOT EXISTS auction_escrow (escrow_id TEXT PRIMARY KEY, auction_id TEXT NOT NULL, owner_uuid TEXT NOT NULL, item_data TEXT NOT NULL, delivery_status TEXT NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS idx_escrow_auction ON auction_escrow(auction_id)",
            "CREATE TABLE IF NOT EXISTS auction_journal (journal_id TEXT PRIMARY KEY, auction_id TEXT NOT NULL, idempotency_key TEXT, operation_type TEXT NOT NULL, payment_status TEXT, item_status TEXT, transaction_status TEXT, recovery_data TEXT, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS idx_journal_auction ON auction_journal(auction_id)",
            "CREATE TABLE IF NOT EXISTS auction_player_settings (player_uuid TEXT PRIMARY KEY, settings_data TEXT)",
            "CREATE TABLE IF NOT EXISTS auction_audit (audit_id TEXT PRIMARY KEY, actor_uuid TEXT, target_uuid TEXT, action TEXT, reason TEXT, created_at INTEGER)"
        };
        try (Connection c = getConnection(); Statement st = c.createStatement()) {
            for (String s : sqls) st.execute(s);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void close() {
        if (fallback != null) fallback.close();
    }
}

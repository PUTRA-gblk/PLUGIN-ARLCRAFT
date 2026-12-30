package com.arlcraft.shop.storage;

import com.arlcraft.core.api.ArlCoreProvider;
import com.arlcraft.core.api.ArlDatabaseAPI;
import com.arlcraft.shop.ArlShop;
import com.arlcraft.shop.model.TxRecord;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

/**
 * ArlShop storage on top of ArlCore ArlDatabase (SQLite / MySQL / MariaDB).
 * Every method is synchronous and must be called from an async thread, never from the main thread.
 */
public final class ShopRepository {

    private final ArlShop plugin;

    public ShopRepository(ArlShop plugin) {
        this.plugin = plugin;
    }

    private String tx() { return plugin.config().tableTransactions(); }
    private String stock() { return plugin.config().tableStock(); }
    private String cfgs() { return plugin.config().tableConfigs(); }

    private Connection connection() throws SQLException {
        ArlDatabaseAPI db = ArlCoreProvider.database();
        if (db == null || !db.isReady()) throw new SQLException("ArlDatabase is not ready");
        Connection c = db.getConnection();
        if (c == null) throw new SQLException("ArlDatabase returned no connection");
        return c;
    }

    public boolean ready() {
        try {
            ArlDatabaseAPI db = ArlCoreProvider.database();
            return db != null && db.isReady();
        } catch (Throwable t) {
            return false;
        }
    }

    // ------------------------------------------------------------------
    // Schema
    // ------------------------------------------------------------------

    public boolean ensureTables() {
        String tTx = tx(), tStock = stock(), tCfg = cfgs();
        try (Connection c = connection(); Statement st = c.createStatement()) {
            st.executeUpdate("CREATE TABLE IF NOT EXISTS " + tTx + " ("
                    + "txn_id VARCHAR(64) PRIMARY KEY, "
                    + "idempotency_key VARCHAR(160) UNIQUE, "
                    + "player_uuid VARCHAR(36), "
                    + "player_name VARCHAR(32), "
                    + "type VARCHAR(16), "
                    + "item_id VARCHAR(64), "
                    + "material VARCHAR(64), "
                    + "amount INT, "
                    + "unit_price BIGINT, "
                    + "total BIGINT, "
                    + "currency VARCHAR(16), "
                    + "status VARCHAR(24), "
                    + "server_id VARCHAR(128), "
                    + "world_name VARCHAR(128), "
                    + "economy_txn_id VARCHAR(64), "
                    + "details TEXT, "
                    + "created_at BIGINT, "
                    + "updated_at BIGINT)");
            st.executeUpdate("CREATE TABLE IF NOT EXISTS " + tStock + " ("
                    + "item_id VARCHAR(64), "
                    + "scope_key VARCHAR(128), "
                    + "stock INT, "
                    + "updated_at BIGINT, "
                    + "PRIMARY KEY (item_id, scope_key))");
            st.executeUpdate("CREATE TABLE IF NOT EXISTS " + tCfg + " ("
                    + "name VARCHAR(64) PRIMARY KEY, "
                    + "content TEXT, "
                    + "sha256 VARCHAR(64), "
                    + "server_id VARCHAR(128), "
                    + "updated_at BIGINT)");
            index(st, "idx_" + tTx + "_player", tTx, "player_uuid");
            index(st, "idx_" + tTx + "_item", tTx, "item_id");
            index(st, "idx_" + tTx + "_status", tTx, "status");
            index(st, "idx_" + tTx + "_created", tTx, "created_at");
            return true;
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "ArlShop table creation failed: " + e.getMessage());
            return false;
        }
    }

    private void index(Statement st, String name, String table, String column) {
        try {
            st.executeUpdate("CREATE INDEX " + name + " ON " + table + " (" + column + ")");
        } catch (Exception ignored) {
            // index already exists (SQLite has no CREATE INDEX IF NOT EXISTS on older versions)
        }
    }

    // ------------------------------------------------------------------
    // Transactions
    // ------------------------------------------------------------------

    public TxRecord getTransaction(String txnId) {
        if (txnId == null || txnId.isBlank()) return null;
        String sql = "SELECT * FROM " + tx() + " WHERE txn_id = ?";
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, txnId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? read(rs) : null;
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "ArlShop getTransaction failed: " + e.getMessage());
            return null;
        }
    }

    public boolean insertTx(TxRecord r) {
        String sql = "INSERT INTO " + tx() + " (txn_id,idempotency_key,player_uuid,player_name,type,item_id,material,amount,unit_price,total,currency,status,server_id,world_name,economy_txn_id,details,created_at,updated_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(sql)) {
            long now = System.currentTimeMillis();
            if (r.createdAt <= 0) r.createdAt = now;
            r.updatedAt = now;
            ps.setString(1, r.txnId);
            ps.setString(2, r.idempotencyKey);
            ps.setString(3, r.playerUuid);
            ps.setString(4, r.playerName);
            ps.setString(5, r.type);
            ps.setString(6, r.itemId);
            ps.setString(7, r.material);
            ps.setInt(8, r.amount);
            ps.setLong(9, r.unitPrice);
            ps.setLong(10, r.total);
            ps.setString(11, r.currency);
            ps.setString(12, r.status);
            ps.setString(13, r.serverId);
            ps.setString(14, r.worldName);
            ps.setString(15, r.economyTxnId == null ? "" : r.economyTxnId);
            ps.setString(16, r.details == null ? "" : r.details);
            ps.setLong(17, r.createdAt);
            ps.setLong(18, r.updatedAt);
            return ps.executeUpdate() > 0;
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "ArlShop insertTx failed: " + e.getMessage());
            return false;
        }
    }

    public boolean updateTx(String txnId, String status, String economyTxnId) {
        String sql = "UPDATE " + tx() + " SET status = ?, economy_txn_id = COALESCE(NULLIF(?, ''), economy_txn_id), updated_at = ? WHERE txn_id = ?";
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setString(2, economyTxnId == null ? "" : economyTxnId);
            ps.setLong(3, System.currentTimeMillis());
            ps.setString(4, txnId);
            return ps.executeUpdate() > 0;
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "ArlShop updateTx failed: " + e.getMessage());
            return false;
        }
    }

    /** Returns rows in one of the given statuses older than the cutoff, oldest first. */
    public List<TxRecord> staleTx(long olderThanMillis, Set<String> statuses, int limit) {
        List<TxRecord> out = new ArrayList<>();
        if (statuses == null || statuses.isEmpty()) return out;
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < statuses.size(); i++) in.append(i == 0 ? "?" : ",?");
        String sql = "SELECT * FROM " + tx() + " WHERE status IN (" + in + ") AND updated_at < ? ORDER BY updated_at ASC LIMIT ?";
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(sql)) {
            int i = 1;
            for (String s : statuses) ps.setString(i++, s);
            ps.setLong(i++, olderThanMillis);
            ps.setInt(i, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(read(rs));
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "ArlShop staleTx failed: " + e.getMessage());
        }
        return out;
    }

    public record Filter(String uuid, String type, String itemQuery, String playerQuery) {
        public static final Filter ALL = new Filter(null, null, null, null);
    }

    private static String escapeLike(String q) {
        return q.replace("\\", "\\\\").replace("%", "").replace("_", "");
    }

    private String where(Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" WHERE 1=1");
        if (f != null) {
            if (f.uuid() != null && !f.uuid().isBlank()) { w.append(" AND player_uuid = ?"); args.add(f.uuid()); }
            if (f.type() != null && !f.type().isBlank()) {
                String t = f.type().trim().toUpperCase();
                if (t.equals("SELL")) { w.append(" AND type IN ('SELL','SELL_ALL')"); }
                else { w.append(" AND type = ?"); args.add(t); }
            }
            if (f.itemQuery() != null && !f.itemQuery().isBlank()) {
                w.append(" AND (LOWER(item_id) LIKE ? OR LOWER(material) LIKE ?)");
                String q = "%" + escapeLike(f.itemQuery().trim().toLowerCase()) + "%";
                args.add(q); args.add(q);
            }
            if (f.playerQuery() != null && !f.playerQuery().isBlank()) {
                w.append(" AND LOWER(player_name) LIKE ?");
                args.add("%" + escapeLike(f.playerQuery().trim().toLowerCase()) + "%");
            }
        }
        return w.toString();
    }

    public int countTx(Filter f) {
        List<Object> args = new ArrayList<>();
        String sql = "SELECT COUNT(*) FROM " + tx() + where(f, args);
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, args);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "ArlShop countTx failed: " + e.getMessage());
            return 0;
        }
    }

    public List<TxRecord> listTx(Filter f, int limit, int offset) {
        List<TxRecord> out = new ArrayList<>();
        List<Object> args = new ArrayList<>();
        String sql = "SELECT * FROM " + tx() + where(f, args) + " ORDER BY created_at DESC, txn_id DESC LIMIT ? OFFSET ?";
        int lim = Math.max(1, Math.min(limit, 100));
        int off = Math.max(0, offset);
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, args);
            ps.setInt(args.size() + 1, lim);
            ps.setInt(args.size() + 2, off);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(read(rs));
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "ArlShop listTx failed: " + e.getMessage());
        }
        return out;
    }

    private static void bind(PreparedStatement ps, List<Object> args) throws SQLException {
        for (int i = 0; i < args.size(); i++) ps.setObject(i + 1, args.get(i));
    }

    public record Stats(long total, long buys, long sells, long buyRevenue, long sellPayout) { }

    public Stats stats() {
        String sql = "SELECT COUNT(*), "
                + "SUM(CASE WHEN type = 'BUY' AND status = 'COMPLETED' THEN 1 ELSE 0 END), "
                + "SUM(CASE WHEN type IN ('SELL','SELL_ALL') AND status = 'COMPLETED' THEN 1 ELSE 0 END), "
                + "SUM(CASE WHEN type = 'BUY' AND status = 'COMPLETED' THEN total ELSE 0 END), "
                + "SUM(CASE WHEN type IN ('SELL','SELL_ALL') AND status = 'COMPLETED' THEN total ELSE 0 END) "
                + "FROM " + tx();
        try (Connection c = connection(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            if (rs.next()) {
                return new Stats(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5));
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "ArlShop stats failed: " + e.getMessage());
        }
        return new Stats(0, 0, 0, 0, 0);
    }

    public record PlayerStats(long buyCount, long sellCount, long buyTotal, long sellTotal, TxRecord last) {
        public static final PlayerStats EMPTY = new PlayerStats(0, 0, 0, 0, null);
    }

    public PlayerStats playerStats(String uuid) {
        if (uuid == null || uuid.isBlank()) return PlayerStats.EMPTY;
        String sql = "SELECT "
                + "SUM(CASE WHEN type = 'BUY' AND status = 'COMPLETED' THEN 1 ELSE 0 END), "
                + "SUM(CASE WHEN type IN ('SELL','SELL_ALL') AND status = 'COMPLETED' THEN 1 ELSE 0 END), "
                + "SUM(CASE WHEN type = 'BUY' AND status = 'COMPLETED' THEN total ELSE 0 END), "
                + "SUM(CASE WHEN type IN ('SELL','SELL_ALL') AND status = 'COMPLETED' THEN total ELSE 0 END) "
                + "FROM " + tx() + " WHERE player_uuid = ?";
        long bc = 0, sc = 0, bt = 0, stt = 0;
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    bc = rs.getLong(1);
                    sc = rs.getLong(2);
                    bt = rs.getLong(3);
                    stt = rs.getLong(4);
                }
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "ArlShop playerStats failed: " + e.getMessage());
        }
        TxRecord last = null;
        String lastSql = "SELECT * FROM " + tx() + " WHERE player_uuid = ? AND status = 'COMPLETED' ORDER BY created_at DESC, txn_id DESC LIMIT 1";
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(lastSql)) {
            ps.setString(1, uuid);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) last = read(rs);
            }
        } catch (Exception ignored) { }
        return new PlayerStats(bc, sc, bt, stt, last);
    }

    private TxRecord read(ResultSet rs) throws SQLException {
        TxRecord r = new TxRecord();
        r.txnId = rs.getString("txn_id");
        r.idempotencyKey = rs.getString("idempotency_key");
        r.playerUuid = rs.getString("player_uuid");
        r.playerName = rs.getString("player_name");
        r.type = rs.getString("type");
        r.itemId = rs.getString("item_id");
        r.material = rs.getString("material");
        r.amount = rs.getInt("amount");
        r.unitPrice = rs.getLong("unit_price");
        r.total = rs.getLong("total");
        r.currency = rs.getString("currency");
        r.status = rs.getString("status");
        r.serverId = rs.getString("server_id");
        r.worldName = rs.getString("world_name");
        r.economyTxnId = rs.getString("economy_txn_id");
        r.details = rs.getString("details");
        r.createdAt = rs.getLong("created_at");
        r.updatedAt = rs.getLong("updated_at");
        return r;
    }

    // ------------------------------------------------------------------
    // Stock
    // ------------------------------------------------------------------

    public Integer getStock(String itemId, String scopeKey) {
        String sql = "SELECT stock FROM " + stock() + " WHERE item_id = ? AND scope_key = ?";
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, itemId);
            ps.setString(2, scopeKey);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : null;
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "ArlShop getStock failed: " + e.getMessage());
            return null;
        }
    }

    /** Creates the stock row with its initial value when it does not exist yet. */
    public boolean initStock(String itemId, String scopeKey, int initial) {
        if (initial < 0) return false;
        if (getStock(itemId, scopeKey) != null) return true;
        String sql = "INSERT INTO " + stock() + " (item_id, scope_key, stock, updated_at) VALUES (?,?,?,?)";
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, itemId);
            ps.setString(2, scopeKey);
            ps.setInt(3, initial);
            ps.setLong(4, System.currentTimeMillis());
            ps.executeUpdate();
            return true;
        } catch (Exception e) {
            // duplicate key from a concurrent insert is fine
            return getStock(itemId, scopeKey) != null;
        }
    }

    /** Atomically takes stock. Returns false when stock is not enough. */
    public boolean reserveStock(String itemId, String scopeKey, int amount, int initial) {
        if (amount <= 0) return false;
        if (!initStock(itemId, scopeKey, initial)) return false;
        String sql = "UPDATE " + stock() + " SET stock = stock - ?, updated_at = ? WHERE item_id = ? AND scope_key = ? AND stock >= ?";
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, amount);
            ps.setLong(2, System.currentTimeMillis());
            ps.setString(3, itemId);
            ps.setString(4, scopeKey);
            ps.setInt(5, amount);
            return ps.executeUpdate() > 0;
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "ArlShop reserveStock failed: " + e.getMessage());
            return false;
        }
    }

    public void releaseStock(String itemId, String scopeKey, int amount) {
        if (amount <= 0) return;
        String sql = "UPDATE " + stock() + " SET stock = stock + ?, updated_at = ? WHERE item_id = ? AND scope_key = ?";
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, amount);
            ps.setLong(2, System.currentTimeMillis());
            ps.setString(3, itemId);
            ps.setString(4, scopeKey);
            ps.executeUpdate();
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "ArlShop releaseStock failed: " + e.getMessage());
        }
    }

    public boolean setStock(String itemId, String scopeKey, int value, int initial) {
        if (value < 0) return false;
        if (!initStock(itemId, scopeKey, initial)) return false;
        String sql = "UPDATE " + stock() + " SET stock = ?, updated_at = ? WHERE item_id = ? AND scope_key = ?";
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, value);
            ps.setLong(2, System.currentTimeMillis());
            ps.setString(3, itemId);
            ps.setString(4, scopeKey);
            return ps.executeUpdate() > 0;
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "ArlShop setStock failed: " + e.getMessage());
            return false;
        }
    }

    // ------------------------------------------------------------------
    // Durable config snapshot (network-wide sync)
    // ------------------------------------------------------------------

    public boolean saveSnapshot(Map<String, String> files, String hash, String serverId) {
        String table = cfgs();
        try (Connection c = connection()) {
            boolean auto = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                for (Map.Entry<String, String> e : files.entrySet()) {
                    try (PreparedStatement del = c.prepareStatement("DELETE FROM " + table + " WHERE name = ?")) {
                        del.setString(1, e.getKey());
                        del.executeUpdate();
                    }
                    try (PreparedStatement ins = c.prepareStatement("INSERT INTO " + table + " (name, content, sha256, server_id, updated_at) VALUES (?,?,?,?,?)")) {
                        ins.setString(1, e.getKey());
                        ins.setString(2, e.getValue());
                        ins.setString(3, hash);
                        ins.setString(4, serverId);
                        ins.setLong(5, System.currentTimeMillis());
                        ins.executeUpdate();
                    }
                }
                c.commit();
            } catch (Exception ex) {
                c.rollback();
                throw ex;
            } finally {
                c.setAutoCommit(auto);
            }
            return true;
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "ArlShop saveSnapshot failed: " + e.getMessage());
            return false;
        }
    }

    public Map<String, String> loadSnapshot() {
        Map<String, String> out = new java.util.LinkedHashMap<>();
        String table = cfgs();
        try (Connection c = connection(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT name, content FROM " + table)) {
            while (rs.next()) out.put(rs.getString(1), rs.getString(2));
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "ArlShop loadSnapshot failed: " + e.getMessage());
        }
        return out;
    }

    public String snapshotHash() {
        String table = cfgs();
        try (Connection c = connection(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT sha256 FROM " + table + " LIMIT 1")) {
            return rs.next() ? rs.getString(1) : "";
        } catch (Exception e) {
            return "";
        }
    }
}

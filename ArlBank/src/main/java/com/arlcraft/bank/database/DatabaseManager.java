package com.arlcraft.bank.database;

import com.arlcraft.core.api.ArlCoreProvider;
import com.arlcraft.core.api.ArlDatabaseAPI;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;

public class DatabaseManager implements ConnectionProvider {
    private final ArlDatabaseAPI api;
    private final boolean sqlite;
    private final boolean postgres;

    public DatabaseManager(ArlDatabaseAPI api) {
        this.api = api;
        String type = api == null ? "" : String.valueOf(api.getType()).toLowerCase(Locale.ROOT);
        this.sqlite = type.contains("sqlite");
        this.postgres = type.contains("postgres") || type.contains("pgsql");
    }

    public static DatabaseManager fromCore() {
        try {
            ArlDatabaseAPI api = ArlCoreProvider.database();
            if (api == null || !api.isReady()) return null;
            return new DatabaseManager(api);
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public Connection getConnection() throws SQLException {
        if (api == null) throw new SQLException("ArlCore database API unavailable");
        return api.getConnection();
    }

    public boolean isSqlite() { return sqlite; }
    public boolean isPostgres() { return postgres; }
    public ArlDatabaseAPI api() { return api; }
    public void close() { }
}
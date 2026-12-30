package com.arlcraft.bank;

import com.arlcraft.bank.database.ConnectionProvider;
import com.arlcraft.bank.database.BankMigrations;

import java.io.File;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;

public final class TestDatabase implements ConnectionProvider {
    private final File file;
    public TestDatabase(Path dir) {
        this.file = dir.resolve("arlbanks-test-" + UUID.randomUUID() + ".db").toFile();
    }
    @Override
    public Connection getConnection() throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
    }
    public int migrate() throws SQLException {
        return new BankMigrations(this).migrate();
    }
    public File file() { return file; }
}
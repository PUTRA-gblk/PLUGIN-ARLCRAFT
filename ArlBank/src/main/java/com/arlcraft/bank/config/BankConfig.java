package com.arlcraft.bank.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

public class BankConfig {
    public boolean enabled = true;
    public String serverId = "server-01";
    public int minDeposit = 1;
    public int maxDeposit = 1000000000;
    public int minWithdraw = 1;
    public int maxWithdraw = 1000000000;
    public int minTransfer = 1;
    public int maxTransfer = 1000000000;
    public long transactionCooldown = 0;
    public int historyLimit = 100;
    public boolean interestEnabled = false;
    public double interestRate = 0.0002;
    public long interestIntervalTicks = 72000; // 1 hour
    public long interestMinBalance = 0;
    public long interestMax = 10000;
    public boolean compounding = false;
    public boolean savingsInterestEnabled = false;
    public double depositFee = 0.0;
    public double withdrawFee = 0.0;
    public double transferFee = 0.0;
    public boolean depositFeeEnabled = false;
    public boolean withdrawFeeEnabled = false;
    public boolean transferFeeEnabled = false;
    public int dailyLimitCount = 100;
    public long dailyLimitAmount = 1000000000;
    public boolean businessAccountsEnabled = false;
    public int accountNumberLength = 12;
    public String networkChannel = "arlbanks:sync";
    public boolean networkEnabled = true;
    public int seenCacheSize = 512;
    public long topRefreshSeconds = 60;
    public long balanceCacheTtlSeconds = 30;

    public static BankConfig defaults() { return new BankConfig(); }

    public static BankConfig load(FileConfiguration c) {
        BankConfig cfg = new BankConfig();
        if (c == null) return cfg;
        cfg.enabled = c.getBoolean("enabled", cfg.enabled);
        cfg.serverId = c.getString("server-id", cfg.serverId);
        cfg.minDeposit = c.getInt("min-deposit", cfg.minDeposit);
        cfg.maxDeposit = c.getInt("max-deposit", cfg.maxDeposit);
        cfg.minWithdraw = c.getInt("min-withdraw", cfg.minWithdraw);
        cfg.maxWithdraw = c.getInt("max-withdraw", cfg.maxWithdraw);
        cfg.minTransfer = c.getInt("min-transfer", cfg.minTransfer);
        cfg.maxTransfer = c.getInt("max-transfer", cfg.maxTransfer);
        cfg.transactionCooldown = c.getLong("transaction-cooldown", cfg.transactionCooldown);
        cfg.historyLimit = c.getInt("history-limit", cfg.historyLimit);
        ConfigurationSection in = c.getConfigurationSection("interest");
        if (in != null) {
            cfg.interestEnabled = in.getBoolean("enabled", cfg.interestEnabled);
            cfg.interestRate = in.getDouble("rate", cfg.interestRate);
            cfg.interestIntervalTicks = in.getLong("interval-ticks", cfg.interestIntervalTicks);
            cfg.interestMinBalance = in.getLong("min-balance", cfg.interestMinBalance);
            cfg.interestMax = in.getLong("max-interest", cfg.interestMax);
            cfg.compounding = in.getBoolean("compounding", cfg.compounding);
        }
        ConfigurationSection f = c.getConfigurationSection("fees");
        if (f != null) {
            cfg.depositFee = f.getDouble("deposit", cfg.depositFee);
            cfg.withdrawFee = f.getDouble("withdraw", cfg.withdrawFee);
            cfg.transferFee = f.getDouble("transfer", cfg.transferFee);
            cfg.depositFeeEnabled = f.getBoolean("deposit-enabled", cfg.depositFeeEnabled);
            cfg.withdrawFeeEnabled = f.getBoolean("withdraw-enabled", cfg.withdrawFeeEnabled);
            cfg.transferFeeEnabled = f.getBoolean("transfer-enabled", cfg.transferFeeEnabled);
        }
        ConfigurationSection l = c.getConfigurationSection("limits");
        if (l != null) {
            cfg.dailyLimitCount = l.getInt("daily-count", cfg.dailyLimitCount);
            cfg.dailyLimitAmount = l.getLong("daily-amount", cfg.dailyLimitAmount);
        }
        ConfigurationSection n = c.getConfigurationSection("network");
        if (n != null) {
            cfg.networkChannel = n.getString("channel", cfg.networkChannel);
            cfg.networkEnabled = n.getBoolean("enabled", cfg.networkEnabled);
        }
        cfg.businessAccountsEnabled = c.getBoolean("business-accounts-enabled", cfg.businessAccountsEnabled);
        return cfg;
    }

    public void copyFrom(BankConfig o) {
        this.enabled = o.enabled;
        this.serverId = o.serverId;
        this.minDeposit = o.minDeposit;
        this.maxDeposit = o.maxDeposit;
        this.minWithdraw = o.minWithdraw;
        this.maxWithdraw = o.maxWithdraw;
        this.minTransfer = o.minTransfer;
        this.maxTransfer = o.maxTransfer;
        this.transactionCooldown = o.transactionCooldown;
        this.historyLimit = o.historyLimit;
        this.interestEnabled = o.interestEnabled;
        this.interestRate = o.interestRate;
        this.interestIntervalTicks = o.interestIntervalTicks;
        this.interestMinBalance = o.interestMinBalance;
        this.interestMax = o.interestMax;
        this.compounding = o.compounding;
        this.depositFee = o.depositFee;
        this.withdrawFee = o.withdrawFee;
        this.transferFee = o.transferFee;
        this.depositFeeEnabled = o.depositFeeEnabled;
        this.withdrawFeeEnabled = o.withdrawFeeEnabled;
        this.transferFeeEnabled = o.transferFeeEnabled;
        this.dailyLimitCount = o.dailyLimitCount;
        this.dailyLimitAmount = o.dailyLimitAmount;
        this.businessAccountsEnabled = o.businessAccountsEnabled;
        this.networkChannel = o.networkChannel;
        this.networkEnabled = o.networkEnabled;
    }
}
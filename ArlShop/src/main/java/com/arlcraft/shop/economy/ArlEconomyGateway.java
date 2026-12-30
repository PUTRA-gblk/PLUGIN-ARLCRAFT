package com.arlcraft.shop.economy;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Class loader safe bridge to ArlEconomy.
 * Resolves the ArlEconomy plugin instance and calls the public EconomyService API
 * (getBalance, withdraw, deposit) through reflection, so ArlShop works even when each
 * plugin has its own class loader and never depends on another plugin's static state.
 */
public final class ArlEconomyGateway implements EconomyGateway {

    private volatile Object service;
    private volatile Method mGetBalance;
    private volatile Method mWithdraw;
    private volatile Method mDeposit;
    private volatile Method mIsSuccess;
    private volatile Class<?> currencyClass;
    private volatile Class<?> resultClass;

    private synchronized boolean resolve() {
        if (service != null) return true;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArlEconomy");
            if (plugin == null || !plugin.isEnabled()) return false;
            Object svc = plugin.getClass().getMethod("getService").invoke(plugin);
            if (svc == null) return false;
            Class<?> cls = svc.getClass();
            Class<?> cur = Class.forName("com.arlcraft.economy.model.CurrencyType", false, cls.getClassLoader());
            Class<?> res = Class.forName("com.arlcraft.economy.model.TransactionResult", false, cls.getClassLoader());
            Method gb = cls.getMethod("getBalance", UUID.class);
            Method wd = cls.getMethod("withdraw", UUID.class, cur, long.class, String.class, String.class, String.class);
            Method dp = cls.getMethod("deposit", UUID.class, cur, long.class, String.class, String.class, String.class);
            Method ok = res.getMethod("isSuccess");
            currencyClass = cur;
            resultClass = res;
            mGetBalance = gb;
            mWithdraw = wd;
            mDeposit = dp;
            mIsSuccess = ok;
            service = svc;
            return true;
        } catch (Throwable t) {
            service = null;
            return false;
        }
    }

    private Object enumCurrency(String currency) {
        String c = currency == null ? "MONEY" : currency.trim().toUpperCase();
        try {
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object e = Enum.valueOf((Class<? extends Enum>) currencyClass, c);
            return e;
        } catch (Exception e) {
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object fallback = Enum.valueOf((Class<? extends Enum>) currencyClass, "MONEY");
            return fallback;
        }
    }

    private Result toResult(Object res) {
        if (res == null) return new Result(false, "SERVICE_UNAVAILABLE", null, "No result");
        try {
            boolean success = Boolean.TRUE.equals(mIsSuccess.invoke(res));
            String status = String.valueOf(field(res, "status"));
            String txnId = (String) field(res, "transactionId");
            String message = (String) field(res, "message");
            return new Result(success, status, txnId, message == null ? "" : message);
        } catch (Throwable t) {
            return new Result(false, "DATABASE_ERROR", null, t.getMessage());
        }
    }

    private static Object field(Object obj, String name) throws Exception {
        Field f = obj.getClass().getField(name);
        return f.get(obj);
    }

    @Override
    public boolean available() {
        return resolve();
    }

    @Override
    public long[] balances(UUID uuid) {
        if (uuid == null || !resolve()) return null;
        try {
            Object out = mGetBalance.invoke(service, uuid);
            return out instanceof long[] arr ? arr : null;
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public Result withdraw(UUID uuid, String currency, long amount, String reason, String idempotencyKey) {
        if (uuid == null || amount <= 0) return new Result(false, "INVALID_AMOUNT", null, "Invalid amount");
        if (!resolve()) return new Result(false, "SERVICE_UNAVAILABLE", null, "ArlEconomy is not available");
        try {
            Object res = mWithdraw.invoke(service, uuid, enumCurrency(currency), amount, reason, "ArlShop", idempotencyKey);
            return toResult(res);
        } catch (Throwable t) {
            Throwable cause = t.getCause() != null ? t.getCause() : t;
            return new Result(false, "DATABASE_ERROR", null, String.valueOf(cause.getMessage()));
        }
    }

    @Override
    public Result deposit(UUID uuid, String currency, long amount, String reason, String idempotencyKey) {
        if (uuid == null || amount <= 0) return new Result(false, "INVALID_AMOUNT", null, "Invalid amount");
        if (!resolve()) return new Result(false, "SERVICE_UNAVAILABLE", null, "ArlEconomy is not available");
        try {
            Object res = mDeposit.invoke(service, uuid, enumCurrency(currency), amount, reason, "ArlShop", idempotencyKey);
            return toResult(res);
        } catch (Throwable t) {
            Throwable cause = t.getCause() != null ? t.getCause() : t;
            return new Result(false, "DATABASE_ERROR", null, String.valueOf(cause.getMessage()));
        }
    }
}

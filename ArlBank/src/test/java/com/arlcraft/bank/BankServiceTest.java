package com.arlcraft.bank;

import com.arlcraft.bank.config.BankConfig;
import com.arlcraft.bank.database.BankRepository;
import com.arlcraft.bank.model.BankResult;
import com.arlcraft.bank.service.BankService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BankServiceTest {
    @TempDir Path dir;
    private TestDatabase db;
    private BankService service;
    private UUID alice;
    private UUID bob;

    @BeforeEach
    void setUp() throws Exception {
        db = new TestDatabase(dir);
        db.migrate();
        BankConfig cfg = BankConfig.defaults();
        cfg.interestEnabled = true;
        cfg.savingsInterestEnabled = true;
        cfg.interestRate = 0.01;
        cfg.interestMax = 100000;
        service = new BankService(new BankRepository(db), cfg, "test", System::currentTimeMillis, Runnable::run);
        alice = UUID.randomUUID();
        bob = UUID.randomUUID();
    }

    @AfterEach
    void tearDown() { try { db.file().delete(); } catch (Exception ignored) { } }

    @Test
    void createAccount() {
        var a = service.createAccount(alice, "PERSONAL", "MONEY");
        assertTrue(a != null);
        assertEquals(1, service.getPlayerAccounts(alice).size());
    }

    @Test
    void accountNumberUnique() {
        var a1 = service.createAccount(alice, "PERSONAL", "MONEY");
        var a2 = service.createAccount(alice, "PERSONAL", "MONEY");
        assertTrue(!a1.accountNumber.equals(a2.accountNumber));
    }

    @Test
    void ownership() {
        var a = service.createAccount(alice, "PERSONAL", "MONEY");
        assertEquals(BankResult.OWNERSHIP_VIOLATION, service.renameAccount(a.accountId, bob, "X"));
    }

    @Test
    void depositWithdraw() {
        var a = service.createAccount(alice, "PERSONAL", "MONEY");
        // deposit requires economy; without economy, deposit fails wallet. Test bank-only adjust via admin.
        service.adminAdjust(a.accountId, 100, "test", "seed");
        assertEquals(100, service.getBankBalance(a.accountId));
        assertEquals(BankResult.SUCCESS, service.withdraw(a.accountId, 40, alice, null));
        assertEquals(60, service.getBankBalance(a.accountId));
    }

    @Test
    void transfer() {
        var a = service.createAccount(alice, "PERSONAL", "MONEY");
        var b = service.createAccount(bob, "PERSONAL", "MONEY");
        service.adminAdjust(a.accountId, 100, "test", "seed");
        assertEquals(BankResult.SUCCESS, service.transfer(a.accountId, b.accountId, 30, alice, null));
        assertEquals(70, service.getBankBalance(a.accountId));
        assertEquals(30, service.getBankBalance(b.accountId));
    }

    @Test
    void insufficient() {
        var a = service.createAccount(alice, "PERSONAL", "MONEY");
        assertEquals(BankResult.INSUFFICIENT_FUNDS, service.withdraw(a.accountId, 10, alice, null));
    }

    @Test
    void currencyMismatch() {
        var a = service.createAccount(alice, "PERSONAL", "MONEY");
        var b = service.createAccount(bob, "PERSONAL", "COIN");
        service.adminAdjust(a.accountId, 100, "test", "seed");
        assertEquals(BankResult.CURRENCY_MISMATCH, service.transfer(a.accountId, b.accountId, 10, alice, null));
    }

    @Test
    void duplicateInterest() {
        var a = service.createSavingsAccount(alice, "MONEY", "Sav", null);
        service.adminAdjust(a.accountId, 1000, "test", "seed");
        assertEquals(BankResult.SUCCESS, service.calculateInterest(a.accountId));
        assertEquals(BankResult.DUPLICATE_TRANSACTION, service.calculateInterest(a.accountId));
    }

    @Test
    void frozenAccount() {
        var a = service.createAccount(alice, "PERSONAL", "MONEY");
        service.adminAdjust(a.accountId, 100, "test", "seed");
        service.freezeAccount(a.accountId, "admin");
        assertEquals(BankResult.ACCOUNT_FROZEN, service.withdraw(a.accountId, 10, alice, null));
    }

    @Test
    void closeRequiresZero() {
        var a = service.createAccount(alice, "PERSONAL", "MONEY");
        service.adminAdjust(a.accountId, 10, "test", "seed");
        assertEquals(BankResult.INVALID_AMOUNT, service.closeAccount(a.accountId, alice));
    }

    @Test
    void idempotencyJournal() {
        var a = service.createAccount(alice, "PERSONAL", "MONEY");
        service.adminAdjust(a.accountId, 100, "test", "seed");
        // transfer idempotency via journal key
        var b = service.createAccount(bob, "PERSONAL", "MONEY");
        assertEquals(BankResult.SUCCESS, service.transfer(a.accountId, b.accountId, 10, alice, "key-1"));
        assertEquals(BankResult.DUPLICATE_TRANSACTION, service.transfer(a.accountId, b.accountId, 10, alice, "key-1"));
    }
}
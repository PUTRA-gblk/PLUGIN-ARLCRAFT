package com.arlcraft.bank.api;

import com.arlcraft.bank.model.BankAccount;
import com.arlcraft.bank.model.BankResult;
import com.arlcraft.bank.model.BankTransaction;
import com.arlcraft.bank.service.BankService;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface BankAPI {
    BankAccount createAccount(UUID owner, String type, String currency);
    BankAccount getAccount(String accountId);
    BankAccount getAccountByNumber(String number);
    List<BankAccount> getPlayerAccounts(UUID owner);
    BankResult renameAccount(String accountId, UUID requester, String name);
    BankResult closeAccount(String accountId, UUID requester);
    BankResult freezeAccount(String accountId, String actor);
    BankResult unfreezeAccount(String accountId, String actor);
    long getBankBalance(String accountId);
    BankResult deposit(String accountId, long amount, UUID actor, String idempotencyKey);
    BankResult withdraw(String accountId, long amount, UUID actor, String idempotencyKey);
    BankResult transfer(String sourceAccountId, String target, long amount, UUID actor, String idempotencyKey);
    BankTransaction getTransaction(String transactionId);
    List<BankTransaction> getTransactions(String accountId, int limit);
    List<BankAccount> getSavingsAccounts(UUID owner);
    BankResult calculateInterest(String accountId);
    String getBankStatus();

    default CompletableFuture<BankAccount> createAccountAsync(UUID owner, String type, String currency) {
        return CompletableFuture.supplyAsync(() -> createAccount(owner, type, currency));
    }
    default CompletableFuture<BankAccount> getAccountAsync(String accountId) {
        return CompletableFuture.supplyAsync(() -> getAccount(accountId));
    }
    default CompletableFuture<BankAccount> getAccountByNumberAsync(String number) {
        return CompletableFuture.supplyAsync(() -> getAccountByNumber(number));
    }
    default CompletableFuture<List<BankAccount>> getPlayerAccountsAsync(UUID owner) {
        return CompletableFuture.supplyAsync(() -> getPlayerAccounts(owner));
    }
    default CompletableFuture<BankResult> renameAccountAsync(String accountId, UUID requester, String name) {
        return CompletableFuture.supplyAsync(() -> renameAccount(accountId, requester, name));
    }
    default CompletableFuture<BankResult> closeAccountAsync(String accountId, UUID requester) {
        return CompletableFuture.supplyAsync(() -> closeAccount(accountId, requester));
    }
    default CompletableFuture<BankResult> freezeAccountAsync(String accountId, String actor) {
        return CompletableFuture.supplyAsync(() -> freezeAccount(accountId, actor));
    }
    default CompletableFuture<BankResult> unfreezeAccountAsync(String accountId, String actor) {
        return CompletableFuture.supplyAsync(() -> unfreezeAccount(accountId, actor));
    }
    default CompletableFuture<Long> getBankBalanceAsync(String accountId) {
        return CompletableFuture.supplyAsync(() -> getBankBalance(accountId));
    }
    default CompletableFuture<BankResult> depositAsync(String accountId, long amount, UUID actor, String idempotencyKey) {
        return CompletableFuture.supplyAsync(() -> deposit(accountId, amount, actor, idempotencyKey));
    }
    default CompletableFuture<BankResult> withdrawAsync(String accountId, long amount, UUID actor, String idempotencyKey) {
        return CompletableFuture.supplyAsync(() -> withdraw(accountId, amount, actor, idempotencyKey));
    }
    default CompletableFuture<BankResult> transferAsync(String sourceAccountId, String target, long amount, UUID actor, String idempotencyKey) {
        return CompletableFuture.supplyAsync(() -> transfer(sourceAccountId, target, amount, actor, idempotencyKey));
    }
    default CompletableFuture<BankTransaction> getTransactionAsync(String transactionId) {
        return CompletableFuture.supplyAsync(() -> getTransaction(transactionId));
    }
    default CompletableFuture<List<BankTransaction>> getTransactionsAsync(String accountId, int limit) {
        return CompletableFuture.supplyAsync(() -> getTransactions(accountId, limit));
    }
    default CompletableFuture<List<BankAccount>> getSavingsAccountsAsync(UUID owner) {
        return CompletableFuture.supplyAsync(() -> getSavingsAccounts(owner));
    }
    default CompletableFuture<BankResult> calculateInterestAsync(String accountId) {
        return CompletableFuture.supplyAsync(() -> calculateInterest(accountId));
    }
    default CompletableFuture<String> getBankStatusAsync() {
        return CompletableFuture.supplyAsync(() -> getBankStatus());
    }
}
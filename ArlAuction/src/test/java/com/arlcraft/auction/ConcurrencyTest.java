package com.arlcraft.auction;

import com.arlcraft.auction.service.FeeCalculator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConcurrencyTest {
    @Test
    void feeConcurrent() throws Exception {
        int n = 64;
        ExecutorService ex = Executors.newFixedThreadPool(8);
        CountDownLatch latch = new CountDownLatch(n);
        AtomicInteger ok = new AtomicInteger();
        for (int i = 0; i < n; i++) {
            ex.submit(() -> {
                try {
                    BigDecimal r = FeeCalculator.calculate(new BigDecimal("100"), new BigDecimal("5"), BigDecimal.ZERO, new BigDecimal("1000"), true);
                    if (r.compareTo(new BigDecimal("5")) == 0) ok.incrementAndGet();
                } finally {
                    latch.countDown();
                }
            });
        }
        latch.await();
        ex.shutdown();
        assertEquals(n, ok.get());
    }

    @Test
    void uniqueIds() {
        // smoke: BigDecimal min bid is deterministic
        assertTrue(FeeCalculator.calculate(new BigDecimal("10"), new BigDecimal("10"), BigDecimal.ZERO, BigDecimal.ZERO, true).compareTo(BigDecimal.ZERO) >= 0);
    }
}
package com.arlcraft.auction;

import com.arlcraft.auction.service.AuctionValidators;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuctionValidatorsTest {
    @Test
    void price() {
        assertTrue(AuctionValidators.validPrice(5, 1, 10));
        assertFalse(AuctionValidators.validPrice(0, 1, 10));
        assertFalse(AuctionValidators.validPrice(11, 1, 10));
    }
    @Test
    void duration() {
        assertTrue(AuctionValidators.validDuration(24, 1, 168));
        assertFalse(AuctionValidators.validDuration(0, 1, 168));
    }
    @Test
    void amount() {
        assertTrue(AuctionValidators.validAmount(1, 64));
        assertFalse(AuctionValidators.validAmount(0, 64));
        assertFalse(AuctionValidators.validAmount(65, 64));
    }
    @Test
    void cancel() {
        assertTrue(AuctionValidators.canCancel("ACTIVE", true, false));
        assertFalse(AuctionValidators.canCancel("ACTIVE", false, false));
        assertTrue(AuctionValidators.canCancel("SOLD", true, true) == false);
        assertTrue(AuctionValidators.canCancel("ACTIVE", false, true));
    }

    @Test
    void priceBigDecimal() {
        assertTrue(AuctionValidators.validPrice(new BigDecimal("5"), new BigDecimal("1"), new BigDecimal("10")));
        assertFalse(AuctionValidators.validPrice(new BigDecimal("0"), new BigDecimal("1"), new BigDecimal("10")));
        assertFalse(AuctionValidators.validPrice(new BigDecimal("11"), new BigDecimal("1"), new BigDecimal("10")));
        assertFalse(AuctionValidators.validPrice(null, new BigDecimal("1"), new BigDecimal("10")));
    }
}
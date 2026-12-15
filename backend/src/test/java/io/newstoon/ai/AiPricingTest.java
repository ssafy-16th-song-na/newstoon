package io.newstoon.ai;

import io.newstoon.ai.AiPricing.Rate;
import io.newstoon.ai.AiPricing.Unit;
import io.newstoon.ai.AiUsage.Call;
import io.newstoon.ai.AiUsage.Reading;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static io.newstoon.ai.AiSettings.Purpose.*;
import static org.junit.jupiter.api.Assertions.*;

class AiPricingTest {
    private final AiPricing prices = new AiPricing();

    @Test
    void calculatesWithExactDecimalsAndDoesNotChargeTheTotalTwice() {
        var rate = prices.rate(Call.storyboard("gpt-4.1-mini"));
        assertEquals(new BigDecimal("0.212"), rate.estimate(STORYBOARD, new Reading(null, 17, 9, 26, null)));
        assertEquals("CREDIT", rate.currency());
        assertEquals("GMS-2026-12-15", rate.priceVersion());
        assertEquals(Unit.TOKEN, rate.priceUnit());
    }

    @Test
    void missingPriceOrTokenCountIsNotFree() {
        var rate = prices.rate(Call.storyboard("gpt-4.1-mini"));
        assertNull(rate.estimate(STORYBOARD, Reading.unknown()));
        assertNull(rate.estimate(STORYBOARD, new Reading(null, 3, null, 9, null)));
        assertNull(rate.estimate(STORYBOARD, new Reading(null, -1, 1, 0, null)));
        var zero = new Reading(null, 0, 0, 0, null);
        assertEquals(0, BigDecimal.ZERO.compareTo(rate.estimate(STORYBOARD, zero)));
        assertNull(prices.rate(Call.storyboard("unknown")));
    }

    @Test
    void tokensAndPerImagePricingAreExclusive() {
        var rate = prices.rate(new Call(IMAGE, "gpt-image-2", 1, "1024x1024", "low"));
        assertNull(rate.estimate(IMAGE, new Reading(null, null, null, null, 1)));
        var usage = new Reading(null, 3, 5, 8, 1);
        assertEquals(new BigDecimal("1.74"), rate.estimate(IMAGE, usage));
        var flat = new Rate("test", "USD", Unit.IMAGE, new BigDecimal("0.10"), null);
        assertEquals(new BigDecimal("0.10"), flat.estimate(IMAGE, usage));
        assertNull(flat.estimate(IMAGE, Reading.unknown()));
        assertThrows(IllegalArgumentException.class, () -> new Rate("test", "USD", Unit.IMAGE,
                BigDecimal.ONE, BigDecimal.ONE));
    }

    @Test
    void embeddingOnlyUsesReportedInput() {
        var rate = prices.rate(new Call(EMBEDDING, "text-embedding-3-small", null, null, null));
        assertEquals(new BigDecimal("0.0024"), rate.estimate(EMBEDDING, new Reading(null, 12, null, 12, null)));
        assertNull(rate.estimate(EMBEDDING, Reading.unknown()));
    }
}

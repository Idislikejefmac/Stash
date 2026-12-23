package app.stash

import app.stash.domain.MemorySpendStore
import app.stash.domain.ModelUsage
import app.stash.domain.SpendGuard
import app.stash.model.hosted.anthropic.AnthropicApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** Card 42 item 4: the monthly limit. */
class SpendGuardTest {
    private var now = Instant.parse("2026-12-31T23:30:00Z").toEpochMilli()
    private var zone: ZoneId = ZoneOffset.UTC
    private fun guard(cents: Int = 200, store: MemorySpendStore = MemorySpendStore()) = SpendGuard(store, AnthropicApi.PRICES, { now }, { zone }, cents)

    @Test fun aReplyCostsWhatThePriceListSays() {
        val p = AnthropicApi.PRICES
        // A million of each, in requests short enough for the usual price.
        assertEquals(100_000_000L, 1_000_000 * p.usual.input) // $0.10
        assertEquals(10_000 * 100L + 1_000 * 500L, p.cost(ModelUsage(10_000, 1_000)))
        assertEquals(1_000 * 125L + 90_000 * 10L, p.cost(ModelUsage(0, 0, cacheWrite = 1_000, cacheRead = 90_000)))
        // Over 100,000 tokens of prompt, cached ones included, every token is five times that.
        assertEquals(100_000 * 100L, p.cost(ModelUsage(100_000, 0)))
        assertEquals(1L * 500 + 100_000 * 50 + 10 * 2_500, p.cost(ModelUsage(1, 10, cacheRead = 100_000)))
    }

    @Test fun atTheLimitItStopsAndNotBefore() {
        val g = guard(cents = 1) // ten million billionths: 20,000 tokens out
        g.add(ModelUsage(0, 19_999))
        assertFalse(g.atLimit())
        g.add(ModelUsage(0, 1))
        assertEquals(SpendGuard.NANOS_PER_CENT, g.spentNanos())
        assertTrue(g.atLimit())
        assertEquals(200, SpendGuard.LIMIT_CENTS)
    }

    @Test fun aNewMonthOnThePhonesCalendarStartsAgain() {
        val store = MemorySpendStore()
        val g = guard(cents = 1, store = store)
        g.add(ModelUsage(0, 30_000))
        assertTrue(g.atLimit())
        now += 3_600_000 // 00:30 on 1 January
        assertFalse(g.atLimit())
        assertEquals(0L, g.spentNanos())
        g.add(ModelUsage(0, 2))
        assertEquals(1_000L, g.spentNanos())
        assertEquals("2027-01", store.read()!!.month)
        // The phone's zone decides: it is still December in New York.
        zone = ZoneId.of("America/New_York")
        assertEquals("the total kept is January's", 0L, g.spentNanos())
    }
}

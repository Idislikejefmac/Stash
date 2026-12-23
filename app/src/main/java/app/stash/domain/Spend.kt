package app.stash.domain

import java.time.Instant
import java.time.ZoneId

/** Tokens one reply was charged for, as the provider reports them. */
data class ModelUsage(val input: Long, val output: Long, val cacheWrite: Long = 0, val cacheRead: Long = 0) {
    val prompt: Long get() = input + cacheWrite + cacheRead

    operator fun plus(o: ModelUsage) = ModelUsage(input + o.input, output + o.output, cacheWrite + o.cacheWrite, cacheRead + o.cacheRead)

    companion object { val NONE = ModelUsage(0, 0) }
}

/** Prices in billionths of a US dollar a token (a dollar a million tokens is 1,000 of them). */
data class TokenPrices(val input: Long, val output: Long, val cacheWrite: Long, val cacheRead: Long)

/** What a model costs. A request whose prompt is longer than [longOver] tokens is charged at [long] throughout. */
data class ModelPrices(val usual: TokenPrices, val long: TokenPrices, val longOver: Long) {
    fun cost(u: ModelUsage): Long {
        val p = if (u.prompt > longOver) long else usual
        return u.input * p.input + u.output * p.output + u.cacheWrite * p.cacheWrite + u.cacheRead * p.cacheRead
    }
}

/** This month's cost so far: the month as "2026-12", and billionths of a dollar. */
data class MonthSpend(val month: String, val nanos: Long)

interface SpendStore {
    fun read(): MonthSpend?
    fun write(s: MonthSpend)
}

class MemorySpendStore(private var s: MonthSpend? = null) : SpendStore {
    @Synchronized override fun read() = s
    @Synchronized override fun write(s: MonthSpend) { this.s = s }
}

/**
 * Card 42 item 4 (D100): the monthly spending limit. Every reply's tokens are added, whatever became of the reply. At
 * the limit nothing more is asked until the next month begins on the phone's calendar.
 */
class SpendGuard(
    private val store: SpendStore,
    private val prices: ModelPrices,
    private val now: () -> Long,
    private val zone: () -> ZoneId,
    val limitCents: Int = LIMIT_CENTS,
) {
    companion object {
        const val LIMIT_CENTS = 200
        const val NANOS_PER_CENT = 10_000_000L
    }

    private fun month(): String = Instant.ofEpochMilli(now()).atZone(zone()).let { "%04d-%02d".format(java.util.Locale.ROOT, it.year, it.monthValue) }

    @Synchronized
    fun add(u: ModelUsage) {
        store.write(MonthSpend(month(), spentNanos() + prices.cost(u)))
    }

    @Synchronized
    fun spentNanos(): Long = store.read()?.takeIf { it.month == month() }?.nanos ?: 0

    fun atLimit(): Boolean = spentNanos() >= limitCents * NANOS_PER_CENT
}

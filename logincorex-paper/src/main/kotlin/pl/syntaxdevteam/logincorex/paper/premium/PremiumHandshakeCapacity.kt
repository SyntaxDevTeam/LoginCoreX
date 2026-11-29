package pl.syntaxdevteam.logincorex.paper.premium

internal class PremiumHandshakeCapacity(private val maximum: Int) {
    private val maximumWithoutLookup = (maximum / 4).coerceAtLeast(1)
    @Volatile private var active = 0
    private var activeWithoutLookup = 0

    init {
        require(maximum > 0) { "maximum must be positive" }
    }

    @Synchronized
    fun tryAcquire(withoutLookup: Boolean = false): Boolean {
        if (active >= maximum || (withoutLookup && activeWithoutLookup >= maximumWithoutLookup)) return false
        if (withoutLookup) activeWithoutLookup++
        active++
        return true
    }

    @Synchronized
    fun release(withoutLookup: Boolean = false) {
        if (withoutLookup) {
            check(activeWithoutLookup > 0) { "premium handshake capacity released more than once" }
            activeWithoutLookup--
        } else {
            check(active > activeWithoutLookup) { "premium handshake capacity released more than once" }
        }
        active--
    }

    fun active(): Int = active
}

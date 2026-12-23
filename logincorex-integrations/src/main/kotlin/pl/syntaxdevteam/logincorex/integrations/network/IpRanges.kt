package pl.syntaxdevteam.logincorex.integrations.network

import java.net.InetAddress
import java.util.Arrays

/** An inclusive address range. Both ends have the same length: 4 bytes for IPv4, 16 for IPv6. */
internal class IpRange private constructor(val first: ByteArray, val last: ByteArray, val prefix: Int) {
    companion object {
        private val ipv4 = Regex("[0-9]{1,3}(\\.[0-9]{1,3}){3}")

        /** Reads an address or CIDR range. Host names are refused, so this never makes a DNS query. */
        fun parse(text: String): IpRange? {
            val parts = text.trim().split('/')
            if (parts.size > 2 || '%' in parts[0] || !(':' in parts[0] || ipv4.matches(parts[0]))) return null
            val bytes = try { InetAddress.ofLiteral(parts[0]).address } catch (_: IllegalArgumentException) { return null }
            val bits = bytes.size * 8
            val prefix = if (parts.size == 1) bits else parts[1].toIntOrNull()?.takeIf { it in 0..bits } ?: return null
            val first = bytes.copyOf()
            val last = bytes.copyOf()
            for (index in bytes.indices) {
                val host = 0xff shr (prefix - index * 8).coerceIn(0, 8)
                first[index] = (bytes[index].toInt() and host.inv()).toByte()
                last[index] = (bytes[index].toInt() or host).toByte()
            }
            return IpRange(first, last, prefix)
        }
    }
}

/** Immutable address set with binary search. Overlapping ranges are merged. */
internal class IpRanges(ranges: Collection<IpRange>) {
    /** Number of entries before merging. */
    val size: Int = ranges.size
    private val byLength: Map<Int, List<IpRange>> = ranges.groupBy { it.first.size }.mapValues { (_, family) -> merge(family) }

    operator fun contains(address: InetAddress): Boolean {
        val bytes = address.address
        val family = byLength[bytes.size] ?: return false
        val found = family.binarySearch { Arrays.compareUnsigned(it.first, bytes) }
        val candidate = if (found >= 0) found else -found - 2
        return candidate >= 0 && Arrays.compareUnsigned(bytes, family[candidate].last) <= 0
    }

    /** Drops ranges inside an earlier one. CIDR ranges are either nested or disjoint, never partly overlapping. */
    private fun merge(family: List<IpRange>): List<IpRange> {
        val merged = mutableListOf<IpRange>()
        for (range in family.sortedWith { a, b ->
            Arrays.compareUnsigned(a.first, b.first).takeIf { it != 0 } ?: a.prefix.compareTo(b.prefix)
        }) if (merged.isEmpty() || Arrays.compareUnsigned(range.first, merged.last().last) > 0) merged += range
        return merged
    }

    companion object { val EMPTY = IpRanges(emptyList()) }
}

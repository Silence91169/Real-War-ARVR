package com.realwar.core.net

/**
 * Short, speakable room codes for UDP rooms on the same Wi-Fi / hotspot.
 *
 * A code is the host's IPv4 address packed into 7 Crockford base-32 characters, shown as
 * "ABCD-EFG". Clients type the code instead of an IP address. Look-alike characters (O/0, I/L/1)
 * are folded on decode, and spaces, dashes and lower case are ignored, so codes survive being
 * read out loud across a room.
 */
object RoomCode {
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    const val LENGTH = 7

    fun encode(ipv4: String): String? {
        val parts = ipv4.trim().split('.')
        if (parts.size != 4) return null
        var v = 0L
        for (p in parts) {
            val n = p.toIntOrNull() ?: return null
            if (n !in 0..255) return null
            v = (v shl 8) or n.toLong()
        }
        val sb = StringBuilder()
        for (i in LENGTH - 1 downTo 0) sb.append(ALPHABET[((v shr (5 * i)) and 31L).toInt()])
        return sb.substring(0, 4) + "-" + sb.substring(4)
    }

    /** Decodes a code back to an IPv4 string, or null if it is not a valid room code. */
    fun decode(code: String): String? {
        val clean = code.uppercase().filter { !it.isWhitespace() && it != '-' }
        if (clean.length != LENGTH) return null
        var v = 0L
        for (ch in clean) {
            val c = when (ch) { 'O' -> '0'; 'I', 'L' -> '1'; 'U' -> 'V'; else -> ch }
            val idx = ALPHABET.indexOf(c)
            if (idx < 0) return null
            v = (v shl 5) or idx.toLong()
        }
        if (v > 0xFFFF_FFFFL) return null
        return "${(v shr 24) and 255}.${(v shr 16) and 255}.${(v shr 8) and 255}.${v and 255}"
    }

    /**
     * Numbers-only room code: the last two parts of the host's IPv4, 3 digits each, shown as
     * "018 068". Phones on the same Wi-Fi / hotspot share the first two parts, so the joiner fills
     * those in from its own address. Example: host 10.7.18.68 -> "018 068".
     */
    fun encodeNumeric(ipv4: String): String? {
        val parts = ipv4.trim().split('.')
        if (parts.size != 4) return null
        val n = parts.map { it.toIntOrNull() ?: return null }
        if (n.any { it !in 0..255 }) return null
        return String.format("%03d %03d", n[2], n[3])
    }

    /** Decodes a 6-digit numeric code using the joiner's own LAN address for the first two parts. */
    fun decodeNumeric(code: String, localIpv4: String?): String? {
        val digits = code.filter { !it.isWhitespace() && it != '-' }
        if (digits.length != 6 || !digits.all(Char::isDigit)) return null
        val c = digits.substring(0, 3).toInt()
        val d = digits.substring(3).toInt()
        if (c > 255 || d > 255) return null
        val local = localIpv4?.split('.')?.takeIf { it.size == 4 } ?: return null
        val a = local[0].toIntOrNull()?.takeIf { it in 0..255 } ?: return null
        val b = local[1].toIntOrNull()?.takeIf { it in 0..255 } ?: return null
        return "$a.$b.$c.$d"
    }

    /** True for 10/8, 172.16/12 and 192.168/16 (home Wi-Fi and phone hotspots). */
    fun isPrivateLan(ipv4: String): Boolean {
        val p = ipv4.split('.').mapNotNull { it.toIntOrNull() }
        if (p.size != 4) return false
        return p[0] == 10 || (p[0] == 172 && p[1] in 16..31) || (p[0] == 192 && p[1] == 168)
    }

    /**
     * Accepts what a player typed in the join box: a 6-digit numeric code, an older letter code,
     * a plain IPv4, or "ip:port". [localIpv4] is this phone's Wi-Fi address (needed for numeric
     * codes). Returns the address to connect to, or null if the input is none of these.
     */
    fun resolveJoinInput(input: String, localIpv4: String? = null): String? {
        val t = input.trim()
        if (t.isEmpty()) return null
        val ipPart = t.substringBefore(':')
        if (ipPart.count { it == '.' } == 3 && ipPart.split('.').all { s -> s.toIntOrNull()?.let { it in 0..255 } == true }) return t
        decodeNumeric(t, localIpv4)?.let { return it }
        return decode(t)
    }
}

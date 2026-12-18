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
     * Accepts what a player typed in the join box: a room code, a plain IPv4, or "ip:port".
     * Returns the address to connect to, or null if it is neither.
     */
    fun resolveJoinInput(input: String): String? {
        val t = input.trim()
        if (t.isEmpty()) return null
        val ipPart = t.substringBefore(':')
        if (ipPart.count { it == '.' } == 3 && ipPart.split('.').all { s -> s.toIntOrNull()?.let { it in 0..255 } == true }) return t
        return decode(t)
    }
}

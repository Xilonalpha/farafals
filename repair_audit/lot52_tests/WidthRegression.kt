    internal fun parseTForm(tform: String): Pair<Int, Char> {
        val clean = tform.trim()
        val numPart = clean.takeWhile { it.isDigit() }
        val repeat = if (numPart.isEmpty()) 1 else numPart.toIntOrNull() ?: -1
        val rest = clean.drop(numPart.length)
        // SYN-088: Handle variable-length array descriptors (P -> 8 bytes, Q -> 16 bytes)
        val code = rest.firstOrNull() ?: '?'
        return Pair(repeat, code)
    }

    /**
     * SYN-088: FITS Standard 4.0 Section 7.3.1 BINTABLE column byte widths:
     * - 'X' bit array: ceil(repeat / 8) bytes
     * - 'P' 32-bit array descriptor: 8 bytes (2x 32-bit int, repeat is 0 or 1)
     * - 'Q' 64-bit array descriptor: 16 bytes (2x 64-bit int, repeat is 0 or 1)
     */
    internal fun computeFitsColumnByteWidth(repeat: Int, code: Char): Int {
        if (repeat < 0) return -1
        val n = repeat.toLong()
        val width = when (code) {
            'X' -> (n + 7) / 8
            'P' -> if (n <= 1) n * 8 else -1L
            'Q' -> if (n <= 1) n * 16 else -1L
            'L', 'B', 'A' -> n
            'I' -> n * 2
            'J', 'E' -> n * 4
            'K', 'D', 'C' -> n * 8
            'M' -> n * 16
            else -> -1L
        }
        return if (width in 0..Int.MAX_VALUE.toLong()) width.toInt() else -1
    }


fun main() {
 check(computeFitsColumnByteWidth(9,'X')==2)
 check(computeFitsColumnByteWidth(Int.MAX_VALUE,'D')==-1)
 check(computeFitsColumnByteWidth(2,'P')==-1)
 check(computeFitsColumnByteWidth(-1,'B')==-1)
 check(parseTForm("999999999999D").first==-1)
 check(parseTForm("1").second=='?')
 check(computeFitsColumnByteWidth(1,'D')==8)
 println("7/7 PASS (extracted helpers)")
}

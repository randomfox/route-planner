package app.routeplanner.scan

/**
 * Turns OCR output (text blocks, each a list of lines) into a list of probable addresses.
 *
 * Heuristics, tuned for typical delivery sheets / handwritten or printed lists:
 * - Separate OCR blocks are always separate addresses.
 * - Within a block, a line starting with a house number begins a new address; other lines
 *   (city/state/postcode, unit numbers) are joined onto the address before them with ", ".
 * - List markers ("1.", "2)", "-", "•") and phone-number-only lines are removed.
 * - Entries containing no digit at all (names, headings like "Tuesday run") are dropped,
 *   since almost every street address has a house number or postcode.
 *
 * It won't be perfect, which is why the result is shown to the user for editing first.
 */
object AddressTextParser {

    private val LIST_MARKER = Regex("""^\s*(?:[-–•*·▪●○□☐]+|\(?\d{1,3}[.)]|#\d{1,3}[.:)]?)\s+""")
    private val HOUSE_NUMBER_START = Regex("""^\d+[A-Za-z]?(?:[-/]\d+[A-Za-z]?)?\s+\S""")
    private val PHONE_ONLY = Regex("""^(?:tel|ph|phone)?[:.\s]*[+(]?\d[\d\s().-]{6,}\d$""", RegexOption.IGNORE_CASE)
    private const val MAX_LINES_PER_ADDRESS = 3

    fun parse(blocks: List<List<String>>): List<String> {
        val result = mutableListOf<String>()
        for (block in blocks) {
            var current: MutableList<String>? = null
            fun flush() { current?.let { result += it.joinToString(", ") }; current = null }

            for (raw in block) {
                val line = raw.replace(LIST_MARKER, "").trim().trimEnd(',', ';')
                if (line.isEmpty() || PHONE_ONLY.matches(line)) continue

                val cur = current
                val startsNew = cur == null ||
                    HOUSE_NUMBER_START.containsMatchIn(line) ||
                    cur.size >= MAX_LINES_PER_ADDRESS
                if (startsNew) {
                    flush()
                    current = mutableListOf(line)
                } else {
                    cur!!.add(line)
                }
            }
            flush()
        }
        return result.filter { entry -> entry.any(Char::isDigit) }.distinct()
    }

    /** Convenience for plain text: blank lines separate blocks. */
    fun parseText(text: String): List<String> =
        parse(text.split(Regex("""\n\s*\n""")).map { it.lines() })
}

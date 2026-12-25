package dev.nexcut.studio

/**
 * Compares versions like 0.2.0, 0.2.0-alpha01, v0.2.0-beta2.
 * A release without a suffix is newer than any pre-release of the same number.
 */
object Versions {
    private val pattern = Regex("""v?(\d+)\.(\d+)\.(\d+)(?:-([a-z]+)\.?(\d+)?)?""", RegexOption.IGNORE_CASE)
    private val stages = listOf("dev", "alpha", "beta", "rc")

    private data class Parsed(val nums: List<Int>, val stage: Int, val n: Int)

    private fun parse(text: String): Parsed? {
        val m = pattern.find(text.trim()) ?: return null
        val (a, b, c, stage, n) = m.destructured
        val stageRank = if (stage.isEmpty()) Int.MAX_VALUE
            else stages.indexOf(stage.lowercase()).takeIf { it >= 0 } ?: 0
        return Parsed(listOf(a.toInt(), b.toInt(), c.toInt()), stageRank, n.toIntOrNull() ?: 0)
    }

    /** True when [candidate] is strictly newer than [current]. Unparseable input is never newer. */
    fun isNewer(candidate: String, current: String): Boolean {
        val x = parse(candidate) ?: return false
        val y = parse(current) ?: return false
        for (i in 0..2) if (x.nums[i] != y.nums[i]) return x.nums[i] > y.nums[i]
        if (x.stage != y.stage) return x.stage > y.stage
        return x.n > y.n
    }

    /**
     * Finds the version of one product in a shared GitHub release.
     * Release notes name each product, for example "Cutvia Mobile 0.2.0-alpha02".
     * Falls back to the tag when the notes don't mention the product.
     */
    fun forProduct(product: String, tag: String, notes: String): String? {
        val inNotes = Regex("""${Regex.escape(product)}[\s\S]{0,80}?v?(\d+\.\d+\.\d+(?:-[A-Za-z]+\.?\d*)?)""")
            .find(notes)?.groupValues?.get(1)
        if (inNotes != null) return inNotes
        val trimmed = tag.trim().removePrefix("v")
        // Date tags such as test-2026-12-16 are not app versions.
        if (trimmed.firstOrNull()?.isDigit() != true) return null
        return parse(trimmed)?.let { trimmed }
    }
}

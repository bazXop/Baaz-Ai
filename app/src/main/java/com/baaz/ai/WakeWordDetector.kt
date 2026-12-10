package com.baaz.ai

object WakeWordDetector {
    private val variants = listOf(
        "aniya", "ania", "aaniya", "anyaa", "aniyah", "anaya", "haniya", "niya", "aliya", "aaliya", "taniya", "hadiya", "saniya",
        "अनया", "आनिया", "अनिया", "अन्य", "हानियां", "हानिया", "निया", "नियां", "आलिया", "तानिया", "हादिया", "सानिया",
        "আনিয়া", "আনিয়া", "আনায়া", "অন্য", "হানিয়া", "নিয়া", "তানিয়া", "হাদিয়া", "সানিয়া"
    )

    fun containsWakeWord(heard: String): Boolean {
        val normalised = heard.lowercase()
            .replace(Regex("[^a-z\\u0900-\\u097F\\u0980-\\u09FF ]"), "")
            .trim()
        if (normalised.isBlank()) return false
        return normalised.split("\\s+".toRegex()).any { token ->
            variants.any { v -> levenshtein(token, v) <= 1 || token.contains(v) }
        }
    }

    private fun levenshtein(a: String, b: String): Int {
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            dp[i][j] = minOf(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + cost)
        }
        return dp[a.length][b.length]
    }
}

package com.ironkey.app.security

import java.security.SecureRandom
import kotlin.math.log2

object PasswordGenerator {

    private val random = SecureRandom()

    private const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    private const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val DIGITS = "0123456789"
    private const val SYMBOLS = "!@#\$%^&*()-_=+[]{}|;:,.<>?"

    private const val AMBIGUOUS = "0O1lI"

    private val WORDLIST = listOf(
        "acquila", "albero", "ancora", "argento", "aurora", "bussola", "camino", "castello",
        "cedro", "chiave", "cielo", "corallo", "cristallo", "diamante", "drago", "eclissi",
        "edera", "falco", "faro", "ferro", "fiamma", "fiordo", "fiume", "foresta",
        "fulmine", "gabbiano", "ghiaccio", "girasole", "granito", "isola", "lampada", "lago",
        "leone", "lince", "luna", "marea", "marmo", "meteora", "montagna", "nebbia",
        "nuvola", "oceano", "olivo", "ombra", "onda", "orizzonte", "oro", "pantera",
        "pietra", "pino", "pianeta", "ponte", "porto", "quercia", "raggio", "roccia",
        "rubino", "sabbia", "scudo", "sentiero", "smeraldo", "sole", "spada", "stella",
        "tempesta", "tigre", "torre", "treno", "tuono", "valle", "vela", "vento",
        "vetta", "volpe", "zaffiro", "zenit", "ambra", "basalto", "brina", "cometa"
    )

    fun generateRandom(
        length: Int = 20,
        useLower: Boolean = true,
        useUpper: Boolean = true,
        useDigits: Boolean = true,
        useSymbols: Boolean = true,
        excludeAmbiguous: Boolean = false
    ): String {
        val pools = mutableListOf<String>()
        fun clean(s: String) = if (excludeAmbiguous) s.filterNot { it in AMBIGUOUS } else s

        if (useLower) pools.add(clean(LOWER))
        if (useUpper) pools.add(clean(UPPER))
        if (useDigits) pools.add(clean(DIGITS))
        if (useSymbols) pools.add(clean(SYMBOLS))

        if (pools.isEmpty()) pools.add(LOWER)

        val combined = pools.joinToString("")
        val chars = CharArray(length)

        // Guarantee at least one char from each selected pool
        var idx = 0
        for (pool in pools) {
            if (idx < length && pool.isNotEmpty()) {
                chars[idx++] = pool[random.nextInt(pool.length)]
            }
        }
        while (idx < length) {
            chars[idx++] = combined[random.nextInt(combined.length)]
        }

        // Fisher-Yates shuffle
        for (i in chars.size - 1 downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return String(chars)
    }

    fun generatePassphrase(
        wordCount: Int = 4,
        separator: String = "-",
        includeNumber: Boolean = true,
        capitalize: Boolean = true
    ): String {
        val words = (1..wordCount).map {
            val w = WORDLIST[random.nextInt(WORDLIST.size)]
            if (capitalize) w.replaceFirstChar { it.uppercase() } else w
        }.toMutableList()

        if (includeNumber) {
            val num = 10 + random.nextInt(90)
            val pos = random.nextInt(words.size)
            words[pos] = "${words[pos]}$num"
        }
        return words.joinToString(separator)
    }

    enum class Strength(val label: String, val score: Float) {
        WEAK("Debole", 0.25f),
        FAIR("Discreta", 0.50f),
        STRONG("Forte", 0.78f),
        EXCELLENT("Blindata", 1.0f)
    }

    fun estimateEntropyBits(password: String): Double {
        if (password.isEmpty()) return 0.0
        var pool = 0
        if (password.any { it.isLowerCase() }) pool += 26
        if (password.any { it.isUpperCase() }) pool += 26
        if (password.any { it.isDigit() }) pool += 10
        if (password.any { !it.isLetterOrDigit() }) pool += 32
        if (pool == 0) pool = 26
        return password.length * log2(pool.toDouble())
    }

    fun evaluateStrength(password: String): Strength {
        val bits = estimateEntropyBits(password)
        return when {
            bits < 45 -> Strength.WEAK
            bits < 65 -> Strength.FAIR
            bits < 90 -> Strength.STRONG
            else -> Strength.EXCELLENT
        }
    }
}

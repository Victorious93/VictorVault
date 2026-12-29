package com.victorious.vault.crypto

import java.security.SecureRandom
import kotlin.math.ln

data class CharsetOptions(
    val length: Int = 20,
    val lowercase: Boolean = true,
    val uppercase: Boolean = true,
    val digits: Boolean = true,
    val symbols: Boolean = true,
    /** Leave out characters that are easy to confuse when read or typed: 0 O o 1 l I | ` ' " */
    val avoidAmbiguous: Boolean = false,
)

data class PassphraseOptions(
    val words: Int = 6,
    val separator: String = "-",
    val capitalize: Boolean = false,
    val includeNumber: Boolean = false,
)

/** Random passwords and passphrases from [SecureRandom]. There is no seed parameter on purpose. */
class PasswordGenerator(private val random: SecureRandom = SecureRandom()) {

    fun generate(o: CharsetOptions): String {
        val sets = charsets(o)
        require(sets.isNotEmpty()) { "choose at least one kind of character" }
        require(o.length in MIN_LENGTH..MAX_LENGTH) { "length must be $MIN_LENGTH to $MAX_LENGTH" }
        require(o.length >= sets.size) { "length is shorter than the number of character kinds" }
        val pool = sets.joinToString("")
        val out = CharArray(o.length)
        // One from each chosen kind, the rest from the whole pool, then a uniform shuffle.
        sets.forEachIndexed { i, set -> out[i] = set[random.nextInt(set.length)] }
        for (i in sets.size until o.length) out[i] = pool[random.nextInt(pool.length)]
        for (i in out.size - 1 downTo 1) {
            val j = random.nextInt(i + 1)
            val t = out[i]; out[i] = out[j]; out[j] = t
        }
        return String(out).also { out.wipe() }
    }

    fun passphrase(o: PassphraseOptions): String {
        require(o.words in MIN_WORDS..MAX_WORDS) { "use $MIN_WORDS to $MAX_WORDS words" }
        val list = WordList.words
        val words = MutableList(o.words) {
            val w = list[random.nextInt(list.size)]
            if (o.capitalize) w.replaceFirstChar { it.uppercaseChar() } else w
        }
        if (o.includeNumber) {
            val i = random.nextInt(words.size)
            words[i] = words[i] + random.nextInt(10)
        }
        return words.joinToString(o.separator)
    }

    companion object {
        const val MIN_LENGTH = 8
        const val MAX_LENGTH = 128
        const val MIN_WORDS = 3
        const val MAX_WORDS = 12
        const val LOWER = "abcdefghijklmnopqrstuvwxyz"
        const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        const val DIGITS = "0123456789"
        const val SYMBOLS = "!\"#\$%&'()*+,-./:;<=>?@[\\]^_`{|}~"
        private const val AMBIGUOUS = "0Oo1lI|`'\""

        fun charsets(o: CharsetOptions): List<String> {
            fun f(s: String) = if (o.avoidAmbiguous) s.filterNot { it in AMBIGUOUS } else s
            return buildList {
                if (o.lowercase) add(f(LOWER))
                if (o.uppercase) add(f(UPPER))
                if (o.digits) add(f(DIGITS))
                if (o.symbols) add(f(SYMBOLS))
            }
        }

        /** Upper bound on entropy in bits (the one-of-each rule lowers it slightly). */
        fun entropyBits(o: CharsetOptions): Double {
            val pool = charsets(o).sumOf { it.length }
            return if (pool == 0) 0.0 else o.length * ln(pool.toDouble()) / ln(2.0)
        }

        fun entropyBits(o: PassphraseOptions): Double =
            o.words * ln(WordList.words.size.toDouble()) / ln(2.0)
    }
}

enum class Strength { WEAK, FAIR, GOOD, STRONG }

/**
 * Rough strength estimate for a password the user typed. It is a guide for the meter, not a guarantee:
 * it cannot know whether the password is a common phrase or used elsewhere.
 */
object PasswordStrength {
    fun estimateBits(password: CharArray): Double {
        if (password.isEmpty()) return 0.0
        var pool = 0
        if (password.any { it.isLowerCase() }) pool += 26
        if (password.any { it.isUpperCase() }) pool += 26
        if (password.any { it.isDigit() }) pool += 10
        if (password.any { !it.isLetterOrDigit() }) pool += 33
        // Count only characters that are not a repeat or a +1/-1 step from the one before.
        var effective = 1
        for (i in 1 until password.size) {
            val d = password[i].code - password[i - 1].code
            if (d != 0 && d != 1 && d != -1) effective++
        }
        val distinct = password.toSet().size
        val length = minOf(effective, distinct * 2)
        return length * ln(pool.coerceAtLeast(1).toDouble()) / ln(2.0)
    }

    fun classify(bits: Double): Strength = when {
        bits < 40 -> Strength.WEAK
        bits < 60 -> Strength.FAIR
        bits < 80 -> Strength.GOOD
        else -> Strength.STRONG
    }
}

/**
 * Pick Argon2id parameters so one derivation takes roughly [targetMinMs]..[targetMaxMs] on this device.
 * [measure] runs one derivation with the given parameters and returns milliseconds. Never goes below
 * [Argon2Params.FLOOR] or above [maxMemoryKiB] / [maxIterations].
 */
object Argon2Calibrator {
    fun calibrate(
        measure: (Argon2Params) -> Long,
        targetMinMs: Long = 500,
        targetMaxMs: Long = 1000,
        maxMemoryKiB: Int = 64 * 1024,
        maxIterations: Int = 10,
    ): Argon2Params {
        var p = Argon2Params.DEFAULT.copy(memoryKiB = minOf(Argon2Params.DEFAULT.memoryKiB, maxMemoryKiB))
        var t = measure(p)
        // Too slow: fewer passes first, then less memory, down to the floor.
        val slower = listOf(
            p.copy(iterations = 2),
            p.copy(memoryKiB = 32 * 1024, iterations = 2),
            Argon2Params.FLOOR,
        )
        for (candidate in slower) {
            if (t <= targetMaxMs * 3 / 2) break
            p = candidate
            t = measure(p)
        }
        // Fast enough to afford more passes: scale iterations toward the lower target.
        if (t in 1 until targetMinMs) {
            val perPass = t.toDouble() / p.iterations
            val wanted = (targetMinMs / perPass).toInt().coerceIn(p.iterations, maxIterations)
            if (wanted > p.iterations) p = p.copy(iterations = wanted)
        }
        return p
    }
}

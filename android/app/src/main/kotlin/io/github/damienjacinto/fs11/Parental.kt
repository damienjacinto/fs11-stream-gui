package io.github.damienjacinto.fs11

import android.content.SharedPreferences
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer

/**
 * The parental code: 4 digits asked to leave the Children side, and a question to
 * remove it if it is forgotten. The lock can be off, and the code kept. Neither the code nor the answer is kept as typed.
 * The desktop app has the same rules, in parental.js.
 */
class Parental(private val saved: SharedPreferences) {
    var hasCode by mutableStateOf(listOf(SALT, CODE, QUESTION, ANSWER).all { !saved.getString(it, null).isNullOrEmpty() })
        private set
    private var isLockOn by mutableStateOf(saved.getBoolean(LOCK, true))
    val isOn: Boolean get() = hasCode && isLockOn
    val question: String get() = saved.getString(QUESTION, null).orEmpty()

    /** How long until the next try, in ms. */
    val waitLeft: Long get() = tries.waitLeft(System.currentTimeMillis())
    private val tries get() = Tries(saved.getInt(WRONG, 0), saved.getLong(UNTIL, 0))

    /** The first code turns the lock on; changing it leaves the lock as it is. */
    fun create(code: String, question: String, answer: String) {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes).toHexString()
        val lock = !hasCode || isLockOn
        saved.edit {
            clear()
            putBoolean(LOCK, lock)
            putString(SALT, salt)
            putString(CODE, hash(code, salt))
            putString(QUESTION, question.trim())
            putString(ANSWER, hash(simplifyAnswer(answer), salt))
        }
        isLockOn = lock
        hasCode = true
        Log.i(TAG, "Parental code: chosen")
    }

    fun remove() {
        saved.edit { clear() }
        hasCode = false
        Log.i(TAG, "Parental code: removed")
    }

    fun lock(on: Boolean) {
        saved.edit { putBoolean(LOCK, on) }
        isLockOn = on
        Log.i(TAG, "Parental lock: $on")
    }

    fun tryCode(code: String) = attempt(CODE, code)
    fun tryAnswer(answer: String) = attempt(ANSWER, simplifyAnswer(answer))

    private fun attempt(key: String, typed: String): Boolean {
        val isRight = hash(typed, saved.getString(SALT, null).orEmpty()) == saved.getString(key, null)
        val now = System.currentTimeMillis()
        if (tries.waitLeft(now) > 0) return false
        val next = tries.after(isRight, now)
        saved.edit {
            putInt(WRONG, next.wrong)
            putLong(UNTIL, next.until)
        }
        return isRight
    }

    companion object {
        const val LENGTH = 4
        private const val SALT = "salt"
        private const val CODE = "code"
        private const val QUESTION = "question"
        private const val ANSWER = "answer"
        private const val LOCK = "lock"
        private const val WRONG = "wrong"
        private const val UNTIL = "until"
    }
}

private const val MAX_TRIES = 5
private const val WAIT = 60_000L // ms, after as many wrong ones

/** The [wrong] tries in a row, and when the next one is possible. */
internal data class Tries(val wrong: Int = 0, val until: Long = 0) {
    /** Never more than [WAIT], even if the clock went back. */
    fun waitLeft(now: Long) = (until - now).coerceIn(0, WAIT)

    fun after(isRight: Boolean, now: Long) = when {
        isRight -> Tries()
        wrong + 1 >= MAX_TRIES -> Tries(until = now + WAIT)
        else -> Tries(wrong + 1)
    }
}

private fun hash(text: String, salt: String) =
    MessageDigest.getInstance("SHA-256").digest("$salt:$text".toByteArray()).toHexString()

/** Capitals, accents and spaces do not matter in an answer. */
internal fun simplifyAnswer(text: String) =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase().replace(Regex("\\s+"), " ").trim()

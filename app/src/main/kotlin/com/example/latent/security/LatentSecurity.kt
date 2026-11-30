package com.example.latent.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

data class PasswordStrengthStatus(
    val hasMinLength: Boolean,
    val hasUpper: Boolean,
    val hasLower: Boolean,
    val hasDigit: Boolean,
    val hasSymbol: Boolean,
) {
    val isStrong: Boolean
        get() = hasMinLength && hasUpper && hasLower && hasDigit && hasSymbol
}

/**
 * Cryptographic & local vault helpers for Handle+Password authentication and encrypted local state:
 * - Key stretching via PBKDF2WithHmacSHA256 (120,000 iterations) bound to handle salt
 * - Hardware-backed AES-256-GCM via AndroidKeyStore for local cached session/profile vault
 * - Exponential backoff rate limiter against repeated invalid password attempts
 */
object LatentSecurity {
    private const val PBKDF2_ITERATIONS = 120_000
    private const val PBKDF2_KEY_BITS = 256
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEYSTORE_ALIAS = "latent_vault_aes256_gcm_v1"
    private const val GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val SEAL_VERSION_BYTE: Byte = 1

    const val AUTH_EMAIL_DOMAIN = "auth.latent.app"

    fun normalizeHandle(raw: String): String =
        raw.trim()
            .lowercase(Locale.US)
            .removePrefix("@")
            .replace(Regex("[^a-z0-9._]"), "")
            .take(24)

    fun toSyntheticAuthEmail(cleanHandle: String): String {
        val norm = normalizeHandle(cleanHandle)
        return "$norm@$AUTH_EMAIL_DOMAIN"
    }

    fun isHandleAuthEmail(email: String?): Boolean =
        email?.trim()?.lowercase(Locale.US)?.endsWith("@$AUTH_EMAIL_DOMAIN") == true

    fun passwordStrength(password: String): PasswordStrengthStatus = PasswordStrengthStatus(
        hasMinLength = password.length >= 8,
        hasUpper = password.any { it.isUpperCase() },
        hasLower = password.any { it.isLowerCase() },
        hasDigit = password.any { it.isDigit() },
        hasSymbol = password.any { !it.isLetterOrDigit() },
    )

    fun validateStrongPassword(password: String): String? {
        val s = passwordStrength(password)
        return when {
            !s.hasMinLength -> "Password must be at least 8 characters."
            !s.hasUpper -> "Include at least one uppercase letter."
            !s.hasLower -> "Include at least one lowercase letter."
            !s.hasDigit -> "Include at least one number."
            !s.hasSymbol -> "Include at least one symbol (e.g. !@#\$%)."
            else -> null
        }
    }

    /**
     * Stretches the user's raw password with 120,000 rounds of PBKDF2-HMAC-SHA256 using a
     * domain-separated salt bound to their unique normalized handle before Firebase Auth verification.
     * Clears sensitive char/byte arrays in finally.
     */
    fun deriveHardenedAuthKey(rawHandle: String, password: CharArray): String {
        val norm = normalizeHandle(rawHandle)
        require(norm.length >= 3) { "Handle must be at least 3 characters." }
        val salt = MessageDigest.getInstance("SHA-256")
            .digest("latent.app/auth/pbkdf2-v1:$norm".toByteArray(Charsets.UTF_8))
        val spec = PBEKeySpec(password, salt, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS)
        var derivedBytes: ByteArray? = null
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            derivedBytes = factory.generateSecret(spec).encoded
            Base64.getEncoder().encodeToString(derivedBytes) + "!L1"
        } finally {
            spec.clearPassword()
            password.fill('\u0000')
            derivedBytes?.fill(0)
        }
    }

    /** Encrypts sensitive UTF-8 JSON with an AES-256-GCM key stored in AndroidKeyStore. */
    fun sealWithKeystore(plainText: String): ByteArray {
        val key = getOrCreateAesKey()
        val cipher = Cipher.getInstance(GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        require(iv.size == GCM_IV_BYTES) { "Unexpected GCM IV length: ${iv.size}" }
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return ByteArray(1 + iv.size + encrypted.size).apply {
            this[0] = SEAL_VERSION_BYTE
            System.arraycopy(iv, 0, this, 1, iv.size)
            System.arraycopy(encrypted, 0, this, 1 + iv.size, encrypted.size)
        }
    }

    /** Decrypts an AES-256-GCM blob produced by [sealWithKeystore], returning null on tampering/key mismatch. */
    fun unsealWithKeystore(blob: ByteArray): String? {
        if (blob.size <= 1 + GCM_IV_BYTES || blob[0] != SEAL_VERSION_BYTE) return null
        return runCatching {
            val iv = blob.copyOfRange(1, 1 + GCM_IV_BYTES)
            val payload = blob.copyOfRange(1 + GCM_IV_BYTES, blob.size)
            val key = getOrCreateAesKey()
            val cipher = Cipher.getInstance(GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(payload), Charsets.UTF_8)
        }.getOrNull()
    }

    fun writeEncryptedText(file: File, plainText: String) {
        val sealed = sealWithKeystore(plainText)
        file.parentFile?.mkdirs()
        file.writeBytes(sealed)
    }

    fun readEncryptedText(file: File): String? {
        if (!file.exists()) return null
        return unsealWithKeystore(file.readBytes())
    }

    private fun getOrCreateAesKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}

/**
 * Per-handle exponential cooldown guard against brute-force password guessing.
 * Pure Kotlin timing support makes unit testing deterministic cleanly.
 */
class AuthLockoutTracker(
    private val context: Context? = null,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    private data class AttemptRecord(val failures: Int, val lockedUntilMillis: Long)
    private val memoryRecords = mutableMapOf<String, AttemptRecord>()

    private fun prefs() = context?.getSharedPreferences("latent_auth_lockout_v1", Context.MODE_PRIVATE)

    private fun readRecord(cleanHandle: String): AttemptRecord {
        memoryRecords[cleanHandle]?.let { return it }
        val p = prefs() ?: return AttemptRecord(0, 0L)
        val failures = p.getInt("f_$cleanHandle", 0)
        val lockedUntil = p.getLong("u_$cleanHandle", 0L)
        return AttemptRecord(failures, lockedUntil)
    }

    private fun saveRecord(cleanHandle: String, record: AttemptRecord) {
        memoryRecords[cleanHandle] = record
        prefs()?.edit()
            ?.putInt("f_$cleanHandle", record.failures)
            ?.putLong("u_$cleanHandle", record.lockedUntilMillis)
            ?.apply()
    }

    fun remainingLockoutSeconds(rawHandle: String): Int {
        val clean = LatentSecurity.normalizeHandle(rawHandle)
        if (clean.isBlank()) return 0
        val rec = readRecord(clean)
        val remMs = rec.lockedUntilMillis - nowProvider()
        return if (remMs > 0L) ((remMs + 999L) / 1000L).toInt() else 0
    }

    fun recordFailure(rawHandle: String): Int {
        val clean = LatentSecurity.normalizeHandle(rawHandle)
        if (clean.isBlank()) return 0
        val prev = readRecord(clean)
        val failures = prev.failures + 1
        val cooldownSec = when {
            failures < 5 -> 0
            failures == 5 -> 30
            failures == 6 -> 60
            else -> 180
        }
        val lockedUntil = if (cooldownSec > 0) nowProvider() + cooldownSec * 1000L else 0L
        saveRecord(clean, AttemptRecord(failures, lockedUntil))
        return cooldownSec
    }

    fun recordSuccess(rawHandle: String) {
        val clean = LatentSecurity.normalizeHandle(rawHandle)
        if (clean.isBlank()) return
        memoryRecords.remove(clean)
        prefs()?.edit()?.remove("f_$clean")?.remove("u_$clean")?.apply()
    }
}

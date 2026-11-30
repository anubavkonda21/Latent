package com.example.latent.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.util.Locale

private val REFERRAL_CODE_REGEX = Regex("\\bLAT-[A-Z0-9]{6}\\b", RegexOption.IGNORE_CASE)
private val STRICT_CODE_REGEX = Regex("^LAT-[A-Z0-9]{6}$")
private const val REFERRAL_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

object ReferralLinks {
    fun generateCandidateCode(): String {
        val suffix = buildString(6) {
            repeat(6) {
                append(REFERRAL_ALPHABET[kotlin.random.Random.nextInt(REFERRAL_ALPHABET.length)])
            }
        }
        return "LAT-$suffix"
    }

    fun isValidReferralCode(code: String): Boolean =
        STRICT_CODE_REGEX.matches(code.trim().uppercase(Locale.US))

    /**
     * Extracts a `LAT-XXXXXX` referral code from a raw input string, shared invite message,
     * `https://latent.app/add?ref=...` URL, or `latent://add?ref=...` deep link.
     */
    fun extractReferralCode(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()

        // Try URI query parameters first if it looks like a URL
        if (trimmed.contains("://") || trimmed.contains("ref=", ignoreCase = true) || trimmed.contains("code=", ignoreCase = true)) {
            runCatching {
                val uri = Uri.parse(trimmed)
                val param = uri.getQueryParameter("ref") ?: uri.getQueryParameter("code")
                if (!param.isNullOrBlank()) {
                    val norm = param.trim().uppercase(Locale.US)
                    if (STRICT_CODE_REGEX.matches(norm)) return norm
                }
            }
        }

        // Direct match (e.g. "LAT-7H2K9Q" or "lat-7h2k9q")
        val direct = trimmed.uppercase(Locale.US)
        if (STRICT_CODE_REGEX.matches(direct)) return direct

        // Fallback: scan pasted invite message text for "LAT-XXXXXX"
        return REFERRAL_CODE_REGEX.find(trimmed)?.value?.uppercase(Locale.US)
    }

    const val GITHUB_REPO_URL = "https://github.com/anubavkonda21/Latent"

    fun buildFriendInviteLink(referralCode: String): String = GITHUB_REPO_URL

    fun buildShareInviteMessage(handle: String, referralCode: String): String {
        val cleanHandle = handle.trim().removePrefix("@").ifBlank { "friend" }
        val code = referralCode.trim().uppercase(Locale.US)
        return "Join me on Latent (@$cleanHandle)!\n" +
            "Send me a friend request in the Connect tab using @$cleanHandle or referral code: $code\n" +
            "Get the app & please star the repo on GitHub: $GITHUB_REPO_URL"
    }

    fun copyText(context: Context, label: String, text: String, toastMessage: String? = null) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        if (!toastMessage.isNullOrBlank()) {
            Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
        }
    }

    fun shareInviteLink(context: Context, handle: String, referralCode: String) {
        if (referralCode.isBlank()) {
            Toast.makeText(context, "Generating your referral code…", Toast.LENGTH_SHORT).show()
            return
        }
        val text = buildShareInviteMessage(handle, referralCode)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Add @$handle on Latent")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Share friend invite link"))
        }.onFailure {
            Toast.makeText(context, "Unable to open share sheet", Toast.LENGTH_SHORT).show()
        }
    }
}

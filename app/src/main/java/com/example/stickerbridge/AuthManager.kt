package com.example.stickerbridge

import android.content.Context

/**
 * Manages optional Google Sign-In state and Support pop-up snooze/suppression flags.
 * Per SPEC.md, the Support pop-up is shown ONLY to signed-in users on app open,
 * after any update/announcement pop-up.
 */
object AuthManager {
    private const val PREFS = "stickit_auth"
    private const val KEY_SIGNED_IN = "signed_in"
    private const val KEY_SKIPPED = "skipped"
    private const val KEY_NAME = "display_name"
    private const val KEY_EMAIL = "email"
    private const val KEY_ALREADY_SUPPORTED = "already_supported"
    private const val KEY_NOT_NOW_UNTIL = "not_now_until"
    private const val KEY_LAST_BACKUP = "last_backup_at"

    private const val SNOOZE_MS = 24L * 60L * 60L * 1000L // 24 hours

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isSignedIn(context: Context): Boolean = prefs(context).getBoolean(KEY_SIGNED_IN, false)
    fun hasSkippedLogin(context: Context): Boolean = prefs(context).getBoolean(KEY_SKIPPED, false)
    fun shouldShowLoginOnStart(context: Context): Boolean = !isSignedIn(context) && !hasSkippedLogin(context)

    fun displayName(context: Context): String =
        prefs(context).getString(KEY_NAME, "")?.takeIf { it.isNotBlank() } ?: "Guest"

    fun email(context: Context): String =
        prefs(context).getString(KEY_EMAIL, "") ?: ""

    fun initial(context: Context): String =
        displayName(context).trim().firstOrNull()?.uppercase() ?: "S"

    fun hasOAuthConfig(context: Context): Boolean =
        context.getString(R.string.google_oauth_client_id).trim().isNotEmpty()

    fun markSkipped(context: Context) {
        prefs(context).edit().putBoolean(KEY_SKIPPED, true).apply()
    }

    fun signIn(context: Context, name: String, email: String) {
        prefs(context).edit()
            .putBoolean(KEY_SIGNED_IN, true)
            .putBoolean(KEY_SKIPPED, false)
            .putString(KEY_NAME, name)
            .putString(KEY_EMAIL, email)
            .apply()
    }

    fun signOut(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_SIGNED_IN, false)
            .putBoolean(KEY_SKIPPED, true)
            .remove(KEY_NAME)
            .remove(KEY_EMAIL)
            .apply()
    }

    fun isAlreadySupported(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ALREADY_SUPPORTED, false)

    fun markAlreadySupported(context: Context) {
        prefs(context).edit().putBoolean(KEY_ALREADY_SUPPORTED, true).apply()
    }

    fun snoozeSupport24h(context: Context) {
        prefs(context).edit()
            .putLong(KEY_NOT_NOW_UNTIL, System.currentTimeMillis() + SNOOZE_MS)
            .apply()
    }

    fun shouldShowSupportPopup(context: Context): Boolean {
        if (!isSignedIn(context)) return false
        if (isAlreadySupported(context)) return false
        val until = prefs(context).getLong(KEY_NOT_NOW_UNTIL, 0L)
        return System.currentTimeMillis() >= until
    }

    fun lastBackupLabel(context: Context): String {
        val ts = prefs(context).getLong(KEY_LAST_BACKUP, 0L)
        if (ts == 0L) return "Not backed up yet"
        val date = java.text.DateFormat.getDateTimeInstance(
            java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT
        ).format(java.util.Date(ts))
        return "Last local backup: $date"
    }

    fun setLastBackupNow(context: Context) {
        prefs(context).edit().putLong(KEY_LAST_BACKUP, System.currentTimeMillis()).apply()
    }

    fun clearBackupTimestamp(context: Context) {
        prefs(context).edit().remove(KEY_LAST_BACKUP).apply()
    }
}

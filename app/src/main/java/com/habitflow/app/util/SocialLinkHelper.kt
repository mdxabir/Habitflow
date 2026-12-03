package com.habitflow.app.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

object SocialLinkHelper {
    const val FACEBOOK_URL = "https://www.facebook.com/share/19zDkhZNVq/"
    const val INSTAGRAM_URL = "https://www.instagram.com/mdx_abir?knvt=MTYzamp0cmZ6MXN3Ng=="

    private const val FACEBOOK_PACKAGE = "com.facebook.katana"
    private const val INSTAGRAM_PACKAGE = "com.instagram.android"

    fun buildViewIntent(url: String, preferredPackage: String? = null): Intent {
        return Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (!preferredPackage.isNullOrBlank()) {
                setPackage(preferredPackage)
            }
        }
    }

    /**
     * Opens the Facebook URL using ACTION_VIEW, preferring the native Facebook app when available
     * and gracefully falling back to the system browser.
     */
    fun openFacebookProfile(context: Context): Boolean {
        return openUrlWithPreferredApp(
            context = context,
            url = FACEBOOK_URL,
            preferredPackage = FACEBOOK_PACKAGE
        )
    }

    /**
     * Opens the Instagram URL using ACTION_VIEW, preferring the native Instagram app when available
     * and gracefully falling back to the system browser.
     */
    fun openInstagramProfile(context: Context): Boolean {
        return openUrlWithPreferredApp(
            context = context,
            url = INSTAGRAM_URL,
            preferredPackage = INSTAGRAM_PACKAGE
        )
    }

    internal fun openUrlWithPreferredApp(
        context: Context,
        url: String,
        preferredPackage: String
    ): Boolean {
        // First try the native social app directly
        try {
            context.startActivity(buildViewIntent(url, preferredPackage))
            return true
        } catch (_: ActivityNotFoundException) {
            // Native app unavailable or cannot handle the specific URI; fall back to browser/chooser
        } catch (_: Exception) {
            // Fall back to standard ACTION_VIEW
        }

        return try {
            context.startActivity(buildViewIntent(url, preferredPackage = null))
            true
        } catch (_: Exception) {
            false
        }
    }
}

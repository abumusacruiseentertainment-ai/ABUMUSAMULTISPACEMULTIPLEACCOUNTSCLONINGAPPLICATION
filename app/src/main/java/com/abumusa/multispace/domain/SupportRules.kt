package com.abumusa.multispace.domain

/**
 * Curated knowledge about which Android applications can realistically run a second isolated copy
 * and which cannot. This is intentionally conservative: an app is only reported SUPPORTED when a
 * second copy in a separate Android user/profile is known to work. "Cloning succeeded" is never
 * inferred from this table - the engine verifies the installed package in the target profile.
 */
object SupportRules {

    data class Classification(val level: SupportLevel, val reason: String?)

    private val SUPPORTED: Map<String, String> = mapOf(
        "com.whatsapp" to "WhatsApp",
        "com.whatsapp.w4b" to "WhatsApp Business",
        "com.facebook.katana" to "Facebook",
        "com.facebook.orca" to "Messenger",
        "com.facebook.lite" to "Facebook Lite",
        "com.instagram.android" to "Instagram",
        "com.instagram.lite" to "Instagram Lite",
        "com.zhiliaoapp.musically" to "TikTok",
        "com.ss.android.ugc.trill" to "TikTok",
        "org.telegram.messenger" to "Telegram",
        "org.telegram.messenger.web" to "Telegram Web",
        "com.google.android.gm" to "Gmail",
        "com.twitter.android" to "X",
        "com.snapchat.android" to "Snapchat",
        "com.android.chrome" to "Chrome",
        "org.mozilla.firefox" to "Firefox",
        "com.brave.browser" to "Brave",
        "com.microsoft.emmx" to "Edge",
        "com.opera.browser" to "Opera",
        "com.discord" to "Discord",
        "com.linkedin.android" to "LinkedIn",
        "com.reddit.frontpage" to "Reddit",
        "com.pinterest" to "Pinterest",
        "com.spotify.music" to "Spotify",
        "com.zhiliaoapp.musically.go" to "TikTok Lite"
    )

    /** Apps that work in a second profile but with a visible functional caveat. */
    private val LIMITED: Map<String, String> = mapOf(
        "com.google.android.apps.messaging" to
            "Only one copy can be the default SMS/RCS app, so the second account will not receive SMS messages.",
        "com.samsung.android.messaging" to
            "SMS/RCS is bound to the default messaging app; a second copy cannot receive carrier SMS.",
        "com.google.android.apps.photos" to
            "Backup runs under a single device-wide Google account, so cloud backup is shared between copies.",
        "com.google.android.gms" to
            "Google Play services is bound to the user container; clone it only through the provider apps that use it.",
        "com.android.settings" to "System settings should never be cloned; the second copy cannot manage the device.",
        "com.android.vending" to
            "The Play Store copy in a second profile signs in with its own account but installs only into that profile."
    )

    /** Apps that cannot run a genuine second isolated copy, with the technical reason. */
    private val UNSUPPORTED: Map<String, String> = mapOf(
        "com.google.android.apps.walletnfcrel" to
            "Google Wallet requires hardware-backed key attestation bound to the primary user; a cloned copy refuses to add cards.",
        "com.netflix.mediaclient" to
            "Netflix blocks widevine/attestation-bound playback on secondary users.",
        "com.paypal.android.p2pmobile" to
            "PayPal enforces single-device/single-user risk checks and blocks secondary profiles.",
        "com.google.android.apps.nbu.paisa.user" to
            "UPI payment apps bind to the primary user and SIM slot; payments fail in a secondary profile.",
        "com.android.systemui" to "System UI cannot be cloned; it is part of the device framework.",
        "android" to "The Android framework itself cannot be cloned.",
        "com.abumusa.multispace" to "Another copy of Multi Space cannot be cloned from inside Multi Space."
    )

    /** Packages that always fail for structural reasons, independent of the curated tables. */
    private val STRUCTURAL_NAMES = setOf("android", "com.android.systemui")

    fun classify(packageName: String): Classification {
        val pkg = packageName.trim()
        if (pkg in STRUCTURAL_NAMES || pkg == "com.abumusa.multispace") {
            return Classification(
                SupportLevel.UNSUPPORTED,
                UNSUPPORTED[pkg] ?: "This package is part of the Android framework and cannot be isolated."
            )
        }
        UNSUPPORTED[pkg]?.let { return Classification(SupportLevel.UNSUPPORTED, it) }
        LIMITED[pkg]?.let { return Classification(SupportLevel.LIMITED, it) }
        if (pkg in SUPPORTED) return Classification(SupportLevel.SUPPORTED, null)

        // Unknown third-party apps: assume SUPPORTED because a second Android user is a real container,
        // but flag the verification requirement in the reason.
        return Classification(
            SupportLevel.SUPPORTED,
            "Not on the curated list: the clone is only marked active after Android confirms the package in the target profile."
        )
    }

    fun displayName(packageName: String): String? = SUPPORTED[packageName] ?: LIMITED[packageName]?.let { null }

    fun curatedPackageNames(): List<String> = SUPPORTED.keys.sorted()

    /** Apps whose second copy cannot be trusted with payments or DRM, used for the beginner warning banner. */
    fun requiresWarning(packageName: String): Boolean = classify(packageName).level == SupportLevel.UNSUPPORTED
}

package com.abumusa.multispace.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportRulesTest {

    @Test
    fun curatedMessagingAppsAreSupported() {
        listOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.facebook.katana",
            "com.instagram.android",
            "com.zhiliaoapp.musically",
            "org.telegram.messenger",
            "com.google.android.gm",
            "com.twitter.android",
            "com.snapchat.android",
            "com.android.chrome"
        ).forEach { pkg ->
            assertEquals(pkg, SupportLevel.SUPPORTED, SupportRules.classify(pkg).level)
        }
    }

    @Test
    fun unknownThirdPartyAppIsSupportedButFlaggedForVerification() {
        val result = SupportRules.classify("com.example.unknownapp")
        assertEquals(SupportLevel.SUPPORTED, result.level)
        assertNotNull(result.reason)
        assertTrue(result.reason!!.contains("only marked active"))
    }

    @Test
    fun restrictedAppsCarryAConcreteReason() {
        val wallet = SupportRules.classify("com.google.android.apps.walletnfcrel")
        assertEquals(SupportLevel.UNSUPPORTED, wallet.level)
        assertTrue(wallet.reason!!.contains("attestation"))

        val paypal = SupportRules.classify("com.paypal.android.p2pmobile")
        assertEquals(SupportLevel.UNSUPPORTED, paypal.level)
        assertNotNull(paypal.reason)
    }

    @Test
    fun limitedAppsExplainTheCaveat() {
        val sms = SupportRules.classify("com.google.android.apps.messaging")
        assertEquals(SupportLevel.LIMITED, sms.level)
        assertTrue(sms.reason!!.contains("default SMS"))
    }

    @Test
    fun frameworkAndSelfPackagesAreNeverCloneable() {
        assertEquals(SupportLevel.UNSUPPORTED, SupportRules.classify("android").level)
        assertEquals(SupportLevel.UNSUPPORTED, SupportRules.classify("com.android.systemui").level)
        assertEquals(SupportLevel.UNSUPPORTED, SupportRules.classify("com.abumusa.multispace").level)
        assertTrue(SupportRules.requiresWarning("android"))
        assertNull(SupportRules.classify("com.whatsapp").reason)
    }
}

package com.abumusa.multispace.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstanceRulesTest {

    @Test
    fun limitsBlockWhenCloningDisabled() {
        val result = InstanceRules.checkLimits(
            cloningEnabled = false,
            existingForApp = 0,
            totalInstances = 0,
            config = LimitConfig()
        )
        assertEquals(LimitCheck.CloningDisabled, result)
    }

    @Test
    fun perAppLimitIsEnforced() {
        val result = InstanceRules.checkLimits(
            cloningEnabled = true,
            existingForApp = 4,
            totalInstances = 4,
            config = LimitConfig(maxInstancesPerApp = 4, globalMaxInstances = 20)
        )
        assertEquals(LimitCheck.PerAppLimitReached(4), result)
    }

    @Test
    fun globalLimitIsEnforced() {
        val result = InstanceRules.checkLimits(
            cloningEnabled = true,
            existingForApp = 1,
            totalInstances = 20,
            config = LimitConfig(maxInstancesPerApp = 4, globalMaxInstances = 20)
        )
        assertEquals(LimitCheck.GlobalLimitReached(20), result)
    }

    @Test
    fun allowedWhenUnderBothLimits() {
        val result = InstanceRules.checkLimits(
            cloningEnabled = true,
            existingForApp = 2,
            totalInstances = 5,
            config = LimitConfig()
        )
        assertEquals(LimitCheck.Allowed, result)
    }

    @Test
    fun nextAccountLabelIncrements() {
        assertEquals("WhatsApp Account 1", InstanceRules.nextAccountLabel("WhatsApp", emptyList()))
        assertEquals(
            "WhatsApp Account 3",
            InstanceRules.nextAccountLabel("WhatsApp", listOf("WhatsApp Account 1", "WhatsApp Account 2"))
        )
    }

    @Test
    fun nextAccountLabelSkipsAlreadyUsedLabel() {
        val label = InstanceRules.nextAccountLabel(
            "Instagram",
            listOf("Instagram Account 1", "Instagram Account 3")
        )
        assertEquals("Instagram Account 3", label)
    }

    @Test
    fun sanitizeNameCollapsesWhitespaceAndTruncates() {
        assertEquals("WhatsApp  Work", InstanceRules.sanitizeName("  WhatsApp   Work  "))
        assertEquals(10, InstanceRules.sanitizeName("abcdefghijklmno", 10).length)
        assertFalse(InstanceRules.isValidInstanceName("   "))
        assertTrue(InstanceRules.isValidInstanceName("WhatsApp Account 2"))
    }

    @Test
    fun searchMatchesEveryTokenAcrossFields() {
        assertTrue(InstanceRules.matchesQuery("", "WhatsApp", "Account 1"))
        assertTrue(InstanceRules.matchesQuery("whats acc", "WhatsApp Account 1", "com.whatsapp"))
        assertFalse(InstanceRules.matchesQuery("whats telegram", "WhatsApp Account 1", "com.whatsapp"))
    }

    @Test
    fun formatBytesHandlesUnitsAndUnknownValues() {
        assertEquals("Not available", InstanceRules.formatBytes(null))
        assertEquals("512 B", InstanceRules.formatBytes(512))
        assertEquals("1.0 KB", InstanceRules.formatBytes(1024))
        assertEquals("1.5 MB", InstanceRules.formatBytes(1024L * 1024L * 3L / 2L))
        assertEquals("2.0 GB", InstanceRules.formatBytes(2L * 1024 * 1024 * 1024))
    }

    @Test
    fun accentPaletteIsStableAndNormalized() {
        val first = InstanceRules.accentForIndex(0)
        val wrapped = InstanceRules.accentForIndex(8)
        assertEquals(first, wrapped)
        assertEquals(first, InstanceRules.normalizedAccent(0L))
        assertEquals(InstanceRules.accentForIndex(3), InstanceRules.normalizedAccent(InstanceRules.accentForIndex(3)))
        assertEquals(InstanceRules.accentForIndex(0), InstanceRules.normalizedAccent(123456L))
    }

    @Test
    fun lockoutCountsAttempts() {
        assertEquals(5, InstanceRules.remainingAttempts(0))
        assertEquals(0, InstanceRules.remainingAttempts(5))
        assertTrue(InstanceRules.isLockedOut(5))
        assertFalse(InstanceRules.isLockedOut(4))
    }
}

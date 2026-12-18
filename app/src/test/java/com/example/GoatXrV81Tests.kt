package com.example

import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.ProtectFailureContext
import com.example.data.model.ProtocolType
import com.example.data.model.SocketProtectionException
import com.example.data.repository.FileCenterPolicy
import com.example.data.repository.HallOfFameCatalog
import com.example.data.repository.ZipFileInspector
import com.example.data.repository.ZipInspectionResult
import com.example.i18n.AppLanguage
import com.example.i18n.GoatStringsRegistry
import com.example.util.HallOfFameShareCardGenerator
import com.example.vpn.SocketFdInitializer
import com.example.vpn.VpnEngineCapabilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.Socket
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class GoatXrV81Tests {

    @Test
    fun `socket fd initializer allocates unconnected tcp fd and protect failure context preserves diagnostics`() {
        val socket = Socket()
        try {
            val fdReady = SocketFdInitializer.ensureTcpFd(socket, 2000)
            assertTrue(fdReady)
            assertFalse(socket.isConnected)
            assertFalse(socket.isClosed)
        } finally {
            runCatching { socket.close() }
        }

        val ctx = ProtectFailureContext(
            stage = "PROXY_TESTER_HANDSHAKE",
            apiLevel = 35,
            serviceLifecycleState = "TUN_ESTABLISHED",
            preparePending = false,
            tunEstablished = true,
            fdAllocated = true,
            socketConnectedBeforeProtect = false,
            socketClosed = false
        )
        val ex = SocketProtectionException("VpnService.protect() returned false", protectContext = ctx)
        assertNotNull(ex.protectContext)
        assertEquals("PROXY_TESTER_HANDSHAKE", ex.protectContext?.stage)
        assertTrue(ex.protectContext?.fdAllocated == true)
    }

    @Test
    fun `all 24 connection error categories define V8 diagnostic codes and localized strings exist`() {
        assertEquals(24, ConnectionErrorCategory.entries.size)
        ConnectionErrorCategory.entries.forEach { category ->
            assertTrue(
                "Invalid V8 diagnostic code for ${category.name}: ${category.v8DiagnosticCode}",
                category.v8DiagnosticCode.isNotBlank() && category.v8DiagnosticCode.matches(Regex("[A-Z0-9_]+"))
            )
        }

        val tr = GoatStringsRegistry.resolve(AppLanguage.TR)
        val en = GoatStringsRegistry.resolve(AppLanguage.EN)
        assertTrue(tr.v81.connectedExitIpUnverified.isNotBlank())
        assertTrue(en.v81.connectedExitIpUnverified.isNotBlank())
        assertTrue(en.v81.expDisclosureExactText.startsWith("APP CONVERT — EXPERIMENTAL FEATURE"))
        assertEquals("I UNDERSTAND", en.v81.expBtnIUnderstand)
        assertEquals("USE STANDARD PROXY INSTEAD", en.v81.expBtnUseStandard)
        assertEquals("CANCEL", en.v81.expBtnCancel)
    }

    @Test
    fun `hall of fame catalog defines all 7 tiers in ascending threshold order with neutral mode support`() {
        val tiers = HallOfFameCatalog.TIERS
        assertEquals(7, tiers.size)
        assertEquals(
            listOf(
                "Arpa Çırağı",
                "Şarap Ustası",
                "Viski Lordu",
                "Süper Ayyaş Kahramanı",
                "Müptezello",
                "GoatXr Efsanesi",
                "Boynuzlu Efsane"
            ),
            tiers.map { it.title }
        )
        assertEquals(
            listOf(1L, 7200L, 18000L, 36000L, 180000L, 540000L, 1800000L),
            tiers.map { it.thresholdSeconds }
        )

        // Neutral mode replaces themed titles cleanly
        assertEquals("First Verified Connection", tiers[0].resolveDisplayTitle(useNeutral = true, AppLanguage.EN))
        assertEquals("Arpa Çırağı", tiers[0].resolveDisplayTitle(useNeutral = false, AppLanguage.EN))

        // Zero sessions unlocks nothing
        val emptyEval = HallOfFameCatalog.evaluateAchievements(
            totalVerifiedSeconds = 0L,
            verifiedSessionCount = 0,
            persistedProgress = emptyMap()
        )
        assertEquals(0, emptyEval.tiers.count { it.unlocked })
        assertEquals("ARPA_CIRAGI", emptyEval.nextLocked?.spec?.id)

        // 11 hours with 3 sessions unlocks first 4 tiers (1st, 2h, 5h, 10h)
        val midEval = HallOfFameCatalog.evaluateAchievements(
            totalVerifiedSeconds = 11L * 3600L,
            verifiedSessionCount = 3,
            persistedProgress = emptyMap()
        )
        assertEquals(4, midEval.tiers.count { it.unlocked })
        assertEquals("SUPER_AYYAS_KAHRAMANI", midEval.highestUnlocked?.spec?.id)
        assertEquals("MUPTEZELLO", midEval.nextLocked?.spec?.id)
    }

    @Test
    fun `share card nickname sanitizer strips ipv4 literals and control chars`() {
        val cleaned = HallOfFameShareCardGenerator.sanitizeNickname("  Goat\nHero 203.0.113.99  ")
        assertFalse(cleaned.contains("203.0.113.99"))
        assertFalse(cleaned.contains("\n"))
        assertTrue(cleaned.contains("GoatHero"))
    }

    @Test
    fun `file center policy and zip inspector block zip slip nested archives executables and zip bombs`() {
        assertEquals(
            setOf("pdf", "png", "jpg", "jpeg", "txt", "csv", "zip"),
            FileCenterPolicy.ALLOWED_ATTACHMENT_EXTENSIONS
        )
        assertEquals(
            setOf("ovpn", "conf", "json", "txt", "wg"),
            FileCenterPolicy.ALLOWED_CONFIG_EXTENSIONS
        )
        assertEquals(64, FileCenterPolicy.sha256Hex("goatxr".toByteArray()).length)

        // 1. Safe ZIP
        val safeZip = buildZipBytes(
            "docs/readme.txt" to "Hello GoatXr".toByteArray(),
            "metrics.csv" to "a,b\n1,2\n".toByteArray()
        )
        val safeRes = ZipFileInspector.inspectZipBytes(safeZip)
        assertTrue("Expected Safe ZIP, got $safeRes", safeRes is ZipInspectionResult.Safe)
        assertEquals(2, (safeRes as ZipInspectionResult.Safe).entries.size)

        // 2. Zip-Slip traversal
        val slipZip = buildZipBytes("../../evil.txt" to "pwn".toByteArray())
        val slipRes = ZipFileInspector.inspectZipBytes(slipZip)
        assertTrue(slipRes is ZipInspectionResult.Blocked)

        // 3. Blocked executable (.apk) inside ZIP
        val apkZip = buildZipBytes("payload.apk" to "fakeapk".toByteArray())
        val apkRes = ZipFileInspector.inspectZipBytes(apkZip)
        assertTrue(apkRes is ZipInspectionResult.Blocked)

        // 4. Nested .zip inside ZIP
        val nestedZip = buildZipBytes("inner.zip" to safeZip)
        val nestedRes = ZipFileInspector.inspectZipBytes(nestedZip)
        assertTrue(nestedRes is ZipInspectionResult.Blocked)

        // 5. Zip bomb (> 32 entries)
        val manyEntries = (1..35).map { "file_$it.txt" to "ok".toByteArray() }.toTypedArray()
        val bombZip = buildZipBytes(*manyEntries)
        val bombRes = ZipFileInspector.inspectZipBytes(bombZip)
        assertTrue(bombRes is ZipInspectionResult.Blocked)
    }

    @Test
    fun `vpn engine capabilities validate dns literals mtu presets and android q system proxy relay`() {
        assertTrue(VpnEngineCapabilities.isValidDnsIpLiteral("1.1.1.1"))
        assertTrue(VpnEngineCapabilities.isValidDnsIpLiteral("2606:4700:4700::1111"))
        assertFalse(VpnEngineCapabilities.isValidDnsIpLiteral("not-an-ip"))
        assertTrue(VpnEngineCapabilities.isValidMtuPreset(1420))
        assertFalse(VpnEngineCapabilities.isValidMtuPreset(9000))
        assertTrue(VpnEngineCapabilities.supportsSystemTunRelay(ProtocolType.HTTP, 35))
        assertFalse(VpnEngineCapabilities.supportsSystemTunRelay(ProtocolType.SOCKS5, 35))
        assertFalse(VpnEngineCapabilities.supportsSystemTunRelay(ProtocolType.HTTP, 28))
    }

    private fun buildZipBytes(vararg entries: Pair<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, data) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}

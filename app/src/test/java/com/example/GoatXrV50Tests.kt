package com.example

import com.example.data.local.ConnectionLabDefaults
import com.example.data.local.IpRoutingPreference
import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.ConnectionErrorClassifier
import com.example.data.model.DiagnosticRedactor
import com.example.data.model.DnsMode
import com.example.data.model.MarketplaceCategory
import com.example.data.model.MarketplaceInquiryDoc
import com.example.data.model.MarketplaceListingDoc
import com.example.data.model.ProtocolType
import com.example.data.model.SocketProtectionException
import com.example.data.model.VpsSpecInput
import com.example.data.remote.DatabaseQueryGuard
import com.example.data.remote.DbOperationSafety
import com.example.data.remote.LinuxPackageFamily
import com.example.data.remote.RdpEngineAdapter
import com.example.data.remote.RemotePathUtils
import com.example.data.remote.SshClientManager
import com.example.data.remote.SshHostKeyVerifier
import com.example.data.remote.WebHostingStudioRepository
import com.example.i18n.AppLanguage
import com.example.i18n.GoatStringsRegistry
import com.example.vpn.DnsCircumventionResolver
import com.example.vpn.TunEngineAdapter
import com.example.vpn.TunnelEngineKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoatXrV50Tests {

    @Test
    fun `diagnostic redactor strips private keys passwords tokens and uri credentials`() {
        val raw = """
            ssh://alice:SuperSecret99@203.0.113.10:22
            Authorization: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.token
            password=MyDbPassword! passphrase=UnlockMe
            -----BEGIN OPENSSH PRIVATE KEY-----
            b3BlbnNzaC1rZXktdjEAAAAABG5vbmU=
            -----END OPENSSH PRIVATE KEY-----
        """.trimIndent()

        val redacted = DiagnosticRedactor.redact(raw)

        assertFalse(redacted.contains("SuperSecret99"))
        assertFalse(redacted.contains("eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9"))
        assertFalse(redacted.contains("MyDbPassword"))
        assertFalse(redacted.contains("UnlockMe"))
        assertFalse(redacted.contains("b3BlbnNzaC1rZXktdjE"))
        assertTrue(redacted.contains("[REDACTED]"))
        assertTrue(redacted.contains("[REDACTED_PRIVATE_KEY]"))
    }

    @Test
    fun `error classifier covers V5 socket protection and 24 categories with recovery actions`() {
        assertEquals(24, ConnectionErrorCategory.entries.size)

        val sockDiag = ConnectionErrorClassifier.classify(
            throwable = SocketProtectionException("VpnService.protect() failed")
        )
        assertEquals(ConnectionErrorCategory.SOCKET_PROTECTION_FAILURE, sockDiag.category)

        val mtuDiag = ConnectionErrorClassifier.classify(isMtuIssue = true, detail = "MTU packet dropped")
        assertEquals(ConnectionErrorCategory.MTU_PACKET_SIZE_ISSUE, mtuDiag.category)

        val revokedDiag = ConnectionErrorClassifier.classify(isVpnPermissionRevoked = true)
        assertEquals(ConnectionErrorCategory.VPN_PERMISSION_REVOKED, revokedDiag.category)

        for (category in ConnectionErrorCategory.entries) {
            assertTrue(category.localizedTitle(AppLanguage.TR).isNotBlank())
            assertTrue(category.localizedTitle(AppLanguage.EN).isNotBlank())
            assertTrue(category.localizedRecommendedAction(AppLanguage.TR).isNotBlank())
            assertTrue(category.localizedRecommendedAction(AppLanguage.EN).isNotBlank())
        }
    }

    @Test
    fun `dns circumvention resolver builds DoH DoT UDP chain and fails fast on false VpnService protect`() {
        val fullChain = DnsCircumventionResolver.buildResolutionChain(
            primaryDnsIp = "1.1.1.1",
            secondaryDnsIp = "8.8.8.8",
            preferredMode = DnsMode.DOH_CONFIGURED,
            dohUrl = "https://cloudflare-dns.com/dns-query",
            fallbackChainEnabled = true
        )
        assertTrue(fullChain.any { it.mode == DnsMode.DOH_CONFIGURED })
        assertTrue(fullChain.any { it.mode == DnsMode.DOT_CONFIGURED })
        assertTrue(fullChain.any { it.mode == DnsMode.STANDARD_DNS })

        val isolatedChain = DnsCircumventionResolver.buildResolutionChain(
            primaryDnsIp = "8.8.8.8",
            secondaryDnsIp = "",
            preferredMode = DnsMode.STANDARD_DNS,
            dohUrl = "",
            fallbackChainEnabled = false
        )
        assertEquals(1, isolatedChain.size)
        assertEquals(DnsMode.STANDARD_DNS, isolatedChain.first().mode)

        val query = DnsCircumventionResolver.buildDnsQueryPacket("example.com")
        assertTrue(query.size > 12)
        assertEquals(0, DnsCircumventionResolver.extractAnswerCount(query))
        assertEquals(0, DnsCircumventionResolver.extractResponseCode(query))

        // Security invariant: if VpnService.protect() returns false, resolver throws SocketProtectionException
        // and never falls back to an unprotected socket.
        val udpChain = listOf(
            DnsCircumventionResolver.trustedCircumventionChain.last { it.mode == DnsMode.STANDARD_DNS }
        )
        var thrown: Throwable? = null
        try {
            DnsCircumventionResolver.resolveWireQuery(
                dnsPayload = query,
                chain = udpChain,
                datagramProtector = { false }
            )
        } catch (e: Throwable) {
            thrown = e
        }
        assertTrue("Expected SocketProtectionException, got $thrown", thrown is SocketProtectionException)
    }

    @Test
    fun `connection lab defaults and tun adapter report honest engine status`() {
        assertEquals(1420, ConnectionLabDefaults.sanitizeMtu(1420))
        assertEquals(ConnectionLabDefaults.DEFAULT_MTU_PRESET, ConnectionLabDefaults.sanitizeMtu(9999))
        assertEquals(3, IpRoutingPreference.entries.size)

        val httpReport = TunEngineAdapter.inspectCapability(ProtocolType.HTTPS, sdkInt = 35)
        assertTrue(httpReport.supportsScopedHttpProxy)
        assertTrue(httpReport.supportsProtectedDnsRelay)
        assertEquals(TunnelEngineKind.SCOPED_HTTP_PROXY_PLUS_PROTECTED_DNS, httpReport.engineKind)

        val wgReport = TunEngineAdapter.inspectCapability(ProtocolType.WIREGUARD, sdkInt = 35)
        assertFalse(wgReport.isNativeEngineInstalled)
        assertFalse(wgReport.supportsFullDeviceTcp)
        assertTrue(wgReport.honestStatusMessage(AppLanguage.EN).contains("not linked", ignoreCase = true))
    }

    @Test
    fun `remote path utils enforce POSIX safety clamp traversal and shell quote safely`() {
        assertEquals("index.php", RemotePathUtils.validateSingleFileName(" index.php "))
        assertEquals("/var/www/html", RemotePathUtils.normalizeRemotePath("/var/www/../www/html"))
        assertEquals("/etc", RemotePathUtils.normalizeRemotePath("/../../../../etc"))
        assertEquals("/etc", RemotePathUtils.normalizeRemotePath("/../../etc"))
        assertEquals("/", RemotePathUtils.normalizeRemotePath("/var/../../.."))
        assertEquals("/var/www/index.php", RemotePathUtils.joinRemotePath("/var/www", "index.php"))
        assertEquals(493, RemotePathUtils.validateOctalChmod("755"))
        assertEquals("'hello'\"'\"'world'", RemotePathUtils.shellSingleQuote("hello'world"))

        assertTrue(runCatching { RemotePathUtils.validateSingleFileName("../secret") }.isFailure)
        assertTrue(runCatching { RemotePathUtils.validateSingleFileName("dir/file") }.isFailure)
        assertTrue(runCatching { RemotePathUtils.validateOctalChmod("999") }.isFailure)
        assertTrue(runCatching { RemotePathUtils.normalizeRemotePath("/var/\u0000bad") }.isFailure)
    }

    @Test
    fun `ssh host key verifier computes stable fingerprints and assesses command risks`() {
        val fp1 = SshHostKeyVerifier.computeSha256Fingerprint("host-key-v1".toByteArray())
        val fp2 = SshHostKeyVerifier.computeSha256Fingerprint("host-key-v1".toByteArray())
        val fpOther = SshHostKeyVerifier.computeSha256Fingerprint("host-key-v2".toByteArray())
        assertTrue(fp1.startsWith("SHA256:"))
        assertEquals(fp1, fp2)
        assertFalse(fp1 == fpOther)
        assertEquals("myserver.example.com:2222", SshHostKeyVerifier.hostPortKey(" MyServer.Example.COM ", 2222))

        val safeCmd = SshClientManager.assessCommandRisk("uname -a && free -h")
        assertFalse(safeCmd.requiresSudo)
        assertFalse(safeCmd.isDestructive)

        val sudoCmd = SshClientManager.assessCommandRisk("sudo systemctl restart apache2")
        assertTrue(sudoCmd.requiresSudo)
        assertFalse(sudoCmd.isDestructive)

        val destructiveCmd = SshClientManager.assessCommandRisk("sudo rm -rf /var/www/html")
        assertTrue(destructiveCmd.requiresSudo)
        assertTrue(destructiveCmd.isDestructive)
    }

    @Test
    fun `database query guard enforces bounded selects blocks stacked statements and validates identifiers`() {
        val readRes = DatabaseQueryGuard.inspectSql("SELECT id, email FROM users")
        assertTrue(readRes.isSingleStatement)
        assertEquals(DbOperationSafety.SAFE_READ, readRes.safety)
        assertEquals("SELECT id, email FROM users LIMIT 100", readRes.boundedSql)

        val cappedRes = DatabaseQueryGuard.inspectSql("SELECT * FROM logs LIMIT 5000")
        assertEquals("SELECT * FROM logs LIMIT 100", cappedRes.boundedSql)

        val stackedRes = DatabaseQueryGuard.inspectSql("SELECT * FROM users; DROP TABLE users")
        assertFalse(stackedRes.isSingleStatement)
        assertNotNull(stackedRes.errorReason)

        val dropRes = DatabaseQueryGuard.inspectSql("DROP TABLE sessions")
        assertEquals(DbOperationSafety.DESTRUCTIVE_REQUIRES_CONFIRM, dropRes.safety)

        val insertRes = DatabaseQueryGuard.inspectSql("INSERT INTO notes (body) VALUES ('ok')")
        assertEquals(DbOperationSafety.MUTATION_REQUIRES_UNLOCK, insertRes.safety)

        assertEquals("user_orders_2025", DatabaseQueryGuard.validateIdentifier("user_orders_2025"))
        assertTrue(runCatching { DatabaseQueryGuard.validateIdentifier("users; DROP TABLE x") }.isFailure)
        assertEquals("{\"status\": \"ACTIVE\"}", DatabaseQueryGuard.validateMongoFilterJson("{status: 'ACTIVE'}"))
        assertTrue(runCatching { DatabaseQueryGuard.validateMongoFilterJson("{bad json") }.isFailure)
    }

    @Test
    fun `web hosting studio parses distro builds install plans validates domains and computes diffs`() {
        val sep = "___GOATXR_WEB___"
        val sampleOut = listOf(
            "ID=ubuntu\nPRETTY_NAME=\"Ubuntu 24.04 LTS\"",
            "SUDO_OK",
            "NONE\ninactive",
            "NONE",
            "",
            "NONE\ninactive",
            ""
        ).joinToString("\n$sep\n")

        val inspection = WebHostingStudioRepository.parseInspectionOutput(sampleOut, sep)
        assertEquals("ubuntu", inspection.osId)
        assertEquals(LinuxPackageFamily.DEBIAN_APT, inspection.packageFamily)
        assertTrue(inspection.hasPasswordlessSudo)
        assertFalse(inspection.apacheInstalled)
        assertFalse(inspection.phpInstalled)

        val plan = WebHostingStudioRepository.buildInstallationPlan(inspection)
        assertTrue(plan.steps.any { it.command.contains("apt-get install") && it.command.contains("apache2") })
        assertTrue(plan.steps.all { it.requiresSudo })

        assertEquals("app.example.com", WebHostingStudioRepository.validateDomain(" App.Example.COM "))
        assertTrue(runCatching { WebHostingStudioRepository.validateDomain("bad domain; rm -rf /") }.isFailure)

        val vhost = WebHostingStudioRepository.buildApacheVhostConfig("app.example.com", "/var/www/app")
        assertTrue(vhost.contains("ServerName app.example.com"))
        assertTrue(vhost.contains("DocumentRoot /var/www/app"))

        assertTrue(WebHostingStudioRepository.isSupportedCodeExtension("/var/www/html/index.php"))
        assertTrue(WebHostingStudioRepository.isSupportedCodeExtension("/var/www/html/.htaccess"))
        assertFalse(WebHostingStudioRepository.isSupportedCodeExtension("/var/www/html/archive.tar.gz"))

        val diff = WebHostingStudioRepository.computeLineDiffSummary("line1\nline2", "line1\nline3\nline4")
        assertEquals(1, diff.removedLines)
        assertEquals(2, diff.addedLines)
    }

    @Test
    fun `rdp adapter honestly reports missing native engine and V5 marketplace models contain zero secrets`() {
        val rdpCap = RdpEngineAdapter.inspectCapability()
        assertFalse(rdpCap.isNativeEngineInstalled)
        assertTrue(rdpCap.supportedResolutions.contains("1920x1080"))

        assertTrue(MarketplaceCategory.VPS_VDS.protocols.containsAll(listOf("VPS", "VDS", "SSH", "RDP")))
        val vpsSpec = VpsSpecInput(cpuCores = 4, ramGb = 8, storageGb = 120)
        assertEquals("KVM", vpsSpec.virtualizationType)

        val listingFields = MarketplaceListingDoc::class.java.declaredFields.map { it.name }
        assertFalse(listingFields.any { it.contains("password", ignoreCase = true) })
        assertFalse(listingFields.any { it.contains("secret", ignoreCase = true) })
        assertFalse(listingFields.any { it.contains("encryptedConfigPayload", ignoreCase = true) })

        val inquiry = MarketplaceInquiryDoc(
            listingId = "lst_1",
            buyerId = "buyer_1",
            sellerId = "seller_1",
            message = "Does this KVM node include IPv6?"
        )
        assertEquals("OPEN", inquiry.status)
    }

    @Test
    fun `V5 localization covers serverLab and ecosystem bundles in both Turkish and English`() {
        for (lang in listOf(AppLanguage.TR, AppLanguage.EN)) {
            val strings = GoatStringsRegistry.resolve(lang)
            assertTrue(strings.serverLab.labTitle.isNotBlank())
            assertTrue(strings.serverLab.openSourceSectionTitle.isNotBlank())
            assertTrue(strings.ecosystem.hubTitle.isNotBlank())
            assertTrue(strings.ecosystem.dbTitle.isNotBlank())
            assertTrue(strings.ecosystem.hostTitle.isNotBlank())
            assertTrue(strings.ecosystem.mktCpuLabel.isNotBlank())
            assertTrue(strings.ecosystem.mktInquiriesTitle.isNotBlank())
        }
    }
}

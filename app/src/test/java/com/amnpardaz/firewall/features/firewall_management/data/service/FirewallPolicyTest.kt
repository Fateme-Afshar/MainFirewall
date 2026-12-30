package com.amnpardaz.firewall.features.firewall_management.data.service

import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class FirewallPolicyTest {

    private fun app(
        uid: Int = 10_123,
        packageName: String = "com.example.app",
        wifiAllowed: Boolean = true,
        mobileDataAllowed: Boolean = true
    ) = AppInformationModel(
        uid = uid,
        appName = "App",
        packageName = packageName,
        totalInternetUsage = 0L,
        internetUsageAfterFirewall = 0L,
        mobileDataAllowed = mobileDataAllowed,
        wifiAllowed = wifiAllowed
    )

    private val wifi = NetworkState(wifi = true, metered = false, connected = true)
    private val mobile = NetworkState(wifi = false, metered = true, connected = true)
    private val offline = NetworkState(wifi = false, metered = false, connected = false)

    private fun rule(block: Boolean, time: Long = 1_000L, ttl: Long = FirewallPolicy.FILTER_TTL_MS) =
        IPRule(IPKey(4, 6, 443, 10_123), "8.8.8.8", block, time, ttl)

    private fun decision(
        ownUid: Int = 50_000,
        version: Int = 4,
        protocol: Int = 6,
        dport: Int = 443,
        daddr: String = "8.8.8.8",
        uid: Int = 10_123,
        apps: Map<Int, AppInformationModel> = mapOf(10_123 to app()),
        resolveAppByUid: (Int) -> AppInformationModel? = { null },
        blockAllDestinations: Boolean = false,
        ipFilters: Map<IPKey, Map<InetAddress, IPRule>> = emptyMap(),
        networkState: () -> NetworkState = { wifi },
        nowMillis: () -> Long = { 2_000L }
    ) = FirewallPolicy.checkPacketAllowed(
        ownUid = ownUid,
        version = version,
        protocol = protocol,
        dport = dport,
        daddr = daddr,
        uid = uid,
        appSettingsByUid = apps,
        resolveAppByUid = resolveAppByUid,
        blockAllDestinations = blockAllDestinations,
        ipFilters = ipFilters,
        currentNetworkState = networkState,
        nowMillis = nowMillis
    )

    // --- Decision order: self -> system -> block-all -> IP rule -> unknown app -> network ---

    @Test
    fun ownAppIsAlwaysAllowed() {
        assertTrue(
            decision(
                ownUid = 10_123,
                uid = 10_123,
                apps = emptyMap(),
                blockAllDestinations = true,
                networkState = { offline }
            )
        )
    }

    @Test
    fun unknownSystemUidIsAllowedEvenWithBlockAllAndNoNetwork() {
        assertTrue(
            decision(
                uid = 1000,
                apps = emptyMap(),
                blockAllDestinations = true,
                networkState = { offline }
            )
        )
    }

    @Test
    fun knownSystemUidIsStillSubjectToBlockAll() {
        assertFalse(
            decision(
                uid = 1000,
                apps = mapOf(1000 to app(uid = 1000)),
                blockAllDestinations = true
            )
        )
    }

    @Test
    fun blockAllOverridesAllowedApp() {
        assertFalse(decision(blockAllDestinations = true))
    }

    @Test
    fun unknownUserAppIsBlocked() {
        assertFalse(decision(uid = 10_999, apps = emptyMap()))
    }

    @Test
    fun appResolvedByUidFallbackIsUsed() {
        assertTrue(
            decision(
                uid = 10_123,
                apps = emptyMap(),
                resolveAppByUid = { app(uid = 10_123) }
            )
        )
    }

    @Test
    fun networkFlagsDecideWhenNoIpRuleExists() {
        val wifiOnly = app(wifiAllowed = true, mobileDataAllowed = false)
        val mobileOnly = app(wifiAllowed = false, mobileDataAllowed = true)
        val both = app()

        assertTrue(decision(apps = mapOf(10_123 to wifiOnly), networkState = { wifi }))
        assertFalse(decision(apps = mapOf(10_123 to wifiOnly), networkState = { mobile }))
        assertFalse(decision(apps = mapOf(10_123 to mobileOnly), networkState = { wifi }))
        assertTrue(decision(apps = mapOf(10_123 to mobileOnly), networkState = { mobile }))
        assertTrue(decision(apps = mapOf(10_123 to both), networkState = { wifi }))
        assertTrue(decision(apps = mapOf(10_123 to both), networkState = { mobile }))
        assertFalse(decision(apps = mapOf(10_123 to both), networkState = { offline }))
    }

    @Test
    fun invalidDestinationFallsBackToNetworkRule() {
        assertFalse(
            decision(
                daddr = "999.1.1.1",
                apps = mapOf(10_123 to app(wifiAllowed = false))
            )
        )
    }

    // --- Per-UID IP rules ---

    @Test
    fun exactPortIpRuleBlocksAndOverridesAllowedApp() {
        val address = InetAddress.getByName("8.8.8.8")
        val filters = mapOf(IPKey(4, 6, 443, 10_123) to mapOf(address to rule(block = true)))

        assertFalse(decision(ipFilters = filters))
        assertTrue(decision(dport = 80, ipFilters = filters))
        assertTrue(decision(daddr = "1.1.1.1", ipFilters = filters))
    }

    @Test
    fun portZeroIpRuleMatchesAnyPortForTcpAndUdp() {
        val address = InetAddress.getByName("8.8.8.8")
        val filters = mapOf(IPKey(4, 17, 0, 10_123) to mapOf(address to rule(block = true)))

        assertFalse(decision(protocol = 17, dport = 53, ipFilters = filters))
        assertFalse(decision(protocol = 17, dport = 443, ipFilters = filters))
        assertTrue(decision(protocol = 6, dport = 53, ipFilters = filters))
    }

    @Test
    fun nonTcpUdpKeysNormalizePortToZero() {
        val key = IPKey(4, 1, 443, 10_123)
        assertEquals(0, key.dport)
        assertEquals(IPKey(4, 1, 0, 10_123), key)
        assertEquals(IPKey(4, 1, 0, 10_123).hashCode(), key.hashCode())

        val tcpKey = IPKey(4, 6, 443, 10_123)
        assertEquals(443, tcpKey.dport)
        assertNotEquals(IPKey(4, 6, 80, 10_123), tcpKey)
    }

    @Test
    fun expiredIpRuleIsIgnored() {
        val address = InetAddress.getByName("8.8.8.8")
        val filters = mapOf(IPKey(4, 6, 0, 10_123) to mapOf(address to rule(block = true)))

        assertFalse(decision(ipFilters = filters, nowMillis = { 2_000L }))
        // IPRule expires after time + 2 * FILTER_TTL_MS (14 days).
        assertTrue(decision(ipFilters = filters, nowMillis = { 2_000_000_000L }))
    }

    @Test
    fun ipRuleCanExplicitlyAllowOnBlockedNetwork() {
        val address = InetAddress.getByName("8.8.8.8")
        val filters = mapOf(IPKey(4, 6, 0, 10_123) to mapOf(address to rule(block = false)))

        assertTrue(
            decision(
                apps = mapOf(10_123 to app(wifiAllowed = false)),
                ipFilters = filters
            )
        )
    }

    @Test
    fun ipRuleExpirationCanBeRefreshed() {
        val ipRule = rule(block = true, time = 1_000L, ttl = 100L)
        assertTrue(ipRule.isExpired(1_250L))
        ipRule.updateExpires(1_200L, 100L)
        assertFalse(ipRule.isExpired(1_250L))
        assertTrue(ipRule.isExpired(1_401L))
    }

    // --- Pure helpers ---

    @Test
    fun blockedIpParsingSkipsBlockAllAndInvalidEntries() {
        val invalid = mutableListOf<String>()
        val parsed = FirewallPolicy.parseBlockedIps(
            setOf("0.0.0.0", "8.8.8.8", "2001:4860:4860::8888", "999.1.1.1", "256.0.0.1"),
            onInvalidIp = { invalid += it }
        )

        assertEquals(2, parsed.size)
        assertEquals(InetAddress.getByName("8.8.8.8"), parsed["8.8.8.8"])
        assertEquals(
            InetAddress.getByName("2001:4860:4860::8888"),
            parsed["2001:4860:4860::8888"]
        )
        assertEquals(setOf("999.1.1.1", "256.0.0.1"), invalid.toSet())
    }

    @Test
    fun appsFingerprintTracksOnlyDecisionRelevantFields() {
        val a = app()
        val sameUsage = a.copy(totalInternetUsage = 999L, internetUsageAfterFirewall = 888L)
        val differentWifi = a.copy(wifiAllowed = false)
        val differentMobile = a.copy(mobileDataAllowed = false)

        assertEquals(FirewallPolicy.appsFingerprint(listOf(a)), FirewallPolicy.appsFingerprint(listOf(sameUsage)))
        assertNotEquals(FirewallPolicy.appsFingerprint(listOf(a)), FirewallPolicy.appsFingerprint(listOf(differentWifi)))
        assertNotEquals(FirewallPolicy.appsFingerprint(listOf(a)), FirewallPolicy.appsFingerprint(listOf(differentMobile)))
        assertEquals(
            FirewallPolicy.appsFingerprint(listOf(a, differentWifi)),
            FirewallPolicy.appsFingerprint(listOf(a, differentWifi))
        )
        assertNotEquals(
            FirewallPolicy.appsFingerprint(listOf(a, differentWifi)),
            FirewallPolicy.appsFingerprint(listOf(differentWifi, a))
        )
    }

    @Test
    fun notificationTextFormatsCountersAndTraffic() {
        val text = FirewallPolicy.buildTrafficNotificationText(
            analyzed = 120L,
            allowed = 100L,
            blocked = 20L,
            bytes = 1_610_612_736L // 1.50 GB
        )

        assertEquals(
            """
            Analyzed: 120 checks
            Allowed: 100 checks
            Blocked: 20 checks
            Traffic: 1.50 GB
            """.trimIndent(),
            text
        )
    }

    @Test
    fun revokeGuardFiltersStaleAndMissingTunnelEvents() {
        assertTrue(FirewallPolicy.shouldIgnoreRevoke(0L, nowElapsedRealtime = 10_000L, settleMs = 2_000L))
        assertTrue(FirewallPolicy.shouldIgnoreRevoke(9_000L, nowElapsedRealtime = 10_000L, settleMs = 2_000L))
        assertFalse(FirewallPolicy.shouldIgnoreRevoke(5_000L, nowElapsedRealtime = 10_000L, settleMs = 2_000L))
    }
}

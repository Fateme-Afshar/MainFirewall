# Firewall Service Test Cases

This document is the dedicated test specification for the service layer
(`FirewallVpnService`, `FirewallPolicy`, `PendingUsageTracker`,
`LiveTrafficCalculator`) and the native traffic counter it consumes.

Related documents: `docs/test-cases.md` (full manual suite),
`docs/automated-tests.md` (all JUnit classes, including the pure-logic cases
`UT-BF-*`, `UT-IPV-*`, `UT-UG-*`, `UT-AS-*`),
`docs/firewall-architecture.md` (service design).

---

## 1. Scope and testability boundary

`FirewallVpnService` extends Android's `VpnService` and hosts the native
NetGuard engine over JNI. Android-bound parts (TUN fd, `VpnService.Builder`,
notification manager, JNI calls, coroutine lifecycle) cannot run on the JVM.
The deterministic logic was therefore extracted into pure helper classes that
the service delegates to:

| Component | Responsibility | Test type |
|---|---|---|
| `FirewallPolicy` | Packet decision order, IP filter keys/rules, blocked-IP parsing, apps fingerprint, notification text, `onRevoke` guard | JVM unit |
| `PendingUsageTracker` | Per-package usage deltas, flush-on-success accounting | JVM unit |
| `LiveTrafficCalculator` | Native counter → live session traffic delta, overflow/reset guard | JVM unit |
| `formatBytes()` | Byte formatting (B/KB/MB/GB) | JVM unit |
| `libnetguard` C engine | Session counters, `jni_get_traffic()`, mutex-protected session list | Native harness + device |
| `FirewallVpnService` | Tunnel lifecycle, JNI callbacks, foreground notification, DataStore/Room collectors | Manual device |

### Regression background: irrational GB traffic values

`jni_get_traffic()` returns `ctx->traffic + sum(session.sent + session.received)`.
`block_udp()` used `ng_malloc()` for `UDP_BLOCKED` sessions and never initialized
`udp.sent` / `udp.received`, so every blocked UDP packet inserted heap garbage
(often tens or hundreds of GB) into the traffic sum for up to `UDP_KEEP_TIMEOUT`
(60 s). Two concurrency bugs could also corrupt the value: `ctx->traffic` was
written by `account_usage()` without the mutex used by `jni_get_traffic()`, and
the session cleanup loop freed sessions without that mutex (use-after-free).

The fix zero-initializes all `ng_session` allocations with `ng_calloc`, skips
`UDP_BLOCKED` sessions in `jni_get_traffic()`, protects `ctx->traffic` and the
session list with a recursive `ctx->lock`, and adds `LiveTrafficCalculator` plus
counter resets on stop in the service. `SVC-UNIT-15`, `SVC-UNIT-24`, `SVC-NATIVE-01`, and
`TC-TR-03` guard this regression.

---

## 2. Automated JVM test cases

Run all of them with:

```bash
./gradlew testDebugUnitTest --tests "com.amnpardaz.firewall.features.firewall_management.data.service.*" \
                            --tests "com.amnpardaz.firewall.core.data.extiontions.ConverterExtentionFunctionsTest"
```

### 2.1 Packet decision policy — `FirewallPolicyTest`

| ID | P | Given / When | Expected | JUnit method |
|---|---|---|---|---|
| SVC-UNIT-01 | P0 | `uid == ownUid`, no app in DB, `blockAllDestinations = true`, offline | Allowed (own app always bypasses) | `ownAppIsAlwaysAllowed` |
| SVC-UNIT-02 | P0 | Unknown system UID (`uid = 1000`), block-all on, offline | Allowed | `unknownSystemUidIsAllowedEvenWithBlockAllAndNoNetwork` |
| SVC-UNIT-03 | P1 | Known system UID in `appSettingsByUid`, block-all on | Blocked (block-all applies) | `knownSystemUidIsStillSubjectToBlockAll` |
| SVC-UNIT-04 | P0 | User app allowed on Wi-Fi, `0.0.0.0` added | Blocked | `blockAllOverridesAllowedApp` |
| SVC-UNIT-05 | P0 | `uid >= 2000` not in app map and not resolvable | Blocked (fail-closed) | `unknownUserAppIsBlocked` |
| SVC-UNIT-06 | P1 | App absent from `appSettingsByUid` but returned by `resolveAppByUid` | Uses resolved app's network flags | `appResolvedByUidFallbackIsUsed` |
| SVC-UNIT-07 | P0 | Wi-Fi-only / Mobile-only / both-allowed apps across Wi-Fi, metered, offline | Allowed iff flag for active network is on; offline always blocks | `networkFlagsDecideWhenNoIpRuleExists` |
| SVC-UNIT-08 | P1 | Invalid destination (`999.1.1.1`) with Wi-Fi flag off | Falls back to network rule (blocked), no exception | `invalidDestinationFallsBackToNetworkRule` |
| SVC-UNIT-09 | P0 | Exact-port IP block rule (`8.8.8.8`, TCP/443) for UID | Blocked on 443; allowed on port 80 or other IP | `exactPortIpRuleBlocksAndOverridesAllowedApp` |
| SVC-UNIT-10 | P0 | Port-0 IP block rule for UDP UID | Matches UDP/53 and UDP/443; does not affect TCP | `portZeroIpRuleMatchesAnyPortForTcpAndUdp` |
| SVC-UNIT-11 | P1 | `IPKey` built with protocol 1 (ICMP) and port 443 | `dport` normalized to 0; equals/hashCode match `IPKey(4,1,0,uid)`; TCP keeps port | `nonTcpUdpKeysNormalizePortToZero` |
| SVC-UNIT-12 | P0 | IP rule with `time = 1000`, `ttl = FILTER_TTL_MS`; poll at `now = 2_000` vs `now = 2_000_000_000` (past `time + 2*ttl`) | Active before expiry, ignored after expiry (falls back to network rule) | `expiredIpRuleIsIgnored` |
| SVC-UNIT-13 | P1 | Explicit allow (`block = false`) IP rule with `wifiAllowed = false` | Allowed (IP rule overrides app rule) | `ipRuleCanExplicitlyAllowOnBlockedNetwork` |
| SVC-UNIT-14 | P2 | `IPRule.updateExpires(newTime, newTtl)` on an expired rule | Expiration recomputed from new values | `ipRuleExpirationCanBeRefreshed` |

### 2.2 Service helpers — `FirewallPolicyTest` (continued)

| ID | P | Given / When | Expected | JUnit method |
|---|---|---|---|---|
| SVC-UNIT-15 | P0 | `buildTrafficNotificationText(120, 100, 20, 1_610_612_736)` | Exact 4-line text with `Traffic: 1.50 GB`, counters use `Locale.US` | `notificationTextFormatsCountersAndTraffic` |
| SVC-UNIT-16 | P0 | `parseBlockedIps` with `0.0.0.0`, valid IPv4/IPv6, invalid `999.1.1.1` and `256.0.0.1` | `0.0.0.0` excluded, valid addresses parsed, invalid reported via `onInvalidIp` | `blockedIpParsingSkipsBlockAllAndInvalidEntries` |
| SVC-UNIT-17 | P1 | `appsFingerprint` with identical list, usage-only change, Wi-Fi/Mobile flag change, order change | Same hash for identical/usage-only; different hash for flag or order changes | `appsFingerprintTracksOnlyDecisionRelevantFields` |
| SVC-UNIT-18 | P1 | `shouldIgnoreRevoke` for `establishedAt = 0`, `age < settleMs`, `age >= settleMs` | First two ignored (stale/no tunnel), third accepted | `revokeGuardFiltersStaleAndMissingTunnelEvents` |

### 2.3 Usage accounting — `PendingUsageTrackerTest`

| ID | P | Given / When | Expected | JUnit method |
|---|---|---|---|---|
| SVC-UNIT-19 | P1 | `record` with `bytes <= 0` or `uid <= 0` | Nothing queued | `ignoresNonPositiveBytesAndInvalidUids` |
| SVC-UNIT-20 | P0 | Two records for same UID/package: `(100,50)` then `(200,25)` | Pending total `375` | `accumulatesSentAndReceivedAcrossRecords` |
| SVC-UNIT-21 | P1 | Shared UID maps to two packages, `record(300,100)` | Both packages credited `400` | `sharedUidCreditsEveryPackage` |
| SVC-UNIT-22 | P0 | `drain` where one package's write fails and another succeeds | Only successful write subtracted; failed package retained for retry and flushed on next drain | `drainRemovesOnlyConfirmedWrites` |
| SVC-UNIT-23 | P2 | `clear()` after records | Tracker empty, snapshot empty | `clearDropsAllPendingCounters` |

### 2.4 Live traffic & formatting — `LiveTrafficCalculatorTest`, `ConverterExtentionFunctionsTest`

| ID | P | Given / When | Expected | JUnit method |
|---|---|---|---|---|
| SVC-UNIT-24 | P0 | `current > baseline` | Returns `current - baseline` | `returnsDeltaSinceBaseline`, `formatsBytesAcrossUnits` |
| SVC-UNIT-25 | P0 | `current < baseline`, `current == baseline`, negative inputs | Returns `0` | `returnsZeroWhenCounterIsBelowBaseline`, `returnsZeroWhenCounterEqualsBaseline`, `returnsZeroWhenCounterIsNegative`, `returnsZeroWhenBaselineIsNegative` |
| SVC-UNIT-26 | P2 | Overflow-prone counter/baseline pairs, negative byte formatting | Returns `0` / `"0 B"`, never a bogus GB value | `returnsZeroOnOverflow`, `clampsNegativeValuesToZero` |

### 2.5 Native counter harness (run locally during development)

A standalone C harness linking `libnetguard` sources with a `UDP_BLOCKED`
session whose `sent`/`received` are filled with `0x00007F...` (~140 GB of
garbage), plus active UDP/TCP sessions with known counters:

- `SVC-NATIVE-01` (P0): `jni_get_traffic()` ignores the blocked session's
  garbage and returns exactly the active sessions' bytes (e.g. `4000`).
- `SVC-NATIVE-02` (P0): `pthread_mutex` recursion in `account_usage()` does not
  deadlock when called from the session-check loop, and repeated concurrent
  polls/accounting never produce torn 64-bit values.

---

## 3. Manual device test cases (service lifecycle & real traffic)

These extend `docs/test-cases.md`; IDs are the same so the two documents stay in sync.

### TC-TR-03 (P0) — No irrational GB traffic spikes under blocked UDP load

**Setup:** Firewall on, `POST_NOTIFICATIONS` granted. Prepare a blocked app or
add a blocked IP (e.g. `8.8.8.8`).

**Steps:**
1. Start continuous UDP traffic from an allowed app toward the blocked app/IP
   (e.g. DNS queries to `8.8.8.8`, blocked-app background sync, or a UDP speed
   test). Let `UDP_BLOCKED` sessions be created for ~60 s (`UDP_KEEP_TIMEOUT`).
2. Watch both the `Traffic : ...` badge on the main screen and the
   `Traffic: ...` line in the foreground notification for at least 1 minute.
3. Stop the UDP load and keep observing for another 60 s.

**Expected:**
- Traffic never jumps to an irrational multi-GB value.
- Only real traffic of allowed sessions is accumulated; blocked UDP does not
  increase the counter.
- After active sessions close, the value stays flat or decreases (baseline is
  per session, native counter is monotonic).

**Why:** Direct regression test for the uninitialized `UDP_BLOCKED` counters in
`block_udp()` and the unsynchronized `ctx->traffic` / session list.

### TC-TR-04 (P1) — Traffic resets per firewall session

**Steps:** Turn firewall on, load a page, note `Traffic`; turn firewall off, wait
for the notification to disappear; turn it on again and observe `Traffic`.

**Expected:** Starts at `0 B` on each new session; no value from the previous
session leaks into the new one.

### TC-FW-07 (P1) — System VPN revoke / third-party VPN takeover

**Steps:** With firewall on, disconnect the VPN from Android's system panel (or
connect another VPN app). Then turn the firewall back on.

**Expected:** `isFirewallOn` becomes false, notification and tunnel are removed,
and the next start establishes a fresh tunnel with `Traffic = 0 B`. Stale
revoke dispatches within `REVOKE_SETTLE_MS` of our own `establish()` do not
turn the toggle off.

### TC-NT-03 (P1) — Notification counters under mixed allowed/blocked traffic

**Steps:** Browse an allowed site and hit a blocked app/IP simultaneously;
expand the foreground notification.

**Expected:** `Analyzed`, `Allowed`, `Blocked`, and `Traffic` all show sane,
monotonically increasing (except per-session traffic) values with no sudden GB
spikes; `Stop` action works.

### Existing cases also covering the service

`TC-DL-01..08` (decision rules), `TC-IP-01..05` (IP filters),
`TC-FW-01..06` (tunnel lifecycle), `TC-TR-01..02` (live traffic & per-app usage),
`TC-SW-01..04`, `TC-RG-01..04`. `TC-TR-03` is part of the P0 release smoke list.

---

## 4. Coverage notes and remaining gaps

**Covered automatically:** decision precedence, IP rule matching/expiry, network
rules, blocked-IP parsing, apps fingerprint, revoke guard, usage delta
accounting, live traffic delta/overflow, byte formatting, notification text.

**Still manual / device-only:** real TUN packet flow, JNI/NDK session lifecycle,
native mutex behavior under load, Android `VpnService` revoke/permission dialogs,
foreground notification posting, Room/DataStore persistence from the service.
These require an Android device because they depend on system services and the
compiled `libnetguard` binary.

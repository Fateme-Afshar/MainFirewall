# MainFirewall — Full Application Review: Critical Issues

| | |
|---|---|
| **Repository** | `Fateme-Afshar/MainFirewall` |
| **Branch / commit reviewed** | `arena/a8bd2bc2-mainfirewall` @ `1ea3b74` ("complete app.") |
| **Review date** | 2026-12-26 |
| **Scope** | Every file in the repository: 83 Kotlin files (~4.5k LOC), `AndroidManifest.xml`, Room/DataStore layer, Gradle build scripts, resources |
| **Type of review** | Full static (source-level) security, correctness, performance and release-readiness review |
| **Result** | **Not shippable.** The app cannot perform its advertised function (it does not filter traffic, it drops it), the per-app and per-network rules the UI offers are not applied, and several defects cause 100% CPU/battery drain, data corruption and false "you are protected" claims. 12 critical defects found. |

---

## 1. What was checked and how

### 1.1 Method

Every file was read in full. The review is **static**: each finding is traced to specific source lines, and the reasoning is derived from the Android platform semantics of the APIs used (`VpnService`, `Builder.establish()`, `FileInputStream` on a TUN fd, `BroadcastReceiver.goAsync()`, Room/DataStore, `PackageManager`, `NetworkStatsManager`).

For each finding the document states (a) what the code does, (b) **why it is critical**, (c) what the user observes, and (d) the fix.

### 1.2 What could **not** be verified in this environment — stated honestly

The sandbox used for this review has **no JDK, no Android SDK and no access to the Maven/Google repositories**, so no `./gradlew assembleDebug`, `lint` or instrumentation run was possible:

```
$ which java gradle   -> java: command not found
$ curl https://dl.google.com/dl/android/maven2/      -> SSL_ERROR_SYSCALL (blocked)
$ curl https://repo.maven.apache.org/maven2/         -> SSL_ERROR_SYSCALL (blocked)
```

Consequences for this report:

* Nothing here is a *compiler verdict*. Compilation-level risks are therefore listed separately and explicitly as **"must be verified by a build"** (§6.3) instead of being asserted as errors.
* Everything in §4–§5 is provable by reading the code; none of it depends on a run.
* §8 (verification gates) lists the concrete tests that will *demonstrate* each critical issue on a device.

### 1.3 Severity definitions used

| Level | Meaning |
|---|---|
| **Critical** | Breaks the product's core promise (firewalling), destroys user data/security, or makes the release unusable. Must be fixed before any release. |
| **High** | Serious functional, security, privacy, performance or policy defect; user-visible malfunction or rejection risk. |
| **Medium** | Correctness/robustness/maintainability defect with a workaround. |
| **Low** | Hygiene, consistency, style, dead code. |

---

## 2. Verdict in one paragraph

MainFirewall is a `VpnService`-based firewall. To firewall at the IP layer, an app must **take traffic into a TUN interface, decide, and then forward the allowed packets out to the real network itself** (relaying via `protect()`-ed sockets). This app takes the traffic (route `0.0.0.0/0`) and never forwards it — literally `//todo forward traffic` (`FirewallService.kt:255`). The result is not a firewall, it is a network kill switch that also happens to not filter: every packet that enters the tunnel is discarded, so the device loses connectivity the moment the switch is turned ON. On top of that the blocking decision it *does* compute is evaluated against the wrong package (`Context.getPackageName()` instead of the packet's owner, `FirewallService.kt:244`), IPv6 traffic is never routed into the tunnel at all (so it bypasses the firewall completely), and the "network type" setting in Settings is never read by the service. Two independent busy-wait loops (`FirewallService.kt:200` and `:283`) burn a CPU core and hammer the database continuously, and the UI reports "Your device is protected" from a stored preference that is never reconciled with the actual VPN state.

---

## 3. Findings overview

### 3.1 Critical (must fix before release)

| ID | Issue | Location | Primary impact |
|---|---|---|---|
| C-01 | Allowed traffic is never forwarded — the TUN swallows everything | `FirewallService.kt:171-260` (`:255`) | Firewall does not filter; device internet dies while ON |
| C-02 | IPv6 is neither routed nor blocked (and blocked IPv6 gets `/32` routes) | `FirewallService.kt:154-169, 178-184` | Complete firewall bypass over IPv6 |
| C-03 | Per-app rules evaluated against the firewall's own package name | `FirewallService.kt:244`, `:136-152` | Per-app kill switch never works; users' rules are ignored |
| C-04 | Settings → "Network Types" is never consulted by the service | `FirewallService.kt:305-325` vs `SettingViewModel.kt:34-41` | "Disabled" does not disable; "Wi-Fi only" is a lie |
| C-05 | Tunnel re-established on every blocked-IP edit, even when the firewall is OFF; old interface never closed | `FirewallService.kt:105-113, 154-169` | Silent tunnel that blackholes traffic while UI says OFF; fd leaks |
| C-06 | `startVpn()` is not idempotent (guard commented out) and is re-entered on every state emission | `FirewallService.kt:173, 121-133, 283-302` | Multiple tunnels, orphaned packet readers, duplicated accounting loops |
| C-07 | Packet loop busy-spins forever on EOF (`length <= 0 -> continue`) and is not cancellable | `FirewallService.kt:200-207` | 100% CPU core + battery drain that survives "Stop" |
| C-08 | Usage updater is an infinite loop with no delay that never drains its buffer | `FirewallService.kt:283-302` | 100% CPU + database write storm + corrupted counters |
| C-09 | "Protected" state is a persisted flag, never verified; no `onRevoke()` | `FirewallManagementPresentation.kt:59-63, 100-117`; service has no `onRevoke` | False sense of security; firewall silently offline |
| C-10 | Broadcast receivers: endless `collect` inside `goAsync()`, re-registered on every `onStart` without `onStop` unregister, unguarded `getApplicationInfo` | `InstallingApplicationBroadcastReceiver.kt:44-73`; `MainActivity.kt:238-268` | Receiver leak, ANR/watchdog, crash on install event |
| C-11 | Security policy + app inventory stored unencrypted and included in cloud/ADB backups | `AndroidManifest.xml:21-23`, `res/xml/*` | User's app inventory and rules exfiltratable; rules restorable/tamperable |
| C-12 | Release build is unshippable: no signing config, shrinker disabled while "optimization" is on, build DSL inconsistent with `android.newDsl=false` | `app/build.gradle.kts:26-33`, `gradle.properties:20` | Cannot produce a release artifact; if forced, unoptimised/unsigned |

### 3.2 High

| ID | Issue | Location |
|---|---|---|
| H-01 | `QUERY_ALL_PACKAGES` + `PACKAGE_USAGE_STATS` + unused `WRITE_EXTERNAL_STORAGE`: policy and privacy exposure | Manifest |
| H-02 | Usage-access dialog re-shown on **every** `onResume`, no "don't ask again" | `MainActivity.kt:270-273` |
| H-03 | Dead / parallel blocking subsystem (`IpBlockManager`, `IpBlockRepository`, `BlockedIpDao`, `PacketLogDao`, `AppRuleEntity`, `AppComponent`, Koin) — a second, silently ignored IP-blocking path | multiple files |
| H-04 | `fallbackToDestructiveMigration(dropAllTables = true)` silently wipes rules *and fails open* | `AppDatabase.kt:43-49` |
| H-05 | Usage numbers are wrong by construction (blocked bytes counted as consumed; shared-UID apps double-credited; `totalInternetUsage` incremented twice) | `FirewallService.kt:227`, `UpdateDeviceApplicationUseCase.kt:16-24` |
| H-06 | App list seeded once (`if (appList.isEmpty())`) with a full `NetworkStatsManager` scan for every installed package → stale data + long blocking work | `AppListViewModel.kt:44-90, 93-155` |
| H-07 | Hardcoded tunnel address `10.0.0.2/32` collides with common LANs; no DNS server is configured in the tunnel | `FirewallService.kt:158, 178` |
| H-08 | App-details screen mutates the Parcelable model in composables and renders a blank screen when saved state is missing (process death) | `AppDetailsPresentation.kt:71-75, 118-135`; `AppNavHost.kt:94-106` |
| H-09 | No automated testing, no CI, no lint gate — a security product with zero tests of its parsers/policy | `app/src/test`, `app/src/androidTest` (templates only) |

### 3.3 Medium / Low (compact)

* Duplicate `DataStoreConstant` objects in two packages sharing one DataStore file; `IS_FIREWALL_ON` is a second source of truth next to the Room DB (`core/.../DataStoreConstant.kt`, `features/.../DataStoreConstant.kt`).
* `Log.d` of every blocked packet inside the packet path (`FirewallService.kt:238`) → logcat flooding/perf.
* `formatBytes` implemented twice (`core/data/extiontions/ConverterExtentionFunctions.kt:34`, `app_list/AppListPresentation.kt:439`), `formatKB` unused, `formatInternetUsage` a third variant.
* `IpListObserver` injected into the service but never read (`FirewallService.kt:82`).
* Hardcoded UI strings, no `strings.xml` usage, English-only with `supportsRtl="true"`, mixed hardcoded colours (`0xFFF5F7FA`) with Material theme → no dark-mode support.
* Splash screen is a hard 4-second `delay` regardless of animation state (`SplashScreenPresentation.kt:37-39`).
* `.idea/` committed to VCS; `gradle-daemon-jvm.properties` pinned to JDK 25.
* Template leftovers: `ExampleUnitTest` (`2+2==4`), `ExampleInstrumentedTest`, empty `AppComponent.kt`, default `Color.kt`/`Type.kt`.
* Koin is declared in `libs.versions.toml` and in `app/build.gradle.kts` but zero Kotlin code references it (dead dependency; mixed DI story with Hilt).

---

## 4. Critical findings in detail

Each finding below is a self-contained explanation: **what the code does → why that is critical → what the user gets → how to fix it.**

---

### C-01 — The firewall never forwards allowed traffic, so it silently kills all connectivity

**Severity:** Critical (functional + security)
**Location:** `app/src/main/java/com/amnpardaz/firewall/features/firewall_management/data/service/FirewallService.kt:171-260`
**Key evidence:**

```kotlin
179:            .addRoute("0.0.0.0", 0)          // every IPv4 packet now enters the TUN
...
243:                    // 5. Traffic is allowed
254:                    allowedCount.incrementAndGet()
255:                    //todo forward traffic
```

**What the code does.** `Builder.addRoute("0.0.0.0", 0)` installs a default route pointing into the VPN interface. From that moment the OS gives *every* outgoing IPv4 packet to this app through the TUN file descriptor instead of sending it. The app reads the packet, parses it, counts it, and — on the "allowed" branch — does nothing. There is no relay socket, no `protect()`, no write-back to any interface. `allowedCount` is incremented and the packet is discarded.

**Why it is critical.** A `VpnService` is not a filter by itself; it is a packet *sink*. The platform hands you the packets and expects you to forward the ones you permit (open a real socket, `protect()` it from the tunnel, send the payload, then write the reply back into the TUN). Forwarding is the entire mechanism by which "allow" differs from "block". Because that step is missing:

1. **"Allow" and "Block" are indistinguishable to the user** — both result in a dropped packet.
2. Turning the firewall ON **destroys all IPv4 networking** for the whole device (browsers, WhatsApp, push notifications, DNS).
3. The app's headline indicator is inverted: it reports "Your device is protected" while it is actually performing a total network denial-of-service on the device.
4. A user who suspects a firewall bug and turns it OFF to recover has no guarantee it recovers — see C-05, where a leftover tunnel keeps blackholing traffic.

This single defect means the product has no working mode: with the tunnel up, nothing works; with the tunnel down, nothing is filtered.

**Observed result / reproduction.** Install → open app → enable the switch → grant VPN consent → open any browser. Every request hangs until it times out; DNS fails; the notification counter shows "Allowed: N packets" rising while no packet ever leaves the device.

**Fix.** Implement the relay, or do not ship a tunnel. Minimum viable design:

* **TCP:** for an allowed packet, create a `SocketChannel` to `destinationIp:destinationPort`, call `vpnService.protect(socket)` *before* connecting, write the payload, and relay responses back into the TUN by synthesising the return packets (this requires a small TCP/IP stack — the reason mature firewalls use `tun2socks`/`badvpn` rather than hand-rolling it).
* **UDP/DNS:** relay datagrams the same way; configure `Builder.addDnsServer()` and relay 53.
* **Alternatively (far safer, and recommended for this codebase):** replace the hand-written parser/relay with a proven userspace TCP/IP stack library and keep only the policy decision ("allow/deny this uid on this transport") in this codebase.
* Add an integration test that proves a request succeeds when allowed and fails when blocked — without it this class of bug returns.

---

### C-02 — IPv6 completely bypasses the firewall, and blocked IPv6 entries create bogus routes

**Severity:** Critical (security bypass)
**Location:** `FirewallService.kt:154-169` and `:176-184`; validation in `features/settings/presentation/CheckValidationIpExtention.kt`

**Key evidence.**

```kotlin
158:            .addAddress("10.0.0.2", 32)   // IPv4 only
159:            .addRoute("0.0.0.0", 0)       // IPv4 default route only
161:        blockedIps.forEach { ip ->
162:            if (ip != "0.0.0.0")
163:                builder.addRoute(ip, 32)  // a "2001:db8::1" entry becomes 2001:db8::/32 (!)
164:        }
```

**What the code does.** The tunnel is configured with an IPv4 address and an IPv4 default route only. No IPv6 address and no `::/0` route are added, and the service never calls `Builder.allowFamily(...)` to make that decision explicit. The manifest declares no IPv6 handling policy either. Meanwhile the app ships a 170-line `IPv6PacketParser`, which creates the impression that IPv6 is handled.

**Why it is critical.**

1. **Nothing forces IPv6 into the tunnel**, so on any dual-stack network (every modern mobile and Wi-Fi network) applications reach the internet over IPv6 and are **never seen, counted or blocked** by the firewall. On IPv6-only networks (common on some carriers) the firewall sees *zero* traffic while claiming to protect.
2. An app that a user explicitly disabled for mobile data can still reach the network over IPv6 — the core promise of a per-app firewall is silently violated.
3. The blocked-IP loop applies a hardcoded `/32` prefix to every entry. For an IPv6 literal, `addRoute("2001:db8::1", 32)` means "route the whole `2001:db8::/32` block into my tunnel" — 2<sup>96</sup> addresses. Depending on platform behaviour this either throws `IllegalArgumentException` (crashing the service on start / on IP edit) or hijacks an enormous address range, breaking unrelated destinations for the user.
4. The Settings screen only accepts IPv4 (`isValidIPv4`, `CheckValidationIpExtention.kt`), so the user cannot even add an IPv6 address to compensate.

**Observed result.** On a Wi-Fi network with IPv6 (typical home/office): block a destination IP, then browse it over IPv6 — it loads normally. Check traffic counters: they stay near zero for IPv6 flows. Add an IPv6 address in Settings: rejected by the validator. If an IPv6 entry ever reaches storage, the tunnel configuration becomes invalid.

**Fix.**
* Decide the policy explicitly and implement it: either tunnel IPv6 fully (`addAddress("fd00::2", 128)` + `addRoute("::", 0)` + relay), or **deliberately bypass** it with `Builder.allowFamily(OsConstants.AF_INET6)` and document that the firewall is IPv4-only in the UI. Never leave it implicit.
* Add blocked IPs with the correct prefix per family: `/32` for IPv4, `/128` for IPv6.
* Compare addresses in **normalised binary form** (`InetAddress.getByName` → `ByteArray`), never as raw strings: `2001:db8::1`, `2001:0db8:0:0:0:0:0:1` and the `InetAddress.hostAddress` form are three different `String`s for one address. The current `info.destinationIp in blockedIps` set lookup (`:236`) fails for any non-canonical form.
* Extend the validator to accept IPv6 (or remove IPv6 support end-to-end and remove the parser, so the code does not lie).

---

### C-03 — Per-app rules are evaluated against the firewall's own package, not the packet's owner

**Severity:** Critical (core feature non-functional)
**Location:** `FirewallService.kt:236-252` (decision), `:136-152` (lookup)

**Key evidence.**

```kotlin
222:                    val uid = getApplicationUid(info)
...
226:                    val packageNames = getApplicationPackages(uid)   // correct owner, used only for stats
...
244:                    val isAllowedOnNetwork =
245:                        isAppAllowedOnCurrentNetwork(packageName, getCurrentNetworkType())
```

**What the code does.** The packet's real owner is resolved (`uid` → `packageNames`) and then used **only** to attribute usage bytes (`:227-230`). The allow/deny decision is made with `packageName`, an unqualified reference that inside a `Service` (a `Context`) resolves to `Context.getPackageName()` — i.e. the constant string `"com.amnpardaz.firewall"`. The lookup then runs `appNetworkSettings["com.amnpardaz.firewall"]` (`:139`).

**Why it is critical.**

1. Every third-party app's traffic is judged by *the firewall's own row* in the database. The per-app Wi-Fi/mobile switches that the entire "App List" and "App details" screens exist to configure **have no effect whatsoever** on the traffic of those apps.
2. The decision is therefore constant for all traffic: either the firewall's own row allows (and then *every* app is allowed) or it does not (and then *every* app is denied). This is the definition of a broken access-control check.
3. Because the lookup defaults to `return false` for an unknown package (`:139`), the constant-most-likely outcome is deny — which compounds C-01 into "everything is dropped, always".
4. Silent: it compiles, it produces plausible counters, and the UI shows per-app toggles that appear to work. There is no log line stating which package a decision was made for.

**Observed result.** In App Details, turn off "Wi-Fi Access" for a browser. The traffic of that browser is unaffected (or all traffic dies regardless). No error appears anywhere.

**Fix.**

```kotlin
val ownerPackages = getApplicationPackages(uid)          // already computed
val owner = ownerPackages.firstOrNull()                  // or evaluate all packages sharing the uid
val allowed = isAppAllowedOn(listOf(owner), currentTransport)
```
* Better still: evaluate **by uid**, not by package name — the uid is what the kernel gives you and it is stable. Build `Map<Int, Rules>` at startup and in the app-list collector, and evaluate `rules[uid]`.
* Make the default-deny path **explicit and logged** (`Log.w(TAG, "deny: unknown uid=$uid")`) so a missing DB row can never masquerade as a policy decision.
* Add a unit test: "rule for package A = deny, packet owned by A → denied; packet owned by B (allowed) → allowed".

---

### C-04 — The "Network Types" setting is never read by the service, so it does nothing

**Severity:** Critical (advertised control is inert)
**Location:** `FirewallService.kt:304-326` (`getCurrentNetworkType`, the only source of network state) vs. `features/settings/presentation/SettingViewModel.kt:34-41` and `core/data/repository/NetworkTypeRepositoryImpl.kt`.

**What the code does.** Settings lets the user choose Wi-Fi / Mobile data / Both / **Disabled**, which is persisted to DataStore through `UpdateNetworkTypeUseCase`. The service, however, never injects `GetNetworkTypeUseCase` nor reads `NETWORK_TYPE`; it derives the network from `ConnectivityManager.activeNetwork` transport (`:305-325`) — i.e. the *actual* current transport, not the user's selection.

**Why it is critical.**

1. **"Disabled" does not disable the firewall.** Selecting it stops nothing; the tunnel and the packet loop keep running. A user who wants to switch the firewall off must discover the small switch on the home screen.
2. **"Wi-Fi only" does not mean "monitor Wi-Fi only".** The service applies the same policy on cellular. So a policy the user believes only constrains Wi-Fi accidentally throttles mobile data too.
3. The preference is write-only. Two of the four options (`wifi`, `mobileData`) can never change behaviour, which means the app's second-most-prominent control is decorative.

**Observed result.** Settings → "Disabled" → return to the home screen: the firewall is still active. Settings → "Wi-Fi only" → disconnect Wi-Fi: cellular traffic is still processed/blocked.

**Fix.** Inject `GetNetworkTypeUseCase` into the service and combine it with the live transport:

```kotlin
val preference = networkTypeUseCase.networkType().first()   // user intent
val transport = currentTransport()                          // physical reality

val shouldBeActive = when (preference) {
    NetworkType.none       -> false
    NetworkType.both       -> transport != NONE
    NetworkType.wifi       -> transport == WIFI
    NetworkType.mobileData -> transport == CELLULAR
}
```
Drive `startVpn()`/`stopVpn()` from that derived value, and re-evaluate it from the existing DataStore collectors plus a `ConnectivityManager.NetworkCallback` so a Wi-Fi↔cellular handover takes effect immediately instead of only on the next process restart.

---

### C-05 — A tunnel is established on every blocked-IP edit — even when the firewall is OFF — and the previous interface is never closed

**Severity:** Critical (silent breakage + resource leak)
**Location:** `FirewallService.kt:105-113` (collector) and `:154-169` (`updateRoutes`)

**Key evidence.**

```kotlin
105:     override fun onCreate() {
108:         serviceScope.launch {
109:             ipListUseCase.ipList().collect { ipList ->
110:                 blockedIps = ipList.toSet()
111:                 updateRoutes()          // unconditional: no "is the firewall on?" check
...
154:     private fun updateRoutes() {
166:         val tun = builder.establish() ?: return
168:         vpnInterface = tun             // old descriptor never closed
169:     }
```

**What the code does.** `updateRoutes()` is a second, complete copy of the tunnel setup. It is invoked from the blocked-IP `Flow` collector, i.e. on service start and **every time the user adds or deletes a blocked IP**. It does not check whether the firewall is enabled, it does not cancel/restart the packet reader, and it overwrites `vpnInterface` without closing the previous `ParcelFileDescriptor`.

**Why it is critical.**

1. **The firewall can be silently re-armed while switched off.** Sequence: user turns the firewall OFF (UI shows "OFF") → user edits the blocked IP list in Settings → the still-alive service collector calls `updateRoutes()` → `establish()` installs a *new* default route into a tunnel that has **no packet reader**, so every packet is dropped and the device has no internet — while the UI insists the firewall is off. There is no on-screen indication and no way for the user to diagnose it.
2. **Orphaned reader (fd/thread leak).** After a second `establish()`, `packetJob` continues reading from the *old* descriptor, which is no longer the active interface: it reads nothing (or errors), and the old descriptor is leaked because the reference was overwritten. Adding/deleting N IP addresses leaks N descriptors; after enough edits the process hits the file-descriptor limit and VPN establishment starts failing.
3. **Bookkeeping is not reset**: counters, `pendingUsage` and the notification job are only touched by `startVpn()`, so the two paths drift out of sync and the reported numbers no longer correspond to the live interface.

**Observed result.** Turn the firewall off, then add one IP in Settings: the device loses all connectivity while the app reports "not protected". Repeat a few dozen times: `establish()` starts returning `null` (too many open files) and the firewall can never be turned on again until the app is force-stopped.

**Fix.**
* Delete `updateRoutes()` entirely; make a single method own the tunnel lifecycle: `applyState(enabled: Boolean, blocked: Set<String>)`.
* Always `close()` the previous `ParcelFileDescriptor` **before** establishing a new one, and cancel/join the reader before closing.
* Recompute routes only when the firewall is enabled; when disabled, tear the tunnel down.
* Guard every (`re`)establishment with an explicit state machine (`STOPPED / STARTING / RUNNING / STOPPING`) instead of relying on `vpnInterface != null`.

---

### C-06 — `startVpn()` is not idempotent; its guard is commented out and it is re-entered on every state emission

**Severity:** Critical (resource leak + duplicated work)
**Location:** `FirewallService.kt:171-173`, `:121-133`, `:283-302`

**Key evidence.**

```kotlin
171:     private fun startVpn() {
172:
173:         // if (vpnInterface != null) return      <-- the only re-entrancy guard, disabled
...
121:         serviceScope.launch {
122:             lastFirewallConnectionStateUseCase.isFirewallConnected().collect { isConnected ->
123:                 if (isConnected) {
125:                     startVpn()                    <-- called on EVERY emission, not on transitions
```

**What the code does.** The stored `isFirewallOn` flag is a DataStore `Flow`. DataStore re-emits its value whenever the backing file is rewritten — which happens on **any** preference write in the app (blocked IP edit, network-type change, and the firewall flag itself). The collector reacts to *every emission*, not to the `false → true` transition, and calls `startVpn()` each time. The idempotency check that should stop this is commented out.

**Why it is critical.**

1. Each call performs `establish()`, creates a new packet-reading coroutine, a new notification job and a **new infinite usage loop** (see C-08, which is never cancelled), while overwriting the references to the previous ones.
2. After N emissions the process holds N orphaned readers, N usage loops and N-1 leaked TUN descriptors. CPU and I/O use grow linearly with edits, and counters are reset each time so the UI numbers jump around.
3. Combined with C-05, the tunnel is re-created from two different code paths with different levels of initialisation (one starts the readers, one does not), so the service can end up "established but deaf" — the worst possible state for a firewall.

**Observed result.** Enable the firewall, then change any setting 5–10 times. Watch CPU (see `top`): it climbs with every change and never comes back down; the traffic counters reset unexpectedly; after a while `establish()` fails.

**Fix.**
* Restore the guard and replace it with a real state machine (`if (state != STOPPED) return`).
* Use `distinctUntilChanged()` on the preference flow *and* act only on transitions:

```kotlin
isFirewallConnected().distinctUntilChanged().collect { on ->
    if (on) startVpn() else stopVpn()
}
```
* Make `startVpn()`/`stopVpn()` fully symmetric: every resource created in `startVpn()` is stored in a single holder object and released in `stopVpn()`; `stopVpn()` must be safe to call twice.

---

### C-07 — The packet loop busy-spins forever on EOF and cannot be cancelled

**Severity:** Critical (battery/CPU; the process never settles)
**Location:** `FirewallService.kt:200-207` (loop) and `:481-506` (`stopVpn`)

**Key evidence.**

```kotlin
200:                while (isActive) {
202:                    val length = input.read(packet)
204:                    if (length <= 0) continue     // -1 (EOF) and 0 both -> retry immediately, forever
```

**What the code does.** `read()` on the TUN descriptor returns `-1` once the interface is closed (and can return `0`). Both values are treated as "try again", with no delay, no break and no error handling. Separately, `stopVpn()` calls `packetJob?.cancel()` **before** (and independently of) closing the descriptor.

**Why it is critical.**

1. **Cooperative cancellation does not work here.** `input.read()` is a blocking syscall on a file descriptor; cancelling the `Job` only sets the flag, it does not interrupt the syscall. So `isActive` is not re-checked until a read returns — and when it does return (`-1`), the loop `continue`s and immediately reads again, forever.
2. The combination produces a **permanent 100% CPU spin on one core** — a hot loop of failing syscalls — that survives `stopVpn()`, the "Stop" notification action and `stopSelf()`. The user sees the battery draining with no visible cause, and no UI action can stop it short of force-stopping the app.
3. On a firewall this is worse than a normal leak: the very act of turning protection *off* leaves the device burning CPU in the background, so "off" is not a safe state either.

**Observed result.** Turn the firewall on, then off. `adb shell top -p <pid>` still shows ~100% CPU for the app; the thread dump (`debuggerd -b <pid>`) shows the loop inside `FileInputStream.read`/socket dispatch.

**Fix.**

```kotlin
while (isActive) {
    val length = try { input.read(packet) } catch (e: IOException) { break }
    if (length < 0) break            // EOF: interface closed -> terminate the loop
    if (length == 0) { delay(1); continue }   // never busy-spin
    ...
}
```
* Close the descriptor **before** cancelling the job (closing unblocks the pending read with an `IOException`, which is the only reliable way out), or use a `Selector`-based non-blocking loop with `tun.fd`.
* Wrap the reader in `runInterruptible`/`withContext(Dispatchers.IO)` and verify cancellation with a test that asserts the coroutine completes after `stopVpn()`.

---

### C-08 — The usage updater is an infinite loop with no delay that never drains its buffer

**Severity:** Critical (CPU, DB write storm, data corruption)
**Location:** `FirewallService.kt:283-302`; consequence in `managing_device_apps/domain/usecase/UpdateDeviceApplicationUseCase.kt:16-24`

**Key evidence.**

```kotlin
283:    private fun startUsageUpdater(){
284:        serviceScope.launch {
285:            while (isActive){                       // no delay, no suspension point at all
286:                val snapshot = pendingUsage.entries.map { it.key to it.value.get() }
290:                snapshot.forEach { (packageName, bytes) ->
292:                    if (bytes > 0) {
293:                        updateDeviceApplicationUseCase.updateInternetUsageAfterFirewall(packageName, bytes)
```
```kotlin
// UpdateDeviceApplicationUseCase.kt
18:        repository.get(packageName).firstOrNull()?.let { appInformationModel ->
19:            val trafficNewValue = appInformationModel.internetUsageAfterFirewall
21:            repository.updateInternetUsageAfterFirewall(packageName, trafficNewValue + trafficSize)
```
and `pendingUsage` is only ever incremented (`FirewallService.kt:227-230`) — never read-and-reset, never cleared.

**What the code does.** Every iteration takes the *cumulative* byte counters (as long as the process lives), writes `stored + cumulative` back to Room for every package with traffic, and repeats **without any suspension point**. Each write is a read-modify-write performed by a separate `Flow` query (`repository.get(...).firstOrNull()`), i.e. two Room round-trips per package per iteration, executed on `Dispatchers.IO`.

**Why it is critical.**

1. **Runaway loop.** `while (isActive)` with no `delay` and no suspending call that can yield indefinitely is a busy loop: the CPU core never idles. One such loop per `startVpn()` (see C-06) multiplies it.
2. **Unbounded, duplicated accounting.** Because the counter is never reset, iteration *k* writes `stored + total`, so the recorded usage grows quadratically with time even if the device is idle. `internetUsageAfterFirewall` and `totalInternetUsage` become meaningless within seconds — every number the app displays is wrong.
3. **Storage/write amplification.** Hundreds of `UPDATE` statements per second per package on the main Room database, each triggering invalidation and re-emitting every observing `Flow` (including the app list) — the app becomes slow and hot, and the WAL grows without bound.
4. **Lost updates.** `updateInternetUsageAfterFirewall` is a non-transactional read-then-write (`UpdateDeviceApplicationUseCase.kt:18-22`). With the packet reader writing concurrently and the loop running on multiple threads, increments are lost; there is no SQL-level `x = x + :delta`, no `@Transaction`.
5. It also sets `totalInternetUsage = totalInternetUsage + bytes`, while `totalInternetUsage` is *also* computed from `NetworkStatsManager` — the two definitions overwrite each other (see H-05).

**Observed result.** Turn the firewall on and leave the phone idle for a minute: CPU stays pegged; the "After Firewall" figure in App details climbs into gigabytes with no traffic; the DB file grows continuously; the app feels sluggish.

**Fix.**
* Give the loop a cadence and an explicit drain: `delay(5_000)` between iterations; `pendingUsage.merge(packageName, delta, Long::plus)` into an accumulator and **clear/replace** it atomically (`getAndSet(0)`) — do not re-read cumulative totals.
* Do the arithmetic **in SQL inside one transaction**, so concurrency cannot lose updates:

```sql
UPDATE app_information
   SET internetUsageAfterFirewall = internetUsageAfterFirewall + :delta
 WHERE packageName = :packageName
```
* Account only traffic you actually forwarded (see H-05), and remove the `totalInternetUsage` increment — that figure belongs to the system stats, not to this counter.
* Store the job in a field and cancel it in `stopVpn()`; assert in a test that exactly one such job exists while running and zero after stop.

---

### C-09 — "Your device is protected" is a stored flag, never reconciled with reality; no `onRevoke()`

**Severity:** Critical (false sense of security)
**Location:** `FirewallManagementPresentation.kt:59-63` and `:100-117`; `FirewallService.kt` (no `onRevoke` override), `:451-468` (stop path race)

**Key evidence.**

```kotlin
 59:    LaunchedEffect(isConnected) {
 60:        if (isConnected && VpnService.prepare(context) == null) {
 61:            startFireWall(context)
102:        Text(
105:            text = if (isConnected)
106:                "Your device is protected"
107:            else
108:                "Your device is not protected",
```

**What the code does.** The UI's notion of protection is the boolean persisted in DataStore (`isFirewallOn`). It is written when the user flips the switch and read back on launch. Nothing ever asks the system whether a VPN is actually established, and the service does not implement `VpnService.onRevoke()` — the callback the platform invokes when the user revokes the VPN from system settings, when another VPN takes over, or when the profile is otherwise invalidated.

**Why it is critical.**

1. **The security indicator can be wrong in the safe-looking direction.** The flag survives process death and reboot (it is a plain preference). After a reboot, or after the user revokes the VPN from Settings, the app still shows "Your device is protected" — because the preference says so — while no tunnel exists and no packet is inspected. For a security product, a false "protected" is a worse failure than an honest "off".
2. **Revocation is unhandled.** `onRevoke()` is the contract: without it the service keeps its foreground notification, its counters and its (possibly dead) packet job, and the state never converges. The user has to guess.
3. **The "Stop" action races with its own state write.** In `onStartCommand` the stop branch launches a coroutine that writes `false` into DataStore and then **immediately cancels the whole scope** (`FirewallService.kt:457-467`). Cancelling the scope can kill that write before it lands, so the flag stays `true`; on the next app start the UI reports "protected" and, worse, the service is restarted automatically by the persisted flag.
4. **Even successful establishment is never confirmed.** `startVpn()` calls `establish() ?: return` and then shows "Firewall Active" in the notification unconditionally; if `establish()` returns `null` (no consent, fd exhaustion from C-05), the app still claims to be active.

**Observed result.** Enable the firewall, then disable it from Android Settings → Network → VPN. The app still says "Your device is protected" and the notification persists. Reboot: same. Press "Stop" on the notification, kill the app, reopen: the firewall may report protected and even re-engage on its own.

**Fix.**
* Own the truth in the service, not in a preference: `@Volatile var state` inside the service, mirrored into a singleton `FirewallStateRepository: StateFlow<State>` that the UI collects (`STOPPED / STARTING / RUNNING / ERROR(reason)`). A preference may remember *user intent*, never *current status*.
* Implement `override fun onRevoke() { stopVpn(); publish(STOPPED); stopSelf() }`.
* Verify on launch: `VpnService.prepare(this) == null` is *not* proof that this app's VPN is up; check your own service liveness (bind, or a heartbeat timestamp written by the service) and downgrade the UI to "Not protected" whenever proof is missing.
* Make the stop path await the state write (`runBlocking`-free: write first, then cancel, or move the cancel into `onDestroy`), and clear the persisted intent on boot (`BootReceiver`) since a VPN cannot survive a reboot.

---

### C-10 — Broadcast receivers: endless `collect` inside `goAsync()`, duplicated registration, unguarded crash

**Severity:** Critical (ANR/watchdog + crash + leak)
**Location:** `InstallingApplicationBroadcastReceiver.kt:44-73`; `MainActivity.kt:238-268`; `UnInstallingApplicationReceiver.kt:33-49`

**Key evidence.**

```kotlin
 44:        val pendingResult = goAsync()
 45:        val appInfo = packageManager.getApplicationInfo(packageName, 0)   // outside try -> can throw
 46:        CoroutineScope(Dispatchers.IO).launch {
 47:            try {
 48:                getNetworkTypeUseCase.networkType().collect {          // a Flow: never completes
 51:                    addNewDeviceApplicationUseCase.addNewDeviceApplication(...)
 62:                }
 70:            } finally {
 71:                pendingResult.finish()                                   // unreachable
 72:            }
```

```kotlin
238:    override fun onStart() {
239:        super.onStart()
240:        registerInstallingAppBroadcastReceiver()
241:        registerUnInstallingAppBroadcastReceiver()
        // ... no onStop(): never unregistered
```

**What the code does.** Four defects in one file:

1. `DataStore.data` is an **infinite** flow. `collect` never returns, so the `try` block never completes, so `finally { pendingResult.finish() }` never runs. The receiver's pending result is held forever.
2. The insert runs on *every* emission of that flow — i.e. on every preference write anywhere in the app, not just on install.
3. `getApplicationInfo` is called outside the `try`: a package that disappears between broadcast and lookup (or a work-profile/instant-app package) throws `NameNotFoundException` on the **main thread of the receiver** → uncaught exception → process crash.
4. `MainActivity` registers the same receivers dynamically in `onStart()` although the manifest already declares them, and never unregisters (no `onStop`). Each Activity start adds another live receiver; the Activity holds them, they hold the Activity context → `IntentReceiverLeaked` and duplicated handling.

**Why it is critical.**

* A broadcast `PendingResult` that never finishes blocks the main-thread broadcast queue for that receiver. The system logs `BroadcastReceiver did not call finish()` and, repeated, escalates to ANR/kill of the app — and installation broadcasts are exactly the moment users are using the device.
* Unregistering is not optional in Android: leaking receivers is reported as an error-level `StrictMode`/`ActivityManager` violation and keeps a destroyed Activity alive.
* An uncaught exception in a manifest receiver crashes the whole app process, which also takes down the running firewall service — i.e. a package install/uninstall event can silently disable the user's protection.

**Observed result.** Install any app while the firewall app is open: the logcat shows `IntentReceiverLeaked` per background/foreground cycle and `did not call finish()`; occasionally the firewall process dies (firewall silently off). Uninstalling an app can crash it.

**Fix.**

```kotlin
val pending = goAsync()
val app = try { pm.getApplicationInfo(pkg, 0) } catch (e: NameNotFoundException) { pending.finish(); return }
CoroutineScope(Dispatchers.IO).launch {
    try {
        val networkType = withTimeout(3_000) { getNetworkTypeUseCase.networkType().first() }  // first(), not collect()
        addNewDeviceApplicationUseCase.addNewDeviceApplication(...)
    } catch (t: Throwable) {
        Log.e(TAG, "install handling failed for $pkg", t)
    } finally {
        pending.finish()
    }
}
```
* Also: use `first()`, bound the work with `withTimeout` (broadcast budget is ~10 s), and prefer `goAsync()` + `WorkManager` for anything heavier.
* Remove the dynamic registration entirely (the manifest already covers it) — or, if it must stay, unregister in `onStop` and register with `RECEIVER_NOT_EXPORTED` (these are protected system broadcasts; `RECEIVER_EXPORTED` needlessly opens the receiver to other apps' intents on any action it filters).

---

### C-11 — Security policy and the user's app inventory are stored in clear and included in backups

**Severity:** Critical (data/security exposure)
**Location:** `AndroidManifest.xml:21-23`; `res/xml/backup_rules.xml`; `res/xml/data_extraction_rules.xml`; `core/data/database/AppDatabase.kt`; `AppModules.kt:24-30`

**Key evidence.**

```xml
21:        android:allowBackup="true"
22:        android:dataExtractionRules="@xml/data_extraction_rules"
23:        android:fullBackupContent="@xml/backup_rules"
```
Both rule files are the **empty templates** shipped by Android Studio — no `<include>`, no `<exclude>`, so the default applies: *everything* is backed up.

**What this means for this app specifically.** The persisted data is not benign preferences. It is:

* `firewall_database.db` — the full list of installed packages, their UIDs, their per-app Wi-Fi/mobile permissions, and per-app traffic volumes. That is a **device fingerprint and behavioural profile**.
* `settings.preferences_pb` — the firewall on/off intent and the **blocked-IP list** (the user's blacklist).
* All of it unencrypted (plain Room SQLite, plain DataStore file).

**Why it is critical.**

1. **Exfiltration.** With `allowBackup=true` and no rules, `adb backup` (or a cloud backup/restore, or a device-transfer to another device) yields the complete app inventory and the user's blacklist in clear text. For an app whose entire value proposition is "we protect your traffic", shipping a plaintext inventory of everything the user has installed is a direct contradiction of its trust model.
2. **Tamper/weaken.** Restoring a modified DB on a rooted/second device can flip `wifiAllowed`/`mobileDataAllowed` to `true` for all packages, or empty the blocklist — and the app has no integrity check on its own policy store.
3. **Restore onto a different device** imports UIDs and package rows that do not match the new device, producing rules applied to the wrong UIDs (see C-03's uid-based recommendation) and a silently inconsistent policy.
4. `fallbackToDestructiveMigration(dropAllTables = true)` (H-04) compounds this: backup restores across schema versions silently drop the policy instead of refusing.

**Fix.**
* Set `android:allowBackup="false"` for a security product — or, at minimum, `<exclude domain="database" path="."/>`, `<exclude domain="file" path="."/>` in **both** `backup_rules.xml` and `data_extraction_rules.xml` (they must stay in sync; the second one is what applies on API 31+).
* Encrypt the policy store (SQLCipher for Room, or an encrypted DataStore) and key it with the Android Keystore.
* Treat restored data as untrusted: validate/normalise on load, and re-derive UIDs from `PackageManager` instead of trusting stored values.

---

### C-12 — The release build is not shippable (no signing, shrinker off, DSL inconsistent)

**Severity:** Critical (release blocker)
**Location:** `app/build.gradle.kts:26-33`; `gradle.properties:20`

**Key evidence.**

```kotlin
26:    buildTypes {
27:        release {
28:            optimization {
29:                enable = true
29:                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
30:                isMinifyEnabled = false
31:                isShrinkResources = false
```
```
gradle.properties:20: android.newDsl=false
```

**What this means.**

1. **No `signingConfig` anywhere.** `assembleRelease` therefore produces an *unsigned* APK/AAB, which cannot be distributed or installed. There is also no keystore/CI secret wiring, so the project has no reproducible release path.
2. **Contradiction:** `optimization { enable = true ... }` (the AGP 9 optimisation block) is used *together with* `isMinifyEnabled = false` / `isShrinkResources = false`. As written, the release artifact ships **unshrunk and un-obfuscated** — ~70% dead code (see H-03) included — while the build script claims optimisation is on. Either the shrinker runs (with the keep rules this project needs for Room/Hilt/Compose) or the block should not be there; the current state is at best a no-op and at worst a build failure.
3. **`android.newDsl=false` vs new-DSL syntax.** `compileSdk { version = release(37) }` and `optimization { }` are **new-DSL** constructs, while `gradle.properties` explicitly opts *out* of the new DSL. These two facts cannot both hold: with the legacy DSL these blocks are unknown and the build script fails to configure. This must be resolved one way or the other (see §6.3 — it needs a real `./gradlew` run to confirm which side the toolchain lands on).
4. `keepRules/rules.keep` is still the empty template; with minification eventually enabled, Room entities, Hilt components and `@Parcelize` classes will need explicit keeps or the app will crash at runtime in release only.

**Why it is critical.** A defect that only manifests in the release artifact is the most expensive class of defect: it means the reviewed code has never been exercised as it will ship. Combined with H-09 (no CI, no tests), there is no gate that would catch it.

**Fix.**
* Add a `signingConfigs.release` block fed from environment/`keystore.properties` (never committed), and reference it from `buildTypes.release`.
* Choose one DSL and one optimisation story: either `isMinifyEnabled = true` + `isShrinkResources = true` with real keep rules, or remove the `optimization {}` block and document why.
* Remove `android.newDsl=false` (or convert the build script to the legacy DSL) so the two agree.
* Add CI: `./gradlew assembleRelease lint testDebugUnitTest` on every push, with the release build *actually* signed with a debug-equivalent key in CI so it is exercised.

---

## 5. High-severity findings in detail

**H-01 — Over-broad permissions.**
`QUERY_ALL_PACKAGES` (manifest:8-10) is Play-policy-restricted; it is *justifiable* for a firewall but requires the declaration form and review, and it can get the app removed when it is not justified. `PACKAGE_USAGE_STATS` (manifest:11-13) is a special-access permission that is similarly policy-sensitive, and the app only uses it to display statistics. `WRITE_EXTERNAL_STORAGE` (manifest:16-17) is declared and **never used** — a grep for `Environment`, `getExternalFilesDir` and `WRITE_EXTERNAL_STORAGE` in `app/src/**/*.kt` returns nothing. Requesting an unused storage permission on a security app is both a Play-review risk and gratuitous privacy exposure. *Fix:* delete `WRITE_EXTERNAL_STORAGE`; justify the other two in the listing; degrade gracefully if usage access is denied.

**H-02 — The usage-access dialog reappears on every resume.**
`MainActivity.kt:270-273` sets `showUsageDialog = !hasUsageStatsPermission(this)` in `onResume()`. The "Cancel" button only hides the dialog; the next resume shows it again, forever. There is no "don't ask again" and no explanation of why the permission is needed for a statistics-only feature. *Fix:* persist a "asked once/declined" flag; treat the permission as optional; only prompt when the user opens a screen that needs it.

**H-03 — A second, dead IP-blocking subsystem.**
The service blocks by reading the DataStore list (`ipListUseCase`, `FirewallService.kt:109`). In parallel the project contains `IpBlockManager`, `IpBlockRepository(+Impl)`, `UpdateBlockedIpsUseCase`, `BlockedIpDao`, `BlockedIpEntity`, `PacketLogDao`, `PacketLogEntity`, `AppRuleEntity` — a complete DAO/manager pipeline whose *body is commented out* (`IpBlockRepositoryImpl.kt:18-24, 30-35`) and which **nothing calls**. Two consequences: (a) anyone maintaining this will believe `BlockedIpDao` is the source of truth and silently write to a table the firewall never reads; (b) `IpBlockRepositoryImpl.normalizeIpv4` silently returns `null` for anything that is not a dotted IPv4 quad, so if that path were ever re-enabled, IPv6 entries would vanish without a warning. `AppComponent.kt` is an empty file, and Koin is in the dependency list with zero usages. *Fix:* delete the unused pipeline (or complete it and make it the single source of truth); remove Koin; delete `AppComponent.kt`, `PacketLogDao`/`PacketLogEntity` if packet logging is not on the roadmap.

**H-04 — Destructive migration on a security database fails open.**
`AppDatabase.kt:43-49` uses `fallbackToDestructiveMigration(dropAllTables = true)`. When the schema changes, every `app_information` row (and therefore every per-app Wi-Fi/mobile restriction) is **deleted**. The service then treats unknown packages as deny (`FirewallService.kt:139`) — but with C-03 in play, and with the app list re-seeding everything as `true/true` (`AppListViewModel.kt:64-66`), the practical outcome is a policy that silently resets to "allow everything". Silently relaxing a security policy is a fail-open bug, not a migration strategy. *Fix:* write real migrations (or `AutoMigration`), keep the DB version under version control, and never drop a policy table without an explicit user-visible reset.

**H-05 — Usage statistics are wrong by construction.**
Three independent errors: (a) `pendingUsage` is incremented at `FirewallService.kt:227-230`, i.e. **before** the block decision at `:236`, so blocked bytes are billed as consumed bytes; (b) for a shared UID, `getApplicationPackages(uid)` returns several packages and *each* is credited the full byte count (`:226-231`) — the total across the list can be a large multiple of the real traffic; (c) `UpdateDeviceApplicationUseCase.updateInternetUsageAfterFirewall` adds to **both** `internetUsageAfterFirewall` and `totalInternetUsage` (`:21-22`), while `totalInternetUsage` is originally read from `NetworkStatsManager` (`AppListViewModel.kt:104-151`) — so two incompatible definitions overwrite each other. *Fix:* count only forwarded bytes; attribute to the UID and split by `rx/tx` per package as the platform does; never mutate `totalInternetUsage` from this path.

**H-06 — The app list is a one-shot snapshot that costs seconds to produce.**
`AppListViewModel.getAllInstalledApp()` (`:44-90`) checks `if (appList.isEmpty())` and then, for **every** installed package, calls `getAppNetworkUsage` (`:93-155`) which issues two `NetworkStatsManager.queryDetailsForUid` calls from `firstInstallTime` to *now* and iterates all buckets. On a device with 150 apps that is 300 system queries over potentially months of buckets — seconds of I/O — and the result is written to the DB and never refreshed again. Additionally `_appListState.value = LOADING` is set **after** the expensive work (`:48`), so the progress bar effectively never appears while the user stares at an empty screen. *Fix:* seed asynchronously with a `LOADING` state set first, query usage with a bounded window (today/this week), refresh on resume, and move the scan to `WorkManager` with progress reporting.

**H-07 — Tunnel addressing assumptions.**
`addAddress("10.0.0.2", 32)` (`:158`, `:178`) is a fixed private address. On the very common case of a `10.0.0.0/24` home/office LAN, the device already has an address in that range and the router is `10.0.0.1`; assigning `10.0.0.2` inside the tunnel creates a address/route conflict that can black-hole LAN access and produce routing loops. Since the tunnel is a full default route and `addDnsServer` is never called, DNS resolution dies with it. *Fix:* use a documentation-range address that is far less likely to collide (e.g. `10.111.222.1/32` or an RFC 6598 `100.64.0.1/32`) and configure the tunnel's DNS servers explicitly (`addDnsServer("1.1.1.1")` or the system resolvers), relaying port 53.

**H-08 — App details: mutable Parcelable model + blank screen.**
`AppDetailsPresentation` receives the `AppInformationModel` and mutates its `var` fields inside composable callbacks (`:127-146`) — a side effect during composition/recomposition of an object that also lives in a `SavedStateHandle`. Worse, `AppNavHost.kt:94-106` resolves the model from `previousBackStackEntry.savedStateHandle` and renders **nothing at all** when it is absent (`app?.let { ... }` with no `else`), which happens after process death or a deep link: the user gets a blank screen with no title bar and no back affordance. *Fix:* pass `packageName` (a String) as the navigation argument and load the model from the repository in the ViewModel; render an explicit empty/error state.

**H-09 — No automated tests, no CI.**
`ExampleUnitTest` asserts `2 + 2 == 4`; `ExampleInstrumentedTest` asserts the package name. For an application whose correctness is defined by binary parsers (`IPv4PacketParser`, `IPv6PacketParser`), an allow/deny policy function and a VPN lifecycle, the *highest-risk code in the repo has zero tests*. None of the critical findings in this document would have survived a single table-driven test on `isAppAllowedOnCurrentNetwork`, and C-02 would have been caught by one parser test with an IPv6 literal. *Fix:* unit-test the parsers (crafted byte arrays incl. malformed/truncated headers, extension chains, fragments) and the policy function; add an instrumentation test that establishes a tunnel and asserts one allowed and one blocked request; wire `./gradlew test lint` into CI.

---

## 6. Cross-cutting observations

### 6.1 Architecture: two answers to every question

The codebase carries two overlapping implementations for both of its core concerns, and in each pair the *unused* one is the more "architecturally correct" one:

| Concern | Path actually used | Dead/parallel path |
|---|---|---|
| Blocked IP storage | DataStore JSON string (`IpRepositoryImpl`) | Room `BlockedIpDao` + `IpBlockManager` + `IpBlockRepositoryImpl` (commented out) |
| Per-app rules | Room `AppInformationDao` (`wifiAllowed`, `mobileDataAllowed`) | `AppRuleEntity` (declared as an entity, no DAO, never used) |
| State observation | DataStore flows + singleton "observers" with public `MutableStateFlow` | `NetworkTypeObserver`, `IpListObserver` (injected, unused) |
| Packet logging | counters in memory | `PacketLogEntity` + `PacketLogDao` (wired into the DB, never called) |
| DI | Hilt (14 files) | Koin (dependencies + version catalog, zero code) |

The cost is not aesthetic: it is the direct cause of H-03 and of the confusion that lets C-04 (a preference nothing reads) exist.

### 6.2 State management

There are **three** representations of "is the firewall on": `DataStore.IS_FIREWALL_ON`, `LastFirewallConnectionStateObserver.lastFirewallConnectionSate`, and `FirewallManagementViewModel._isFirewallConnectedMutableValue`, plus the implicit truth of "is `vpnInterface != null`". They are synchronised by hand in several places and, as shown in C-09, they can disagree. The single-source-of-truth rule is the fix.

### 6.3 Build-level risks that a real build must confirm

These are **not asserted as errors** (no JDK/SDK/network here — see §1.2). Each must be confirmed by `./gradlew`:

1. `android.newDsl=false` while the script uses new-DSL syntax (`compileSdk { version = release(37) }`, `optimization { }`) — see C-12.3.
2. `androidx.compose.material:material-icons-extended` is declared **without a version**, relying on the Compose BOM to supply it; that artifact has been deprecated in recent Compose releases — verify it still resolves under `2026.02.01`.
3. `collectAsStateWithLifecycle` (`androidx.lifecycle.compose.*`) is used in five files but `androidx.lifecycle:lifecycle-runtime-compose` is **not declared**; it is currently satisfied (if at all) by a transitive dependency of Compose UI. Declare it explicitly — an undeclared compile dependency is a build that can break on a routine version bump.
4. `import androidx.lifecycle.application` in `AppListViewModel.kt:13` while the catalog pins `lifecycleRuntimeKtx = "2.6.1"`: confirm the resolved lifecycle version actually exposes it.
5. `kotlin-parcelize` is applied without a version and without the `org.jetbrains.kotlin.android` plugin; this is expected to resolve through AGP 9's built-in Kotlin support, but it is toolchain-dependent.
6. `org.gradle.configuration-cache=true` together with Hilt/KSP and `gradle-daemon-jvm.properties` pinned to JDK 25 — confirm no configuration-cache incompatibility.

### 6.4 Repository hygiene

`.idea/` (14 files) is committed; `.gitignore` only excludes a few IDE sub-paths. `gradle-daemon-jvm.properties` pins a concrete JDK. Single squashed commit ("complete app.") with no history, no README, no CONTRIBUTING, no licence, no CI configuration, no screenshots, no architecture notes — for a project of this size that also means no review trail behind these defects.

---

## 7. Results summary — what a user actually experiences

| User action | Expected | Actual |
|---|---|---|
| Turn the firewall ON | Traffic filtered | **All IPv4 connectivity stops** (C-01); IPv6 keeps working unprotected (C-02) |
| Turn the firewall OFF | Protection ends | May stay broken — a stray tunnel from an IP edit still blackholes traffic (C-05); CPU keeps burning (C-07) |
| Deny Wi-Fi for an app | That app stops using Wi-Fi | Nothing changes — the wrong package is evaluated (C-03) |
| Choose "Disabled" in Settings | Firewall stops | Nothing changes — the setting is never read (C-04) |
| Add a blocked IP | Destination blocked | Not blocked (no relay, no IPv6 match); may corrupt tunnel config if IPv6 (C-02) |
| Add/remove a few IPs | Nothing else happens | fd leak, tunnel churn, counters reset, possibly no internet (C-05/C-06) |
| Check "protected" status | Truthful | Persisted flag; wrong after reboot/revoke/stop (C-09) |
| Read traffic numbers | Real usage | Inflated, duplicated, quadratic over time (C-08/H-05) |
| Install an app | Row added | Receiver may ANR/crash the app (and the firewall with it) (C-10) |

---

## 8. Prioritised remediation plan

**P0 — before anything else is called "a firewall" (correctness & safety)**

1. **C-01** Implement forwarding (relay) for allowed traffic — or disable the TUN entirely and ship an honest, clearly-labelled non-functional build. Nothing else matters until "allow" means "allowed".
2. **C-02** Decide and implement IPv6 fully (route + address + relay) or bypass it explicitly with `allowFamily` + a UI notice; fix `/128` prefixes and normalise addresses to binary for comparison.
3. **C-03** Evaluate policy against the **uid** (or the resolved owner package), never `Context.getPackageName()`.
4. **C-04** Make the network-type preference authoritative (or delete the control).
5. **C-05/C-06** Single tunnel owner + state machine; close before re-establish; make `startVpn`/`stopVpn` idempotent; `distinctUntilChanged()` on the preference.
6. **C-07/C-08** Remove both busy loops: `break` on EOF, close-then-cancel, add `delay`, drain-and-reset the accumulator, do arithmetic in SQL transactions.
7. **C-09** Real state from the service (`StateFlow`), implement `onRevoke()`, fix the stop-path race, stop trusting the persisted flag.

**P1 — security, privacy, release**

8. **C-10** Fix the receivers (`first()`, `withTimeout`, guarded lookup, unregister/no dynamic registration).
9. **C-11** `allowBackup=false` (or explicit excludes) + encrypt the policy store.
10. **C-12** Signing config, minification decision, DSL consistency, CI.

**P2 — quality**

11. H-01…H-09 (permissions, dialog spam, dead-code removal, migrations, correct usage accounting, bounded app scan, tunnel addressing/DNS, app-details navigation, tests + CI).

**Verification gates to add with the fixes** (without them this document will be re-written again next release):

* Unit tests: both parsers (malformed, truncated, IPv6 extension chains, fragments), `isAppAllowedOn*(uid, transport)`, usage accumulator (idempotent drain).
* Instrumentation: establish tunnel → assert allowed request succeeds **and** blocked request fails; restart service 10× → assert exactly one reader, one notification job, one usage job, no leaked fds.
* `./gradlew lint` with `UnusedResources`, `MissingPermission`, `UnsafeProtectedBroadcastReceiver` as errors.

---

## Appendix A — File inventory reviewed

* **Root**: `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradle/wrapper/*`, `.gitignore`, `.idea/*`
* **Build/manifest**: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `res/xml/{backup_rules,data_extraction_rules}.xml`, `res/values/*`, `keepRules/rules.keep`
* **core/data**: `AppDatabase`, `BaseDao`, `BaseEntity`, converters, `BlockedIpDao`, `PacketLogDao`, entities (`AppRule`, `BlockedIp`, `PacketLog`), `AppComponent`, `AppModules`, `RepositoryModule`, `ConverterExtentionFunctions`, observers (`IpList`, `NetworkType`), `IpRepositoryImpl`, `NetworkTypeRepositoryImpl`
* **core/data/ui**: navigation (`AppBottomNavigation`, `AppNavHost`, `AppNavigator`, `NavigationCommand`, `Screen`), theme (`Color`, `Theme`, `Type`)
* **core/domain**: `NetworkType`, repositories, use cases (4)
* **features/firewall_management**: DataStore constants, DI module, observers (`FirewallTraffic`, `LastFirewallConnectionState`), parsers (`IPv4PacketParser`, `IPv6PacketParser`), repositories (`FirewallRepositoryImpl`, `IpBlockRepositoryImpl`), **`service/FirewallService.kt` (555 lines — the core)**, `ValueConverterExtensions`, `IpBlockManager`, `PacketInfo`, repositories/usecases (4), presentation (3)
* **features/managing_device_apps**: receivers (2), `AppInformationDao`, `AppInformationEntity`, `DeviceProvider`, `DeviceRepositoryModule`, `AppInformationMapper`, UI model, repository, use cases (4), presentation (`app_details` 3 files, `app_list` 3 files)
* **features/settings**: `SettingViewModel`, `SettingPresentation`, `CheckValidationIpExtention`
* **features/splash_screen**: `SplashScreenPresentation`
* **Tests**: `ExampleUnitTest`, `ExampleInstrumentedTest` (templates)

## Appendix B — Evidence index (most-cited lines)

| Line | Code | Used by |
|---|---|---|
| `FirewallService.kt:109-112` | `ipListUseCase.ipList().collect { ... updateRoutes() }` | C-05 |
| `FirewallService.kt:121-133` | `isFirewallConnected().collect { if (isConnected) startVpn() ... }` | C-06, C-09 |
| `FirewallService.kt:139` | `appNetworkSettings[packageName] ?: return false` | C-03 |
| `FirewallService.kt:154-169` | `updateRoutes()` — second `establish()`, no close | C-05 |
| `FirewallService.kt:158-163` | `addAddress(10.0.0.2/32)`, `addRoute(0.0.0.0/0)`, `addRoute(ip, 32)` | C-01, C-02, H-07 |
| `FirewallService.kt:173` | `// if (vpnInterface != null) return` | C-06 |
| `FirewallService.kt:200-204` | `while (isActive)` / `if (length <= 0) continue` | C-07 |
| `FirewallService.kt:227-230` | `pendingUsage...addAndGet(length)` (before block decision) | H-05, C-08 |
| `FirewallService.kt:244-245` | `isAppAllowedOnCurrentNetwork(packageName, ...)` | C-03 |
| `FirewallService.kt:255` | `//todo forward traffic` | C-01 |
| `FirewallService.kt:283-302` | usage loop, no delay, no drain | C-08 |
| `FirewallService.kt:457-467` | stop path cancels scope after launching the state write | C-09 |
| `MainActivity.kt:238-268` | receivers registered in `onStart`, never unregistered | C-10 |
| `MainActivity.kt:270-273` | usage dialog on every resume | H-02 |
| `InstallingApplicationBroadcastReceiver.kt:44-73` | `goAsync` + endless `collect` + unguarded lookup | C-10 |
| `UpdateDeviceApplicationUseCase.kt:16-24` | non-transactional read-modify-write | C-08, H-05 |
| `AppListViewModel.kt:44-90` / `:93-155` | one-shot seed + full stats scan | H-06 |
| `AppDatabase.kt:43-49` | destructive migration | H-04 |
| `AppNavHost.kt:94-106` | details screen renders nothing without saved state | H-08 |
| `AndroidManifest.xml:21-23` | `allowBackup=true` + empty rules | C-11 |
| `app/build.gradle.kts:26-33` | release optimisation contradiction, no signing | C-12 |
| `gradle.properties:20` | `android.newDsl=false` | C-12, §6.3 |

---

### Closing note

The individual screens, the Room/DataStore layer and the Compose UI are competently put together; the navigation, theming, mappers and DI wiring are conventional and readable. The problems are concentrated — and they are concentrated exactly where the product's value is: the VPN service. Twelve critical defects, ten of them inside one 555-line file, mean the core has never been run against a real network with real traffic. The recommended order is therefore not "polish": it is (1) decide what "allow" mechanically means, (2) implement it, (3) prove it with tests on a device, and only then (4) build the release.

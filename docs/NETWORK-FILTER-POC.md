# Little Guardian local network-filter proof of concept

## Goal

Build an opt-in, on-device network filter for Little Guardian. It must work without root, a remote server, an account, cloud DNS or traffic-history collection. This is a staged proof of concept, not a claim that the device is already protected.

The first prototype must not reroute ordinary internet traffic. It exists to prove user consent, VPN lifecycle, packet capture, safe stop/revoke recovery and emulator observability before a full data plane is attempted.

## Android platform constraints

- Use Android `VpnService`, not root firewall commands or Device Owner lockdown.
- Call `VpnService.prepare(activity)` and show Android's system consent before activation. The app must explain the effect in plain language before launching the system screen.
- Android normally has one active VPN service for a user/profile. Detect an active VPN where possible, explain that it must be stopped first, and never switch VPN providers silently.
- A VPN service must declare `android.permission.BIND_VPN_SERVICE` and the `android.net.VpnService` service action.
- On Android 14+ a VPN service that must remain active in the background needs a valid foreground-service type. The `systemExempted` type explicitly includes VPN apps configured through Android's VPN settings, and requires `FOREGROUND_SERVICE_SYSTEM_EXEMPTED`; it must not be assumed available until the system has actually registered the VPN after consent.
- Do not enable always-on VPN, lockdown, automatic boot start or background reactivation during this prototype. Explicitly opt out of Android always-on VPN support until recovery has been proven.
- Call `protect()` for the filter's own upstream sockets in the later forwarding stage to prevent routing loops.
- On user stop, system revoke, process shutdown or tunnel failure, close the TUN descriptor, stop worker threads and foreground notification, and leave the device on its ordinary network.

References:
- Android VPN guide: https://developer.android.com/develop/connectivity/vpn
- VpnService API: https://developer.android.com/reference/android/net/VpnService
- ConnectivityManager.getConnectionOwnerUid: https://developer.android.com/reference/android/net/ConnectivityManager#getConnectionOwnerUid(int,java.net.InetSocketAddress,java.net.InetSocketAddress)
- Android 14 foreground-service types: https://developer.android.com/develop/background-work/services/fgs/service-types

## Staged implementation

### Stage 0 — consent and lifecycle

- **Implemented in the feature branch:** a clearly labelled parent-only control explains the test before showing Android's VPN permission screen; Start and Stop are separate actions.
- The app requests the normal `ACCESS_NETWORK_STATE` permission and checks tracked Android networks for an existing VPN transport. It refuses to replace one automatically. A missing permission, missing ConnectivityManager or failed network scan is an unknown state—not “no VPN”—and blocks startup. This remains a best-effort observation of networks visible to the app; Android's own `VpnService.prepare()` consent is the authoritative hand-off.
- The service establishes one local IPv4 interface address, `10.77.0.1/32`, and deliberately configures zero routes and zero DNS servers. There is no packet reader, packet writer, forwarding socket or filtering engine in this stage.
- A foreground notification says that no routes or DNS servers are installed. The parent screen reports the service state and provides Stop. On Android 14+, the service establishes the empty TUN interface first, then immediately requests the `systemExempted` foreground-service type while the VPN is active; before Android 14 it uses the two-argument foreground API. If Android rejects the service type, startup fails closed, closes the TUN and shows the error.
- Android VPN revocation closes the TUN descriptor and stops the service. Service destruction and explicit Stop also close the descriptor and remove the notification.
- Always-on VPN support is explicitly disabled and there is no boot receiver action for this service.
- JVM tests assert that the tunnel plan has no routes and no DNS servers. Android instrumentation checks the VPN service permission, disabled always-on metadata, and the accessible no-traffic explanation.
- Android 12 emulator instrumentation exercises the real system-consent/start/Stop path. An early instrumentation failure was traced to the test querying the VPN service with MATCH_DEFAULT_ONLY despite the intentional absence of a DEFAULT category; the query was corrected without changing the Android service declaration. Physical-device VPN-provider coexistence, notification behaviour, manual revoke and ordinary-connectivity restoration still require checks on Android 16 hardware. Do not add a default route or DNS server in this stage.

### Stage 1 — harmless packet-capture route

- Route only the documentation-only test prefixes through the TUN: IPv4 `192.0.2.0/24` (TEST-NET-1) and IPv6 `2001:db8::/32`.
- Do not add `0.0.0.0/0`, `::/0`, or a DNS server.
- Parse only enough of each captured IP header to identify IPv4/IPv6, TCP/UDP protocol and packet length. Do not retain payloads, destinations, domains or per-connection history.
- Drop only packets addressed to the routed documentation prefixes. All ordinary internet destinations remain outside the test tunnel.
- Expose only aggregate packet counters for diagnostics; make it clear that this is a plumbing test, not a usable firewall.

### Stage 2 — per-app identity and policy model

- On Android 10/API 29 and later, investigate `ConnectivityManager.getConnectionOwnerUid()` for TCP and UDP connection ownership. It is only available to the active VpnService for the current user and returns an invalid UID when the owner cannot be found.
- Do not infer ownership for ICMP or other unsupported protocols. Do not claim that every packet can be attributed to an app.
- Android 8/9 do not have this public API. Per-app filtering must remain unavailable there until a separately reviewed fallback is implemented and tested.
- The pure `GuardianNetworkFilterPolicy` evaluator is now implemented and covered by JVM tests. It distinguishes explicit allow/deny, no explicit rule, unknown UID, unavailable attribution and unsupported protocol. Deny wins an accidental allow/deny conflict. It is not connected to a live tunnel and does not change network traffic.
- Map resolved UIDs to installed package names and labels without storing personal identifiers or traffic history.
- Add time-window and byte-quota evaluation only after packet ownership and byte accounting are proven.
- Before the real default route exists, no policy decision may affect ordinary traffic.

### Stage 3 — forwarding and DNS

- Select and audit a maintained TUN-to-socket forwarding implementation before passing ordinary traffic through the VPN. Do not write an incomplete TCP stack.
- Prove IPv4 and IPv6 forwarding, MTU/fragmentation behaviour, UDP and TCP, mobile/Wi-Fi handover, captive portals and loss/recovery.
- Treat DNS as a separate subsystem. Test classic UDP/TCP DNS, Android Private DNS (DNS-over-TLS), DNS-over-HTTPS, IPv4/IPv6 resolver paths, negative responses and resolver failure. A port-53-only filter is not a complete domain filter.
- Keep upstream sockets outside the VPN with `protect()` and test that resolver traffic cannot loop back into the TUN.
- Do not log query names, URLs, packet payloads or connection destinations. Only the minimum local aggregate byte counters needed for quotas may be retained.

### Stage 4 — parent controls

- Add explicit per-app allow/deny rules with understandable defaults and a clear explanation of what is and is not covered.
- Add network access windows and byte quotas only after owner attribution and byte accounting are validated.
- Keep TalkBack, SandFly, eSpeak-NG, the launcher, VPN service itself and essential system functions protected from accidental denial. Do not interrupt emergency calling.
- A lost UID, unsupported protocol, DNS failure, service crash or unavailable resolver must produce an explicit safe state and parent-visible explanation. Do not silently report that filtering is active when it is not.

## Required test matrix

1. VPN consent accepted, declined and revoked.
2. Another VPN already active; Little Guardian does not replace it without an explicit parent action.
3. Start, Stop, app force-stop, process death, service destruction and reboot all restore ordinary connectivity; no always-on or lockdown state is left behind.
4. IPv4 and IPv6 packets to the documentation test routes are captured; ordinary HTTPS and DNS traffic are not routed through Stage 1.
5. Verify the TUN worker closes promptly and does not leak descriptors, threads, wake locks or foreground notifications.
6. Verify TCP and UDP UID mapping on API 31 emulator and API 35/36-compatible devices where available; unsupported protocol and unknown UID cases are tested.
7. Test Private DNS, DNS-over-HTTPS and DNS-over-TLS separately before claiming domain filtering.
8. Verify per-app allow/deny, local-day rollover, windows crossing midnight, daylight-saving changes and byte-quota boundaries with synthetic traffic.
9. Confirm TalkBack, SandFly and eSpeak-NG remain usable, and emergency calling is not interrupted.
10. Confirm no network payload, hostname or URL history is persisted or sent anywhere.



## Stage 0 implementation status — 29 December 2026

The first implementation has a parent-only explanation and Start/Stop controls, requests Android's VPN consent, and starts a foreground `VpnService` only after consent. Its TUN plan uses `10.77.0.1/32` with no destination routes and no DNS servers. No packet reader, forwarding socket, packet inspection or filtering rule is present. A persistent notification includes a Stop action. The service closes its descriptor on explicit Stop, Android revoke and service destruction. Android's always-on VPN metadata is explicitly false; no boot receiver starts this service.

The manifest uses `BIND_VPN_SERVICE` for the service and the Android 14 `systemExempted` foreground-service type. Android only allows that foreground-service type for qualifying integrations, including VPN apps configured through Android VPN settings. If the system refuses eligibility, the service reports an error and tears down rather than pretending the filter is active. See the Android foreground-service type requirements: https://developer.android.com/develop/background-work/services/fgs/service-types.

Automated coverage checks the service manifest, accessible explanation, and the empty route/DNS plan. A successful emulator build does not replace the remaining device checks for consent, Stop, revocation, notification behaviour and ordinary connectivity restoration.

## Related implementation reference

RethinkDNS documents an Android firewall approach that captures TCP/UDP connections and asks ConnectivityService for the owning UID on Android 10+, with a separate legacy strategy on older Android versions. Its network forwarding is based on a TUN-to-socket stack. This is useful prior art, not a dependency or a reason to copy its DNS, analytics or remote-resolver behaviour:
https://github.com/theorchidproject/rethink-dns

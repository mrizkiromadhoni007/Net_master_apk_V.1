# IT Support & Network Toolkit — Engineering Documentation

## 1. Project Structure
- `app/src/main/java/com/example/MainActivity.kt` — Entry point, adaptive `NavigationBar` / `NavigationRail`, and `NavHost` routing all 22 modules.
- `app/src/main/java/com/example/ui/viewmodel/ToolkitAppContainer.kt` — Dependency container for Room SQLite, Android Keystore crypto, Repository, Backup/Restore, and Report Generator.
- `app/src/main/java/com/example/core/network/`
  - `CidrCalculator.kt` — IPv4 CIDR `/1` to `/32`, subnet splitter, host enumeration, IPv4/MAC validation.
  - `NetworkDiagnosticsEngine.kt` — ICMP/TCP Ping (`1–100` packets, `100–10000 ms`), Traceroute (max 30 hops), TCP Port Scanner (`1–65535`), Subnet Scanner (`/24–/16` concurrency + rate limit), DNS (`UDP/53` + `DoH`), HTTP Speed Test.
  - `SupportProbesEngine.kt` — Computer service matrix + OUI + Wake-on-LAN, CCTV RTSP `:554` + ONVIF WS-Discovery, Printer RAW `:9100` / IPP `:631` / LPR `:515`, Android Wi-Fi & AP Scanner.
- `app/src/main/java/com/example/core/mikrotik/RouterOsApiClient.kt` — Binary RouterOS API (`8728`) & API-SSL (`8729`) client supporting v6 MD5 challenge and v6.43+/v7 auth.
- `app/src/main/java/com/example/core/modem/ModemMultiVendorEngine.kt` — Adapter profiles & authentic HTTP probes for ZTE, Huawei, FiberHome, TP-Link, Nokia, Generic.
- `app/src/main/java/com/example/core/olt/OltGponEngine.kt` — Telnet CLI session engine & optical dBm/LOS parser for ZTE, Huawei, FiberHome, Generic OLT.
- `app/src/main/java/com/example/core/security/KeystoreCryptoManager.kt` — Hardware-backed `AndroidKeyStore` AES-256-GCM credential encryption.
- `app/src/main/java/com/example/core/ops/` — `BackupRestoreManager.kt`, `ReportGenerator.kt`, `NotificationHelper.kt`, `FeatureCompatibilityRegistry.kt`.
- `app/src/main/java/com/example/data/` — Room SQLite `ToolkitDatabase.kt`, `Entities.kt`, `Daos.kt`, `ToolkitRepository.kt`.
- `app/src/main/java/com/example/ui/` — Theme, reusable NOC components, ViewModels (`NetworkToolsViewModel`, `InfraViewModel`, `OpsViewModel`), and Compose screens for all 22 modules.

## 2. SQLite Database Schema (Room v1)
1. `managed_devices`: Encrypted device vault (MikroTik, Modem, OLT, NVR, Printer, Computer) storing `encryptedPassword` & `passwordIv`.
2. `ip_subnets`: IPAM CIDR blocks, VLAN ID, gateway, and location.
3. `ip_allocations`: Static/reserved IPv4 allocations linked via ForeignKey (`CASCADE`) to `ip_subnets`.
4. `olt_odps`: ODP codes, OLT host, PON interface, splitter ratio (`1:8`, `1:16`), and field location.
5. `onu_records`: ONU serial numbers, VLAN, optical RX/TX dBm, `ONLINE/OFFLINE/LOS` status, and `sourceMode` (`LIVE_OLT` vs `FIELD_RECORDED`).
6. `customers`: Corporate, Hotel, ISP, RT/RW Net, and Public customer mappings with live probe latency/status.
7. `diagnostic_results`: Persisted Ping, Traceroute, Port Scan, Subnet Scan, DNS, Speed Test, CCTV, and Printer outputs.
8. `audit_logs`: Full operational trail of probes, errors, confirmations, backups, and alerts.
9. `config_snapshots`: Pre-change configuration snapshots captured before applying RouterOS/Modem mutations.

## 3. API & Protocol Documentation
- **MikroTik RouterOS Binary API (`8728` / `8729` TLS)**:
  - Encodes variable-length words (1–5 bytes) and parses `!re`, `!trap`, `!done`, `!fatal` sentences.
  - Supports RouterOS v6.43+/v7 single-step `/login` (`=name=`, `=password=`) and pre-6.43 MD5 challenge-response (`=response=00<md5>`).
  - Queries: `/system/resource/print`, `/interface/print`, `/interface/monitor-traffic`, `/ip/dhcp-server/lease/print`, `/ppp/active/print`, `/queue/simple/print`, `/queue/tree/print`, `/ip/firewall/filter/print`, `/ip/firewall/nat/print`, `/ip/route/print`, `/system/backup/save`, `/log/print`.
- **Multi-Vendor Modem Adapters**:
  - Real HTTP/HTTPS reachability + authentication probes (no auth bypass) for ZTE, Huawei, FiberHome, TP-Link, Nokia, and Generic gateways.
  - Pre-change snapshot stored in `config_snapshots` + confirmation dialog before WAN/Reboot actions.
- **OLT/GPON Telnet CLI (`23`)**:
  - Telnet IAC option negotiation + vendor CLI profiles for ZTE (`C300/C320`), Huawei (`MA5608T/MA5800`), FiberHome (`AN5516`), and Generic OLT.
- **Field Support Protocols**:
  - RTSP `OPTIONS` probe on TCP `554`, ONVIF WS-Discovery UDP multicast `239.255.255.250:3702`, Printer RAW `9100` (PJL/ESC-P), IPP `631` binary `Get-Printer-Attributes`, LPR `515` RFC 1179 queue check, Wake-on-LAN UDP/9 Magic Packet.

## 4. Build Instructions
- Debug APK: `gradle :app:assembleDebug` -> `app/build/outputs/apk/debug/app-debug.apk`
- Release APK: Set `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` environment variables (or configure upload keystore in AI Studio) and run `gradle :app:assembleRelease` -> `app/build/outputs/apk/release/app-release.apk`
- Unit & Robolectric Tests: `gradle :app:testDebugUnitTest`

## 5. Known Limitations
1. Android 11+ SELinux blocks reading `/proc/net/arp` from unprivileged apps; MAC discovery falls back to OUI/manual input.
2. Unprivileged Android kernels may block raw ICMP sockets; Ping & Traceroute automatically detect this and report TCP probe fallback clearly.
3. ISP-locked Modem WebUI firmwares (ZTE/Huawei/FiberHome/Nokia) vary in CSRF/RSA login tokens and require live hardware verification before claiming production write support.
4. OLT live CLI uses Telnet (`23`) on management VLAN; SSH/SNMPv3 transport is not bundled.
5. Android UI & architecture use Kotlin + Jetpack Compose per platform guidelines while preserving clean modular protocol layers.

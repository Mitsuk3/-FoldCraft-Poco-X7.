# Astra Launcher V0.42 — P2P recovery

- Refresh official relay discovery after failures; keep previously successful regional relay list, deduplicate nodes, and defer to native defaults when no extra nodes are available. No independent relay was provisioned or certified.
- Clear expired native VPN requests, reject late requests, handle failed foreground service startup, avoid stale VPN notification restarts, and preserve explicit permission denial/revocation.
- Retry recoverable Terracotta/EasyTier failures up to three times with exponential delays. Reuse host native room where possible, refresh approved guest target from private lobby, preserve five-digit room and member credentials, maintain authenticated guest heartbeat. No new public discovery, bypass, or telemetry.
- Display local diagnostic of network type, VPN, relay list and error status; keep existing log export and previous features.
- Device acceptance tests still required: two devices on Wi-Fi; host Wi-Fi/guest mobile; reverse roles; change guest network during game; temporarily disconnect and reconnect host; deny/revoke VPN; verify old code, membership, mods and world survive; test unreachable node directory and VPN timeout. Native binary unchanged; Java bridge modified. Build/signature verification is not a physical network test.
- Version code 1381. No Cloud hosting or layout changes.

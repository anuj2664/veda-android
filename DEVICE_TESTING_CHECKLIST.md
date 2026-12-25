# Veda Android Real-Device Testing Checklist

1. **Permissions & Setup**
   - Grant Microphone, Phone, Call Log, Contacts, Overlay, Accessibility, Notification Listener, Write Settings, and Battery Exemption.
   - Confirm API Key is saved securely inside `EncryptedSharedPreferences`.

2. **Background Reliability (Xiaomi / Vivo / Oppo / Samsung)**
   - Run `OemBatteryGuard.openAutoStartSettings(context)` and enable Auto-Start.
   - Reboot phone and confirm `BootReceiver` restarts `JarvisCoreService`.

3. **Offline Fallback Test**
   - Turn on Airplane mode and test "What time is it?" or "Open Wi-Fi panel" to verify `OfflineCommandFallback`.

4. **Floating Transparent HUD**
   - Open WhatsApp or YouTube and confirm `JarvisOverlayHud` stays draggable, translucent, and updates status live.

5. **Security Verification**
   - Confirm `SecurityPinHelper` locks out for 30s after 5 wrong attempts.
   - Confirm `network_security_config.xml` blocks plain HTTP traffic.
   - Verify `SecurityIntegrityGuard.evaluate(context)` reports lock screen status cleanly.

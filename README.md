# RENZO WITHOUT: Stage 2, revision 6

Package `com.renzo.without`, Java, minSdk 29, compile/target SDK 37.

## Build
Push to GitHub and open the Actions tab, or open in Android Studio (JDK 17, SDK platform 37.0, Build Tools 37.0.0).

    ./gradlew :parser:parserTest :app:assembleDebug :app:assembleRelease :sample:assembleDebug

The workflow uploads `renzo-without-apks` with three APKs. **The Release APK is for TESTING only: it is signed with the debug key.**

## Features in this stage
GAID card, app grid (launcher apps, newest first), UPDATE APPS, selection (tap; long-press a selected app to show it in the cards),
SDK detection from DEX, SDK chooser (long-press card 2), copy buttons, CLEAR CAPTURED (active app only), local storage.

## Not implemented
VPN, passive capture, TLS inspection. Only the `CaptureEngine` interface exists, nothing calls it,
so no SDK identifiers are captured and card 2 / FULL EXPORT stay empty.

## Device checklist (all pending)
1. GAID shows a value, and NOT FOUND after the advertising ID is deleted in Android settings.
2. App grid shows names, icons and SDK badges.
3. Selection survives a restart; long-press switches the active app.
4. UPDATE APPS picks up a newly installed app (shown NOT SCANNED until selected).
5. Rotate during the first scan: no crash.
6. GAID card copies; the other two cards say there is nothing to copy.
7. Sample app: with your own proxy set and its CA installed, the issuer shown is the proxy CA; without the CA the request fails.

## Limits
- SDK detection is a string match; obfuscation can hide an SDK and a match does not mean it runs.
- Apps targeting Android 7+ do not trust user CAs unless they opt in.
- Parser field names and host rules are not verified against live SDK traffic.

See VERIFICATION.txt.

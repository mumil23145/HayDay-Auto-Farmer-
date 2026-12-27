# HayDay Auto Farmer — 0.5.0 (development build)

## What's new
- Added a user-consented Android `MediaProjection` foreground service.
- Added read-only live screen capture using `ImageReader`.
- Frames are analyzed against the currently selected farm's saved field-center points.
- The app reports counts of RIPE / EMPTY / GROWING / UNKNOWN fields.
- Added UI controls to start and stop screen analysis.
- Screen capture stops when the user revokes projection or taps stop.

## Important limitations
- This build is **not an APK** and has not been compiled in this environment (Android SDK/Gradle are unavailable here).
- The analyzer is a heuristic prototype. It has not been calibrated against real Hay Day screenshots, and its counts must not be treated as verified crop detection.
- This build is read-only: it does not tap, harvest, plant, list items for sale, or switch Supercell ID accounts.
- Account switching remains a user-confirmed manual step. Never store Supercell ID passwords, email credentials, or verification codes in this app.
- MediaProjection consent is required each time capture starts. Keep Hay Day visible in the foreground for meaningful analysis.

## Build
Open the `HayDayAutoFarmer` folder in Android Studio (Hedgehog or newer), allow Gradle sync, then Build > Build Bundle(s) / APK(s) > Build APK(s).

## Test sequence
1. Install on a test device (Android 8.0+; Android 14+ is recommended for testing modern foreground-service behavior).
2. Add a farm profile and calibrate field center points for the current screen resolution.
3. Open Hay Day and leave it visible.
4. Tap **بدء تحليل شاشة Hay Day (قراءة فقط)** and approve Android's screen-capture prompt.
5. Compare the reported counts with the actual field states. Do not enable automated taps based on this prototype.
6. Tap **إيقاف تحليل الشاشة** to end capture.

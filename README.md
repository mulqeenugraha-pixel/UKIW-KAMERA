# AZAM CAMERA — Android source v3 (development build)

Kotlin + CameraX starter project, intended for testing on OPPO Reno12 F 5G (CPH2637).

## Implemented in this revision
- Rear/front camera toggle.
- Photo capture with CameraX quality-priority mode.
- FHD video capture with CameraX quality fallback.
- 0.6x / 1x / 2x zoom shortcuts and continuous zoom slider.
- Animated 220 ms zoom transitions for the preset zoom buttons.
- Exposure compensation slider.
- Best-effort Camera2 request for video stabilization.
- Saves photos/videos to public gallery folders `Pictures/AZAM CAMERA` and `Movies/AZAM CAMERA`.
- Optional, subtle offline contrast tuning for JPEG photos up to 8 MP. This is conventional image processing, **not AI**; larger photos are left untouched to avoid memory pressure and resolution loss.

## AI status — not connected yet
The requested dual AI modes are planned but are not falsely represented as working:
- **On-device AI:** requires a compatible enhancement model (for example a licensed `.tflite` model), model validation, and device-performance testing. No model is bundled in this source.
- **Cloud AI:** requires a backend endpoint, authentication, privacy/consent handling, upload limits, and a provider/model choice. No endpoint or API key is embedded in the app. Do not put secret API keys directly in an APK.

The app currently displays an explicit status that on-device model and cloud server are not connected. The offline switch is a basic natural-processing experiment, not AI enhancement.

## Device-dependent limitations
- 0.6x is clamped to the minimum zoom ratio exposed by the camera HAL. A true ultra-wide lens handoff during a recording depends on OPPO's logical multi-camera implementation and firmware; this cannot be guaranteed by CameraX.
- Preset zoom transitions are animated. When the camera HAL changes physical lenses, a brief exposure/color shift or handoff may still occur.
- Video stabilization is requested through Camera2Interop but is best-effort and must be tested on-device.
- This project requests FHD video; it does not promise 4K. Photo resolution, HDR, frame rate, stabilization, and supported use-case combinations depend on device firmware and CameraX capabilities.

## Build
Open this folder in Android Studio with JDK 17 and Android SDK 35, then build the `app` debug variant. The GitHub Actions workflow can build a debug APK after the project is pushed to a GitHub repository.

This is source code, not a tested release APK. It has not been built or tested on the target OPPO phone in this environment.

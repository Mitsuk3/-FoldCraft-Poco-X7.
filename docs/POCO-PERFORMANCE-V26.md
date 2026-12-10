# Astra V0.26 — JoJo landscape lock

- Explicit fixed landscape request for JoJo; Normal retains sensorLandscape.
- Reassert orientation on initial creation, resume, focus and configuration changes. No infinite recreate loop.
- UI scale overrides density only, leaving rotation and dimensions to Android.
- Added an Android instrumentation test for actual window aspect ratio and JoJo header.
- V0.25 dashboard and updater preserved. No changes to game rendering or controls.
- The previous video showed Normal in landscape; root cause of the newly reported V0.25 issue is not confirmed. Device policies, floating/multiwindow mode can still override Activity orientation requests.
- Build and instrumentation execution pending. No device validation claimed.

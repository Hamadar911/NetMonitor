# Net Monitor — updated Android project

Android Java project for Android 11+.

## Features
- Samples device-wide live receive/transmit speed every 250 ms.
- Persistent foreground notification with live download/upload rates.
- Expanded notification includes current-month and today totals for Mobile Data, Wi-Fi, and combined usage.
- Refreshes usage totals every 30 seconds and live speed notification about once per second.
- Attempts a compact numeric rate in the status-bar notification icon. Android/Samsung controls icon sizing and may render the icon very small or monochrome; arbitrary text beside the clock is not a supported Android app API.
- Restarts monitoring after reboot only if previously enabled.
- Arabic and English resources follow device locale.

## Required setup
1. Install and open Net Monitor.
2. Tap **Enable usage access** and enable Usage access for Net Monitor in Android Settings.
3. Return to the app and start monitoring.
4. Expand the persistent notification to see monthly and daily totals.

## Important Android limitations
- Android's `NetworkStatsManager` usage history is protected by the special Usage Access setting. Without it, totals are not available.
- Wi-Fi usage is queried from Android's device network statistics.
- Mobile usage can be unavailable on some Android/Samsung/carrier builds because the system requires a subscriber identifier that ordinary apps are not always allowed to read. If the carrier/build denies the query, mobile totals may show zero; this is an OS restriction, not a calculated estimate.
- The app reports combined device traffic for live speed. Usage totals are queried separately for Wi-Fi and Mobile Data from Android's network history.
- A third-party app cannot force arbitrary text into the status bar beside the clock. This project uses the notification's small icon as a compact numeric indicator, but Samsung/Android may simplify or hide it depending on status-bar settings and available space.
- Lock-screen content follows the user's Android/Samsung privacy settings. The app cannot override a choice to hide notification content.
- Android may throttle visible notification refreshes. 250 ms is the sampling interval, not a guarantee that the UI updates four times per second.

## Build
Push this project to GitHub. The Actions workflow builds `app-debug.apk` and uploads it as `NetMonitor-debug-apk`.

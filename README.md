# Net Monitor (Android Java)

Standalone Android 11+ project for Samsung and other Android devices.

## Current behavior
- Samples device-wide receive/transmit byte counters every 250 ms.
- Shows a persistent foreground-service notification with download/upload speeds.
- Notification channel requests public lock-screen visibility; actual display depends on Android/Samsung lock-screen notification settings.
- Restarts monitoring after reboot only if monitoring was enabled before reboot.
- Arabic and English resources follow the device locale.
- Measures combined device traffic (Wi-Fi + mobile); it does not yet split the totals by transport or per app.

## Platform limits
A normal third-party app cannot put arbitrary live text directly beside the status-bar clock, Wi-Fi, or battery icons. Android shows the app's small status-bar notification icon; the numeric speeds are in the ongoing notification. Android/Samsung may throttle visible notification updates, so 250 ms is the sampling interval, not a promise that the notification text refreshes four times per second. The service refreshes the notification no more than once per second to avoid excessive updates.

The app cannot override a user's lock-screen privacy choice. It requests public visibility, but if Samsung is configured to hide notification content, Android may redact the speed text. The user must allow this app's notification content on the lock screen in system settings.

## Build
Open this folder in Android Studio with JDK 17, or push it to GitHub and run the included Actions workflow. The workflow produces a debug APK (not a signed release).

## Samsung setup
1. Install and open the app.
2. Tap Start monitoring and allow notifications.
3. In Settings > Notifications > Lock screen notifications, allow this app's content if desired.
4. In Settings > Apps > Net Monitor > Battery, allow background activity / unrestricted use if Samsung stops the service.

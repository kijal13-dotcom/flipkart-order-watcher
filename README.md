# Flipkart Order Watcher - ANDROID APP v2.2
## New in v2.2
- NEW: Shipped alerts
- NEW: Delivered alerts
- NEW: Daily Summary WhatsApp at 9 PM (customizable time)
  Example: "DAILY SUMMARY - 29 Nov 2026 / New: 3 / Cancelled: 1 / Returns: 1 / Shipped: 2 / Delivered: 1 / Total New Order Value: Rs 1,497"
- All alerts tick on/off: New, Cancelled, Returns, Shipped, Delivered, Daily Summary
- Same: No extension, no browser, APK via GitHub Actions

## How Daily Summary works
- Worker runs every 15 min, checks if current time is past your summary time (default 21:00) and summary not yet sent today
- Counts are stored per-day in SharedPrefs: todayNew, todayCancelled, todayReturn, todayShipped, todayDelivered, todayValue
- At midnight counters reset automatically (date check)
- You can change summary time in app (e.g. 20:00, 21:30)

## Build APK without Android Studio
See BUILD_APK.md - Upload to GitHub > Actions > Build APK > Download Artifact > Install

## Install
1. Download APK from GitHub Actions > Install > Allow Unknown Sources
2. Open app > WhatsApp number > Mode > Save
3. Login Seller Hub once > Start Watching > Battery Unrestricted > Allow Notifications
4. Test WhatsApp - sends New + Cancelled + Return + Shipped + Delivered + Summary samples

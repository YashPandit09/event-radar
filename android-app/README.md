# MaukaScout for Android (`v4.1.0`)

Kotlin + Jetpack Compose + Material 3 companion app backed by **Supabase (Postgres + Auth + RLS)**, designed with a unified **Cream, Ink Black, and Burnt Orange** visual identity (dynamic color OFF, real `24dp` frosted-glass Header & Bottom Bar on API 31+, `95%` tint fallback on API 26–30, simulated-glass cards with Cream & Burnt Orange `HoloCardFrame` sheen, `SpecularButton`, `FoldSendButton`, `BellToggleButton`, and `RadarSplash`).

## Features
- **Events & Internships** tabs with score/date/deadline sorting, **`Closing Soon`** filter chip, location/fee/status chips, and scroll-safe `45%` release-only swipe gestures with Undo.
- **Detail sheets** include browser links, Copy Link, Share, Google Maps directions, Add to Calendar, Log Person and per-item reminders.
- **Calendar & Search:** Swipe the month grid left or right or use the arrows. Short months preserve your preferred day when you return. Agenda and cross-category search remain available.
- **Reliability & Security:** AES-256-GCM Keystore token storage, Mutex-guarded token refresh, offline queue with UTC conflict resolution, HTTPS-only `network_security_config.xml`, R8 minification & resource shrinking, `allowBackup="false"`, and local crash log export.
- **Notifications and widget** open the relevant record. Settings shows notification access, sound and alarm diagnostics, test buttons and scheduled reminders.
- **My week** groups counts, upcoming registrations, discoveries, deadlines and application follow-ups in an opaque sheet. Tap a row to open its details.
- **Animation** keeps the slow card shimmer synchronized with the display. Scrolling and releasing a card leave the light and tilt continuous. Send buttons animate while waiting for a response and disabled buttons skip shimmer updates.

## My week and discovery

Open **My week** in either feed to see newly discovered opportunities since Sunday IST, closing dates, the next booked event, a weekend itinerary and active applications. The plan reserves your registered dates first and fits other high-rated events into the remaining days. Times are often unknown, so matching dates warn of a possible overlap. The travel estimate adds a single ticket price to a clear fare or fare range. Ambiguous team or variable costs stay separate.

Combine filters in the horizontal bar. Tap **Upcoming** or **Open** to clear the selection. The 7, 30 and 90 day windows use event starts or internship deadlines. Skipped items and rejections are available through their filters and typed search. Open applications appear below unhandled roles. A closed listing can still be opened for reference.

**Mark all as seen** clears the current batch on this phone without changing statuses. Personal notes use the same offline queue and timestamp reconciliation as status changes. Application dates, reminders and review history are specific to the phone. Signing out clears the local application dates and seen markers. Interviews and follow-ups for tracked roles appear on the calendar.

## How tracking works

| Choice | Feed and reminders |
| --- | --- |
| Interested | One alert for the registration deadline. If the deadline is unknown, the event start date is used. |
| Registered | Grouped at the bottom in score and date order. Still available in the Registered filter, Calendar and typed search. No registration alerts, deadline badges, Closing Soon matches or widget rows. Change status in the detail sheet. |
| Saved internship | One alert for a known application deadline. Applied and later stages have no deadline reminders. |
| Follow-up | One reminder on the selected date at 9 AM IST. |

Deadline alerts target 9 AM IST two calendar days before the date. An item marked inside that window gets a single catch-up alert while still eligible. Android can delay delivery. The bell mutes that item's deadline on this device. Venue changes, attendance and application follow-ups have separate settings. The master switch also pauses follow-ups. Test notifications are independent. Calendar apps and subscribed ICS feeds manage their own reminders.

Explicit logout clears local lists, application dates and pending edits. Check the pending count before confirming. If a remembered session expires, signing back in with the same account retains the offline queue. Dates entered in the application tracker stay on that phone.

In **Settings → Alert types & quiet hours**, weekly discoveries, registration changes, deadlines and follow-ups have independent switches. The first refresh establishes a baseline. The app checks for new scout cycles and changed dates, venues or cancellations on sync. These are local alerts, so they depend on the scout detecting changes. Attendance reminders are opt-in at 6 PM IST the previous day. Quiet hours default to 10 PM through 8 AM IST. Expired reminders are discarded.

Status changes are queued locally before upload. The widget, startup and alarm delivery use cached data with pending changes applied. A newer timestamp from Sheets or Supabase still wins.

## Automatic updates

The Sunday job publishes both feeds through `sync_supabase.py --weekly` after the scout completes. The app fetches them on launch and checks when you return or reconnect if the last successful feed refresh was at least a minute ago. It checks every five minutes while open. On a remembered device Android also schedules a network-connected refresh every four hours. Battery restrictions, offline time and force-stop can delay background work.

An additional network-constrained job is eligible from 10 AM IST on Sunday. **My week** and the scout section in Settings show when the phone last fetched both feeds successfully. The scout completion time reflects research on the computer.

These updates include the events, internships and reminder schedule. To upgrade the Android software itself, use an APK signed with the same key and the existing `com.yashpandit.eventradar` package. The launcher label is MaukaScout. The old package name and notification channel IDs preserve data and settings.

## Empty-result regression check

The shared empty card is an ordinary row inside each scrolling list. Keep scrolling on the parent. Test a known search term and a term that matches nothing, then clear the query. In Events select Closing Soon, then Registered to force an empty intersection. In Interns combine Closing Soon and Applied. Clear each combination and confirm the original lists return in the same process. The calendar agenda with no dated entries uses the same card.

## Offline Android checks

Use a disposable, unlocked Android emulator in English. Set `ANDROID_HOME` and `JAVA_HOME` and use a Gradle installation with the project dependencies cached. Run from `android-app` in PowerShell.

```powershell
.\qa\run.ps1 -Serial emulator-5590 -Gradle gradle
```

The script generates a separate project under `build/scout-checks` and installs only `com.yashpandit.eventradar.qa`. It checks the emulator identity and the test APK's lack of internet permission. It clears the test package for a full run. The fixture supplies sample listings and rejects writes. Tests drive the actual Compose screens, intercept outgoing intents, check state across process restarts, damage sample cache rows and wait for a scheduled test notification. The first five suites share state and run in order. A passing offline run does not verify real credentials, the production backend, external apps or a vendor's banner policy.

The widget test temporarily allows the emulator's QA package to host its own widget. It verifies that registration removes the deadline and that undoing the status restores it. The test then deletes its widget and revokes the temporary binding permission.

## Local Setup & Build
1. Run `../supabase/schema.sql` (and `../supabase/migration_v2_4.sql` if upgrading an older database) in Supabase SQL Editor.
2. Create your account under **Supabase → Authentication → Users**, and **disable public sign-ups**.
3. Create `local.properties` in `android-app` and fill in your **public** Supabase URL & Anon Key (never commit `local.properties` or embed the `service_role` / `sb_secret_*` key in the APK):
   ```properties
   supabase.url=https://<your-project>.supabase.co
   supabase.anonKey=<your-anon-key>
   ```
4. Build release APK & Play-ready App Bundle (`.aab`):
   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.6.7-hotspot"
   # Run from android-app using an installed Gradle 9.2.0 distribution.
   gradle :app:compileDebugUnitTestKotlin :app:assembleRelease :app:bundleRelease
   ```
   *(If `keystore.properties` is absent, Gradle falls back to the local debug keystore so personal USB installs update in place without wiping session/cache.)*

The dependency-free Kotlin checks have a standalone entry point. After compiling the debug tests, run from `android-app` in PowerShell.

```powershell
$stdlib = Get-ChildItem "$HOME\.gradle\caches\modules-2\files-2.1\org.jetbrains.kotlin\kotlin-stdlib\2.0.21" -Recurse -Filter kotlin-stdlib-2.0.21.jar | Select-Object -First 1
$classes = "app\build\tmp\kotlin-classes"
& "$env:JAVA_HOME\bin\java.exe" -cp "$classes\debug;$classes\debugUnitTest;$($stdlib.FullName)" com.yashpandit.eventradar.RadarLogicUnitRunnerKt
```

## Production Release Checklist (Before Any External Deployment)
- [ ] **Release Signing:** Copy `keystore.properties.example` → `keystore.properties`, generate an upload key *outside* this repo, and store a second encrypted backup. *(Switching from debug signing requires one uninstall; flush offline queue first.)*
- [ ] **Supabase Auth & RLS:** Confirm public sign-ups are OFF and every table enforces `owner_id = auth.uid()` RLS policies.
- [ ] **Google Sheet Trigger:** Paste `../supabase/sheet_on_edit.gs` into Apps Script and verify manual Sheet edits update `status_changed_at`.
- [ ] **Device Settings (OnePlus / OxygenOS / ColorOS)** — Use **Settings → Notification Status** to check permissions, sound and banners. Test an alert before changing exact alarm or battery settings.
- [ ] **Verify Backups:** Keep a copy of `local.properties`, `keystore.properties`, and your `.jks` file outside the repo.
- [ ] **Pre-release checks:** Confirm `tests/test_backend_v24.py` and `RadarLogicUnitRunner.kt` pass, R8 `assembleRelease` & `bundleRelease` succeed with zero lint errors, and secret scanning finds no keys in `app/src`.

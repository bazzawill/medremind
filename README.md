# MedRemind — Android + Smartwatch Medication Tracker & Reminder

An Android medication tracker and reminder app built with **Kotlin**, **Jetpack Compose**, **Room**, **AlarmManager**, and a **Wear OS companion app**.

## Features

- **Australian PBS Medication Autofill & Strength Suggestions**
  - Syncs the latest Australian **PBS Public Data API v3** schedule (~6,000 distinct listings) once a month into a local Room cache for instant, offline autocomplete by **generic** or **brand** name (e.g., *Diabex (Metformin)*) with tappable **Dosage / Strength** chips (`li_form`).
  - Manual free-text entry always works seamlessly for OTC medicines and supplements.
  - PBS data attribution: *Copyright (c) Commonwealth of Australia, Department of Health and Aged Care*.
- **Multiple Medications & Flexible Schedules**
  - Add unlimited medications with name, dosage, instructions, and color tags.
  - Multiple dose times per day per medication (e.g., 8:00 AM, 2:00 PM, 8:00 PM).
  - Supports **Daily**, **Specific Days of Week** (e.g., Mon / Wed / Fri), and **Every N Days** schedules.
  - Pause/resume or edit any medication without losing history.
- **Phone + Watch Notifications with Direct "Mark as Taken"**
  - High-priority notifications (`IMPORTANCE_HIGH`, `VISIBILITY_PUBLIC`, `setLocalOnly(false)`) automatically bridge to paired smartwatches (**Wear OS**, **Samsung Galaxy Watch**, **Garmin**, **Fitbit**, etc.).
  - Explicit `WearableExtender` actions with `setShowsUserInterface(false)` let you tap **Mark as Taken** (or **Skip**) directly on your watch or phone lock screen without unlocking your phone.
  - Marking a dose taken on either device immediately dismisses the notification on **both** phone and watch and cancels pending repeat alarms.
- **Persistent 10-Minute Repeat Reminders**
  - If a dose is not marked taken, `DoseAlarmReceiver` automatically schedules an exact wake alarm (`setExactAndAllowWhileIdle`) every **10 minutes** (configurable per medication or globally in Settings).
  - Repeat reminders cancel and re-post the notification with `setOnlyAlertOnce(false)` so both phone and watch actively buzz again every 10 minutes.
  - Survives Doze mode, app updates, timezone changes, and device reboots (`BootCompletedReceiver`).
- **Wear OS Companion App (`:wear`) with Escalating ~5s Wrist Vibration & Night Mode Support**
  - Triggers a native **~5.2-second increasing-intensity vibration** + full-screen watch alert with a prominent **Mark as Taken** button on every due dose and 10-minute repeat (designed specifically so alerts are unmistakable even on watches with weak default notification haptics like the Pixel Watch 1).
  - **Respects Night / Bedtime / DND / Theater Mode**: While the watch is in Bedtime Mode or Do Not Disturb, watch alerts stay completely silent and dark, then automatically trigger as soon as you wake up and exit Bedtime/DND mode (unless already marked taken on your phone).
  - **Automatic Wearable Fallback**: Uses an explicit RPC ACK from the Wear OS companion app; if the Wear OS app is not installed (or you use a Garmin, Fitbit, or unlinked watch), notifications automatically bridge from the phone (`setLocalOnly(false)`) with inline **Mark as Taken** / **Skip** actions.
  - Pressing **Mark as Taken** on either device immediately halts vibration, dismisses the alert on both phone and watch, and cancels the 10-minute repeat loop.
  - Browse today's schedule directly on your wrist (`ScalingLazyColumn`) and test wrist haptics anytime with **Test 5s Buzz**.
- **History & Adherence**
  - Tracks taken, skipped, and due doses with adherence percentage and exact taken timestamps.
- **Built-in Watch & Phone Test Alert**
  - In **Settings**, tap **Test Alert** to immediately verify notifications and the **Mark as Taken** button on both your phone and watch.

## Project Structure

```text
├── shared/   # Pure Kotlin models, Wearable Data Layer payloads, and ScheduleCalculator
├── app/      # Android Phone app (Compose Material 3, Room DB, AlarmManager, Notification bridging)
└── wear/     # Wear OS companion app (Wear Compose, DataClient & MessageClient sync)
```

## Building & Running

### Prerequisites
- **Android Studio** (Koala / Ladybug or newer) with **Android SDK 34** and **JDK 17**.
- Or command-line Android SDK (`ANDROID_HOME`) + Gradle 8.7 (or Android Studio's bundled Gradle).

### Open in Android Studio
1. Open the `medremind` folder in Android Studio.
2. Let Gradle sync complete (uses `gradle/libs.versions.toml` and `gradle/wrapper/gradle-wrapper.properties`).
3. Run the **`app`** configuration on your Android phone.
4. *(Optional, for Wear OS watches)* Run the **`wear`** configuration on your paired Wear OS watch.
   - Note: Even without installing `:wear`, bridged phone notifications with the **Mark as Taken** action work out of the box on Wear OS, Galaxy Watch, Garmin, and Fitbit watches.

### Recommended Phone Setup After Install
1. Allow **Notifications** when prompted (Android 13+).
2. Allow **Alarms & Reminders (Exact Alarms)** from the in-app banner or **Settings** (Android 12+) so 10-minute repeat alerts fire precisely.
3. For Samsung/Xiaomi/OnePlus devices, disable battery optimization for **MedRemind** (shortcut provided in **Settings → Battery Optimization Settings**).
4. Tap **Settings → Test Alert** to confirm notifications pop on both your phone and watch.

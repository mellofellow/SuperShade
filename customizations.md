markdown
# OnePlus Nord N10 5G Shade Customizations

This repository contains custom modifications to **SuperShade** tailored for a **Motorola Moto G Stylus (Android 16)** with **Shizuku**, replicating the **OnePlus Nord N10 5G** notification shade and quick settings behavior.

---

## 1. Summary of Code Changes

### Quick Settings Grid (`OnePlus` Theme)
* **`app/src/main/java/com/supershade/ui/shade/pixel/PixelTilePill.kt`**
  * Replaced the wide rectangular pill `Surface` with a centered `Column` containing a `CircleShape` icon container (`40.dp` collapsed / `52.dp` expanded) and a single-line bottom label shown only when expanded (`showLabel = isExpanded`).
* **`app/src/main/java/com/supershade/ui/shade/pixel/PixelQuickSettingsGrid.kt`**
  * Updated collapsed layout to **6 columns** (1 single row of 6 circular icons) and expanded layout to **4 columns** (`if (isExpanded) 4 else 6`).
  * Updated `DraggablePixelTileGrid` from 2 columns to **4 columns** (`chunked(4)` and `rowIdx * 4`).
* **`app/src/main/java/com/supershade/domain/tile/TileRepository.kt`**
  * Appended `DEFAULT_TILES` whenever `userConfigured + systemTokens` returns fewer than 8 tiles so Motorola's limited `sysui_qs_tiles` list never leaves blank columns on the right side of the grid.
* **`app/src/main/java/com/supershade/ui/settings/SettingsScreen.kt`**
  * Renamed the UI theme display labels `"Pixel"` and `"Pixel ↻"` to `"OnePlus"` and `"OnePlus ↻"` while preserving `ShadeTheme.Pixel` internally.

### Out-of-the-Box Defaults
* **`app/src/main/java/com/supershade/settings/ShadeSettings.kt`**
  * Set default theme to `ShadeTheme.Pixel` (**OnePlus**) and default gesture mode to `SplitGestureMode.TOGETHER`.
* **`app/src/main/java/com/supershade/service/ShadeService.kt`**
  * Initialized `currentSplitMode` to `SplitGestureMode.TOGETHER`.
* **`app/src/main/java/com/supershade/service/SuperShadeAccessibilityService.kt`**
  * Initialized `currentSplitGestureMode` to `SplitGestureMode.TOGETHER`.

### Top-Bezel Pull-Down Sensitivity
* **`app/src/main/java/com/supershade/service/SuperShadeAccessibilityService.kt`**
  * Increased `TYPE_ACCESSIBILITY_OVERLAY` status-bar capture height `extra` from `20dp` to `36dp`.
  * Lowered `dragThreshold` from `14f * density` to `6f * density` (`8f` min).
  * Simplified pull triggers (`yVelocity > 250f * density && deltaY > 4f * density` and `deltaY > dragThreshold`) so natural diagonal thumb swipes from the top bezel open the shade on the first pull.
* **`app/src/main/java/com/supershade/overlay/GestureOverlay.kt`**
  * Set secondary fallback overlay height to `32dp` and background color to `0x01000000` (invisible).

### One-Swipe Notification Dismissal (Including Ongoing / Media Alerts)
* **`app/src/main/java/com/supershade/ui/shade/FluidSwipeToDismiss.kt`**
  * Replaced `.draggable(Orientation.Horizontal)` with `.pointerInput` + `detectHorizontalDragGestures` calling `change.consume()` so `Together` mode's vertical scroll never steals horizontal dismissal swipes.
  * Lowered `thresholdPx` to `widthPx * 0.12f` and `flingVelocityPx` to `220.dp.toPx()`, and removed post-dismiss snap-back animations.
* **`app/src/main/java/com/supershade/ui/shade/NotificationCard.kt`**
  * Set `enableStartToEnd = true` and `enableEndToStart = true` on all cards so ongoing/non-clearable notifications glide smoothly without 18% rubber-band resistance.
* **`app/src/main/java/com/supershade/domain/notification/NotificationRepository.kt`**
  * Added `dismissedOngoingKeys` so manually swiped ongoing/media alerts (e.g., Podcast Republic) remain hidden until `refresh()` is triggered.
  * Detected incoming calls (`Notification.CATEGORY_CALL` or `EXTRA_TEMPLATE` containing `CallStyle`) inside `onNotificationPosted` to send `fullScreenIntent` / `contentIntent` and emit `_newNotifications`, ensuring unlocked incoming calls pop up even while **Block System Shade** is active.

* **`app/src/main/java/com/supershade/ui/shade/NotificationFeed.kt`**
  * Removed the `it.isClearable` restriction from `clearableFiltered` so **Clear all** dismisses all unpinned notifications.

### Jitter-Free Slow Closing & Unblurred Pop-Ups
* **`app/src/main/java/com/supershade/ui/shade/ShadeRoot.kt`**
  * Moved `.pointerInput(...)` *above* `.graphicsLayer { translationY = dragOffset.value }` and calculated vertical offset directly from `dy` (`change.position.y - down.position.y`) instead of accumulating `deltaY`, eliminating coordinate oscillation during slow upward drags.
  * Removed the duplicate `.draggable(...)` modifier from the bottom drag handle so only one gesture detector drives `dragOffset`.
  * Tuned `dismissThresholdPx = 54.dp`, `velocityThresholdPxPerSec = 450.dp`, and `minSwipeUp = 56f * px`.
* **`app/src/main/java/com/supershade/service/HeadsUpOverlay.kt`**
  * Removed `FLAG_BLUR_BEHIND` and `blurBehindRadius` from `WindowManager.LayoutParams`.

---

## 2. Device & ADB Setup (Moto G Stylus / Android 16)

1. **Side-by-Side Coexistence:**
   * `app/build.gradle` uses `applicationIdSuffix ".debug"` (`com.supershade.debug`), allowing this custom build to stay installed alongside the official release (`com.supershade`).
2. **Unlock Android 16 Restricted Settings:**
   * Tap **Grant** on Accessibility inside SuperShade -> dismiss the *"Restricted setting"* dialog -> open **Settings > Apps > SuperShade > ⋮ (top right) > Allow restricted settings** -> grant **Accessibility**, **Notification Access**, **Display over other apps**, and **Shizuku**.
3. **Disable Native Motorola Pop-Up Screen Blur (Run Once via ADB or Shizuku):**
   ```bash
   adb.exe shell settings put global heads_up_notifications_enabled 0
   adb.exe shell settings put global disable_window_blurs 1
   ```
   adb.exe shell settings put global heads_up_notifications_enabled 1
   adb.exe shell settings put global disable_window_blurs 1

---

## 3. Prompt Template for Future Upstream Syncs

> *"I am customizing SuperShade (Android 16, Moto G Stylus, Shizuku enabled) to match the OnePlus Nord N10 5G shade:*
> 1. *In `PixelTilePill.kt` and `PixelQuickSettingsGrid.kt`, render circular icon-only tiles (`40.dp`) in a single 6-column row when collapsed, expanding to a 4-column grid (`52.dp` circles with bottom labels) when pulled down, and keep `DraggablePixelTileGrid` at 4 columns.*
> 2. *In `TileRepository.kt`, pad `tokens` with `DEFAULT_TILES` if fewer than 8 tiles are returned so columns never leave empty right-side gaps.*
> 3. *In `SettingsScreen.kt`, rename the `'Pixel'` theme display labels to `'OnePlus'` (keeping `ShadeTheme.Pixel` internally), and default `ShadeSettings.kt`, `ShadeService.kt`, and `SuperShadeAccessibilityService.kt` to `ShadeTheme.Pixel` + `SplitGestureMode.TOGETHER`.*
> 4. *In `SuperShadeAccessibilityService.kt`, set top-bezel capture `extra = 36dp`, `dragThreshold = 6dp`, and allow diagonal pull-downs (`deltaY > dragThreshold`).*
> 5. *In `FluidSwipeToDismiss.kt`, `NotificationCard.kt`, `NotificationRepository.kt`, and `NotificationFeed.kt`, lock horizontal swipes with `detectHorizontalDragGestures` + `change.consume()`, enable swiping on ongoing/non-clearable alerts, and persist dismissed ongoing keys until refresh.*
> 6. *In `HeadsUpOverlay.kt` and `ShadeRoot.kt`, strip `FLAG_BLUR_BEHIND`, remove duplicate bottom-handle `.draggable`, and place `.pointerInput` above `.graphicsLayer { translationY = dragOffset.value }` tracking `dy` directly from `down.position.y` for jitter-free slow closing."*


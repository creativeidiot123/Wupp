# Wupp 2 Preview

A separate Material 3 Android app for testing the [unified inbox rebuild](../docs/WUPP_REBUILD_PLAN.md). Run the `next` configuration in Android Studio. The preview installs as `com.wupp.app.preview`, alongside `com.wupp.app`.

Personal and Work are sample accounts. Their messages stay on this device. The debug build can also link real accounts. It hides the samples while a real inbox is active. The release variant of this module remains offline. Neither variant imports data from the original app.

## Test a real account in the debug build

Wupp is unofficial. Linking can lead to temporary or permanent restrictions. Use an authorized test account. Build the matching native library first. A debug APK without it can only run the simulator.

1. Open **Chats → Accounts → Link WhatsApp** on the test device. Read the warning before continuing. On your primary phone open **WhatsApp → Linked devices → Link a device** and scan the code. Closing the dialog cancels an unfinished request. Check Linked devices if the scan was already accepted.
2. Receive a new direct or group text, or tap **New Chat**, enter an international number with + and choose a sending account. Opening a chat only saves a local row. Check the recipient before sending. The preview does not verify numbers, import earlier chats or support quoted replies, media or status sync.
3. Link a second account and restart the app. Check that each account reconnects separately. Send a text while offline, then reconnect. An unconfirmed send must never be resubmitted automatically. Switch networks and put the app in the background. Android can limit background delivery.
4. Unlink one account and check the other still works. If logout is not confirmed, remove the device from the primary phone. A clean disconnect frees the slot. Use **Remove** for a signed-out slot. Link again and check that the new device cannot see the previous inbox or send its queued messages. Local files remain on the device. Do not rely on this preview for message retention.

## Try the two-account flow

Open **Accounts** from the Chats menu and tap the pencil beside an account. Change the local name, choose a swatch, enter a six-digit RGB color or choose **No color**. **Automatic** restores the default accent. The name stays visible on uncolored chat rows. Saving these preferences leaves the account ID, messages and sign-in unchanged.

1. **Chats** opens with both accounts. Open the three-dot menu, choose **Accounts**, turn off the Work connection and dismiss the sheet.
2. Select **Work** in the horizontal filter strip. Open **Compose Developers**, check the account in the header, swipe right on a message, type a reply and send.
3. Return to Chats. Select **Personal**, open its copy of the group and write a draft without sending.
4. Close and reopen the preview. Check the pending Work reply and the Personal draft.
5. Turn Work back on. The simulated send completes for Work alone. Use **Receive** to add an incoming group message to either online account.

Tap a selected filter again to clear it. **Groups** and **People** can be combined with an account filter. Enable **Unread** in **Edit filters**. Long-press a chat and use the pin action to pin or unpin it. Inbox search checks titles, previews and drafts. In a group, tap Search. In a direct chat, choose Search messages from the menu. Type at least two characters and use the arrows to jump between matches in loaded messages. Swipe horizontally between **Chats**, **Updates** and **You**, or tap the floating navigation bar. **Updates** shows sample text statuses for both accounts; tap one to view it, and use **Update** in the Accounts sheet to add a new one. The list and conversation appear side by side in wide windows.

## Build and verify

Use the same JDK and Android SDK as the existing project. With Gradle available on PATH, run the following from the repository root.

```sh
gradle :next:assembleDebug :next:testDebugUnitTest :next:lintDebug
gradle :next:installDebug
```

The output is `next/build/outputs/apk/debug/next-debug.apk`. Only live linking requires the new Rust library. Production releases still target `:app`.

## Boundaries

Each preview account has a separate Room database, pending queue, connection state and delivery coroutine. The inbox combines summaries using account and chat IDs. The simulator exercises process restarts and independent delivery. Calls, attachments and new-message notifications are outside this preview.

## Build and test the Web adapter

The [Web engine](../engine) uses the pinned Rust Web client. Only the debug manifest requests Internet access. The instrumentation tests use temporary stores without starting a socket. Never reuse an installed account or the original app's session files.

On Windows, install the Android NDK and the matching Rust target. For an x86_64 emulator run these commands from the repository root.

```powershell
.\engine\build-android.ps1 -Abi x86_64
.\gradlew.bat :next:assembleDebug :next:assembleDebugAndroidTest --no-daemon --console=plain
adb install -r next/build/outputs/apk/debug/next-debug.apk
adb install -r next/build/outputs/apk/androidTest/debug/next-debug-androidTest.apk
adb shell am instrument -w -e class com.wupp.next.WebSessionTest com.wupp.app.preview.test/androidx.test.runner.AndroidJUnitRunner
```

The script stages only `libwupp_web.so` for the selected ABI under `next/src/debug/jniLibs`. For an ARM64 phone use `-Abi arm64-v8a` with the `aarch64-linux-android` Rust target. Rebuild the library after changing Rust. The normal simulator works without native libraries.

- `WebSession.use` scopes one Room database and one native handle to a block. Opening constructs a local client. Starting the connection is explicit. Rust owns four independent slots and a separate SQLite store per slot under Android's no-backup directory. Handles change on every open.
- Rebuild the native library when updating this adapter. Room files are scoped to the slot and a SHA-256 fingerprint of the linked device’s public identity key. A missing fingerprint stops the open. An unpaired client cannot attach a populated store. Old slot-only files stay on disk and are never imported automatically because they have no verified owner.
- Supported incoming text and revokes go through the SDK durability hook. Rust combines whole batches for up to 8 ms, with a limit of 256 records and 1 MiB of record data. A failed Room transaction fails the hook. Redelivery is not guaranteed. History import, status and media are outside this adapter.
- Room marks a pending text unconfirmed before submission. A matching echo, server acknowledgement or delivery receipt can confirm it. Read and delivered receipts only advance direct chats. One group member's receipt proves at most that the text was sent. An uncertain send stays unconfirmed across restarts without automatic retry.
- The engine checks both directions of the local phone and LID mapping for the current account. A verified pair reuses an existing chat. Separate histories are preserved if both already exist.
- The debug application owns the sessions. A single foreground service keeps linked accounts active with a generic notification. It starts while the app is visible and stops after the last account disconnects. There is no boot receiver or automatic service restart. Going away waits five seconds. Network switches use one shared observer and ignore the first four seconds and repeats within 20 seconds.
- The engine saves waits per slot. Stream errors 429 and 503 pause for three minutes and one minute respectively. Temporary bans use the reported duration or a 24-hour fallback. Other terminal refusals wait an hour. A stopped driver can reopen once behind the same wait. A required client update stops the current session without permanently blocking the store.
- A clean unlink archives the blocked session directory on the same device. Only a confirmed server response counts as remote logout. A signed-out store stays blocked until explicitly removed from the slot. Neither action erases the old files.
- Shutdown waits for the SDK to release the store and the batch worker to finish. If this fails or takes over 30 seconds, the slot stays unavailable for the rest of the process.

Live QR linking, linked-session restoration, message exchange and server logout require separate testing with authorized accounts. Never enable the connection on a sample queue.

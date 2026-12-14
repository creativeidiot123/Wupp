# Wupp 2 Preview

A separate Material 3 Android app for testing the [unified inbox rebuild](../docs/WUPP_REBUILD_PLAN.md). Run the `next` configuration in Android Studio. The preview installs as `com.wupp.app.preview`, alongside `com.wupp.app`.

**All messages are local.** Personal and Work are synthetic accounts. The preview does not link to WhatsApp, import the original app’s data, or request Internet access. Sent indicates acceptance by the local simulator. Use sample text only. The preview stores drafts and message history on the device.

## Try the two-account flow

1. **Chats** opens with both accounts. Open the three-dot menu, choose **Accounts**, turn off the Work connection and dismiss the sheet.
2. Select **Work** in the horizontal filter strip. Open **Compose Developers**, check the account in the header, swipe right on a message, type a reply and send.
3. Return to Chats. Select **Personal**, open its copy of the group and write a draft without sending.
4. Close and reopen the preview. Check the pending Work reply and the Personal draft.
5. Turn Work back on. The simulated send completes for Work alone. Use **Receive** to add an incoming group message to either online account.

Tap a selected filter again to clear it. **Groups** and **People** can be combined with an account filter. Enable **Unread** in **Edit filters**. Long-press a chat and use the pin action to pin or unpin it. Inbox search checks titles, previews and drafts. Conversation search filters loaded messages. Swipe horizontally between **Chats**, **Updates** and **You**, or tap the floating navigation bar. **Updates** shows sample text statuses for both accounts; tap one to view it, and use **Update** in the Accounts sheet to add a new one. The list and conversation appear side by side in wide windows.

## Build and verify

Use the same JDK and Android SDK as the existing project. With Gradle available on PATH, run the following from the repository root.

```sh
gradle :next:assembleDebug :next:testDebugUnitTest :next:lintDebug
gradle :next:installDebug
```

The output is `next/build/outputs/apk/debug/next-debug.apk`. This module does not require the Rust toolchain or the old native library. Production releases still target `:app`.

## Boundaries

Each preview account has a separate Room database, pending queue, connection state and delivery coroutine. The inbox combines summaries using account and chat IDs. The simulator exercises process restarts and independent delivery. A live adapter still needs session isolation, explicit acknowledgement and error handling, deletion and expiry support, and lifecycle testing before any real linking. No calls, attachments or background notifications are implemented in this preview.

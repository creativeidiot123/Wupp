# Wupp 2 · Native Material 3 rebuild

**Decision** — Build a new Android app and Rust bridge beside the existing app. Keep Wupp’s recognizable chat experience, multiple linked accounts in one unified inbox and the Web transport. Rewrite the code Wupp owns for sessions, storage, sync, delivery and notifications. Keep the existing protocol library pinned behind a small adapter initially. Reimplementing authentication, encryption or the wire protocol would expand the riskiest part of the project.

**Account risk remains.** Wupp would still be an unofficial linked client. WhatsApp says that even a past link to an unofficial app can lead to a temporary or permanent restriction. Removing automation and respecting message lifetimes are worthwhile on their own. Neither establishes approval or a measurable reduction in ban risk. Disclose this before linking and in release notes. Offer a way to open official WhatsApp. See [WhatsApp’s linked-device guidance](https://faq.whatsapp.com/378279804439436/?cms_platform=android&locale=en_US) and [terms](https://www.whatsapp.com/legal/terms-of-service).

## What stays familiar

Use the [current Wupp UI source](../app/src/main/java/com/wa/beastclient/ui) as the reference for appearance and gestures. The showcase image predates the current UI. Compare the two builds using the same synthetic data, device, palette, font scale and motion settings. Keep the floating bar and horizontal paging with **Chats**, **Updates** and **You**. Omit Communities and Calls.

| Surface | Keep | Simplify |
| --- | --- | --- |
| Inbox | Collapsing Chats heading, connected filters, pinned rows, expressive avatars, compact previews, search and unread badges | Default to all accounts. Combine Groups, People or Unread with an account filter. Tap an active filter again to clear it. Manage accounts from the menu or You. |
| Conversation | Stacked group avatars, sender colors, bubble shapes, quoted replies, reactions, receipt glyphs, swipe to reply, scroll position and jump to latest | One composer with attachment, text and send or microphone. Long press for contextual actions. No floating tools over the newest message. |
| Layout | Light and dark palettes, typography, rounded surfaces, subtle haptics, two panes on wide screens | Follow the system by default. Use Material surfaces and one motion scheme. Remove blur layers, wallpaper editors, forced refresh rate and per-chat styling. |
| Feedback | Drafts, pending and failed states, inline connection feedback | Keep cached chats readable offline. Show an actionable banner only when needed. Never imply delivery from a local enqueue. |
| Settings | Manage accounts and unlink individually, notifications, media and storage, appearance, local app lock, about | Use sensible defaults. No experimental panel, community prompts or in-app APK installer. |

Port small pieces with tests, starting with `WuppTokens.kt`, `ReceiptTicks.kt`, the geometry in `WuppAdaptive.kt`, and the reading-position helpers. Preserve asset licenses. Rebuild screens from state and callbacks. Even `WuppTheme.kt` currently references a stealth setting, so extract only the tokens and rendering behavior needed for these screens.

## Multiple accounts in one app

**Core requirement** — Keep all linked accounts connected together while sync is running. Start with two in the prototype and test up to four before release, matching the [current capacity](../app/src/main/java/com/wa/beastclient/domain/accounts/ProcessSlot.kt). With one account, hide redundant account labels and filters.

- **One timeline of chats.** Merge pinned and recent rows across accounts. Show a short label such as Personal or Work alongside an optional color mark. Keep separate threads when the same person or group appears twice. Search and unread counts follow the selected filter. Filtering never disconnects other accounts.
- **Clear sender identity.** Show the account in the chat header and beside the composer. Replies, retries, media and notification actions stay with the original account even if the filter changes. For a new chat or external share from All accounts, choose the sender before choosing the recipient. Never switch senders automatically.
- **Independent controls.** Show connection status and unread counts in the account picker. Keep notification and sync preferences per account and appearance app-wide. A failed link, cooldown or logout affects only that account. If an account becomes unavailable, pause its sends and show what needs attention.

## Why start fresh

At the reference revision, `ChatScreen.kt` has 10,597 lines, `HomeScreen.kt` 10,374, `WaRealtimeService.kt` 9,041 and `MainViewModel.kt` 4,154. Both screens take the same view model. The manifest declares 28 permissions and three extra account processes. The Kotlin bridge declares 81 native methods. These counts show how much code is coupled together. Crash causes and performance bottlenecks still need measurement.

Three dependencies make a straight copy especially expensive.

- [StealthMatrixManager](../app/src/main/java/com/wa/beastclient/domain/stealth/StealthMatrixManager.kt) mixes appearance and media with ghost presence, hidden played and typing signals, anti-delete and disappearing-message immunity. Those five behaviors default to enabled. Start from an explicit list of allowed preferences.
- [SyncWatchdogJobService](../app/src/main/java/com/wa/beastclient/core/service/SyncWatchdogJobService.kt) can restart sync, run scheduled sends, flush the outbox and revive account processes. The service and Rust runtime also handle recovery. Give each decision one owner.
- [The Rust client](../rustbridge/src/client.rs) includes both Web and Android companion paths. The Android option is already disabled in release builds. Omit it from the new crate entirely, including the version overrides, mobile dependencies and fallback code.

## Release scope

**First working build** — Link accounts individually by QR, restore both sessions, combine direct and group conversations in one inbox, page through history, send and receive plain text, reply, save independent drafts and unlink one account while the other stays online. Include offline sends, failure recovery and ordinary deletion and expiry from the beginning. A build with fake transport must support the same screens and failure states without signing in.

**Status (view only)** — The Updates tab lists contacts' text statuses from every linked account. The same person in two accounts stays two rows. Viewing marks an update seen and sends WhatsApp's normal viewed receipt, which follows the account's own read-receipt privacy setting. Updates vanish after 24 hours or when their author deletes them, and a replay never restores them. No posting, replies, reactions or hidden viewing.

**Before replacing the current app** — Add search, unread counts, mentions, reactions, mute, archive, pin, normal receipts and typing, edit and delete, notifications, photos, documents, video attachments, voice notes and local app lock. Start with system pickers, tap-to-download and bounded caches. Use the official app for calls, unsupported content and unsupported new-chat flows. Show an honest placeholder if there is no direct handoff.

**Leave out** — Native voice/video calls, call recording, automatic replies or scheduled sends, stealth and manual receipt tricks, keeping deleted or expired content, edit archives, view-once capture, presence history, hidden forwarding attribution, bulk contact checks, vaults, status publishing, channels, communities, AI tools, sticker studio, transcription, custom camera and editor, live location and advanced group administration. Support ordinary incoming group messages. Unsupported content must never crash the timeline or trigger automatic downloads.

Distinguish outgoing automation from incoming compatibility. The old Android scheduler dispatches messages. [Rust scheduled.rs](../rustbridge/src/scheduled.rs) handles incoming delayed reveals. Test that locked content stays hidden until authorized and cancelled content never appears. Keep a safe placeholder until that behavior works.

## Architecture

Start with one new Android application module `:next` and one new Rust crate `engine/`. Keep screen, data and platform code in packages until a real dependency boundary justifies another module. The new build must work without depending on `:app`, the old native library or its service.

### Language split

Rust owns everything that speaks the protocol or touches keys. Kotlin owns everything Android shows, stores for the user or grants permission for. Data crosses the bridge as decoded, ready-to-store records.

| Component | Language | Owner |
| --- | --- | --- |
| WhatsApp protocol | Rust | `engine/` wrapping the pinned library |
| Encryption and decryption | Rust | `engine/` |
| WebSocket connections | Rust | `engine/`, one client per account |
| Message synchronisation | Rust | `engine/` decodes history and live events, then hands batches to Kotlin |
| Background message processing | Rust | `engine/` decrypts, decodes and deduplicates on its own runtime |
| Media encryption and processing | Rust | `engine/` streams upload and download through file descriptors |
| Multi-account session management | Rust | `engine/` session registry: handles, generations, clients, in-session reconnect |
| Protocol session storage | Rust | `engine/` SQLite store per account. Kotlin never reads it. |
| Chat history database (Room) | Kotlin | Repositories, one database per account |
| Notifications | Kotlin | Notification owner, posts only after a Room commit |
| Android background services | Kotlin | Engine host service: decides when the engine may run |
| UI / Material 3 | Kotlin + Compose | Screens and view models |
| Camera and microphone access | Kotlin | System pickers and recorders. Rust receives finished files only. |

| Owner | Responsibility | Boundary |
| --- | --- | --- |
| Compose and screen view models | Render immutable inbox, conversation, linking and settings state. Handle user actions and local UI state. | No database entities, JNI calls, service references or global configuration objects in composables. |
| Kotlin repositories and Room | Use a separate database, draft store, media directory and durable outbox per account. Merge paged chat summaries and search results in memory with a stable sort. Commit each event batch from Rust in one transaction. | Every conversation uses `(accountId, chatId)`. Never combine threads by phone number. Only lightweight account metadata and app preferences are shared. |
| Kotlin engine host | Start and stop the engine with the Android lifecycle: foreground service, connectivity, Doze and user unlink requests. Bound total background work. | Decides *when* the engine runs, never *how* a session behaves. Holds no protocol state. The selected inbox filter has no authority over routing. |
| Rust engine | Wrap the pinned Web library. Own the session registry, one client and protocol store per account. Bind every command, callback and transfer to an explicit session handle and generation. | Each session has a generation counter and independent cancellation. Reject stale events after unlink. Never use a global current account. |
| Android integrations | Notifications, file picking and playback, camera and microphone, app lock and recovery after process death. | Default to foreground use. Offer background messaging only after measuring delivery, battery and lifecycle behavior. Make limitations clear when sync is paused. |

### Crossing the bridge

The bridge is the hot path. The [current bridge](../rustbridge/src/runtime.rs) sends one JSON string per event over 81 native methods. The new bridge must follow these rules from the first commit.

- **Batch JNI calls.** Rust pushes events in batches, bounded by count and a short time window. Kotlin commits a batch in one Room transaction. History sync never makes one JNI call per message.
- **No per-message JSON.** Use one compact binary encoding for bridge records, encoded once in Rust and decoded once in Kotlin. Keep JSON only for rare, small control calls if it stays simpler.
- **Indexed, paged reads.** Room indexes every inbox and timeline query. The UI uses Paging for chat history and never loads a whole conversation.
- **Few recompositions.** Lists use stable keys and immutable item models. View models expose only what a screen draws. Typing and presence updates are coalesced before they reach state.
- **Stream media.** Rust reads and writes media through file descriptors or chunked streams. Neither side holds a whole video or document in memory. Thumbnails are decoded at display size.
- **Events, not polling.** Rust calls back when something happens. Kotlin suspends on a channel. No timers that ask the engine whether anything changed.
- **Narrow surface.** Aim for a small set of native methods that take a session handle and a batch, not one method per feature.

### Prove session isolation early

The [current bridge](../rustbridge/src/runtime.rs) has a process-wide client and callback. [AccountSlots](../app/src/main/java/com/wa/beastclient/domain/accounts/AccountSlots.kt) therefore gives each extra account its own Android process. The new design should first test two simultaneous clients sharing one Rust runtime with independent session handles. Check the pinned library for shared mutable state, including caches and shutdown behavior. If independent clients cannot coexist safely, isolate the engines in separate service processes behind the same interface. Keep one Android UI in either design.

Use a stable local account ID across restarts. Include it in navigation, notification identities, attachment cache keys, pending actions and database lookups. Reject stale or missing account references. On unlink, invalidate the handle, cancel that account’s workers and alerts, and block pending sends until the user resolves them. A newly linked identity must never inherit an old queue.

### Critical paths to prove

1. **Incoming message.** Validate the session and event, deduplicate by account, conversation and message identity, then update message, summary and unread state in one transaction. Notify after commit. Replay after interruption must produce one row and one alert at most. Apply backpressure to durable events and coalesce typing updates. Verify the library’s replay behavior before relying on it.
2. **Outgoing message.** Keep the useful design in [MessageOutbox](../app/src/main/java/com/wa/beastclient/core/service/MessageOutbox.kt). Persist the pending bubble and send intent atomically with a stable ID. One worker per account preserves order per conversation. Reconcile acknowledgements and echoes. If acceptance is uncertain, reconcile before retrying or show an explicit uncertain state. Never promise exactly-once delivery.
3. **Reconnect.** Let the protocol library handle transient socket recovery within a session. The Rust session registry handles session lifecycle. The Kotlin engine host observes recovery and only starts or stops the engine. Bound retries, honor server cooldowns and persist restrictions across restarts. Stop on revocation, rejection or required user action. No device impersonation, automatic relinking or attempts to bypass restrictions.
4. **Deletion and expiry.** Keep only the current permitted content. Remove revoked or expired bodies, search hits, quoted previews, stale notifications and unreferenced private media. Preserve a minimal deletion marker where needed to prevent replay. Schedule expiry independently of socket checks and recheck on resume, including offline.
5. **Resource limits.** Index chat and timeline queries. Load only visible pages and thumbnails. Bound concurrent downloads, deduplicate requests, stream large files and trim caches without deleting pending attachments. Keep message text, identifiers, QR codes and keys out of logs.

## Build sequence

Keep the current app buildable throughout. Scope Gradle tasks explicitly when introducing the second app. The existing [release workflow](../.github/workflows/release.yml) runs a root-level `assembleRelease` and collects APKs under `app/`. Keep production on `:app:assembleRelease` and build `:next:assembleDebug` in a separate preview job. Never publish preview artifacts through the current updater.

| Step | Work | Evidence required to advance |
| --- | --- | --- |
| 1. Reference and prototype | Capture both themes and interaction tests. Add `:next` in [settings.gradle.kts](../settings.gradle.kts) with a separate preview ID, two synthetic accounts sharing a contact and a fake transport. | Both apps install side by side. Filter the unified inbox, open a group, scroll back, swipe to reply and see a pending message. No WhatsApp account or network required. |
| 2. Storage and delivery | Implement the new Room schema, migrations, paged reads, outbox and a fake clock. Port relevant behavioral tests from [the existing suite](../app/src/test/java/com/wa/beastclient). | Use identical chat and message IDs on both accounts. Inject duplicate, late and reordered events, process death before and after acceptance, revoked content, missing files and expiry while offline. No misrouted replies, shared drafts, duplicate rows or silent data loss. |
| 3. Web adapter | Build the minimal Rust crate with its own library name. Test two simultaneous sessions, then four. Inspect the resolved Cargo feature tree and APK contents. | Start with synthetic events. With authorized test accounts, prove independent linking, restoration, delivery, cooldown and logout. Unlink A while B sends. A must stay disconnected and B must finish. No legacy JNI library packaged. |
| 4. Daily use | Add the remaining release scope in small increments. Start notifications with open-chat only. Request microphone and notification access in context. | Open an alert for A while viewing B and verify the sender. Test denied permissions, muted chats, hidden previews, locked app, slow media, low storage, background limits and large groups on physical Android devices. |
| 5. Upgrade and release | Rehearse the transition below, benchmark a release build, update CI, README, screenshots and account-risk notice. | Ship a preview first. Stop rollout on duplicate sends, lost drafts, cross-account exposure, unexpected reconnects, crashes during upgrade or unexplained account warnings. |

## Protect existing installations

- **Preview** uses a separate application ID such as `com.wupp.app.preview` and fresh storage. Never silently copy an active session or attach two engines to one store. Existing Wupp can still run its own schedules and sync while installed. Explain this before testing.
- **Before an in-place update**, retain `com.wupp.app`, signing identity and a higher version code only after rehearsing an upgrade. Ensure old receivers, jobs, alarms, notification actions and slot processes cannot restart or dispatch work. Run the migration check before starting any engine. Support skipped versions.
- **Inventory offline** across the default files directory and `accounts/<id>/`. Check `wa_ui.db` (Room v18 at the reference revision), `wa_rust.db`, drafts, scheduled preferences, outbox attachments and app locks. Preserve lock protections. List every account and let the user restore any or all of them. Track progress separately and keep skipped accounts isolated.
- **Import conservatively.** Use a new database per account and a resumable, versioned import. Verify the linked identity against each source before restoring drafts. Leave uncertain matches isolated for review. Prefer fresh linking and supported history sync. Explain history gaps before proceeding. Offer recovery of ordinary drafts and user-created unsent items for review. Never auto-send old queues or schedules, import expired or revoked content, or silently erase other accounts and user files. Do not copy raw keys or use destructive Room fallback.
- **Recovery** must survive interruption and low storage. Test synthetic single-account, multi-account, locked, old-schema and corrupt fixtures. Keep an offline recovery path for failed imports. Prepare a forward fix with a higher version code. Reinstalling an older APK is not a rollback strategy.

## How to decide whether the rewrite is better

Record a baseline from the old build and run the same synthetic workload on the same devices with release settings. Use a minimum-supported Android device, a current phone and a wide screen. The following targets are provisional until the first benchmark run.

- Compare cold start to cached inbox, tap to first chat content, frame overruns during a fixed scroll, peak memory, APK size and idle battery use. Benchmark one, two and four connected accounts separately. Use 30 runs for latency percentiles and an eight-hour idle test with equivalent sync settings. Aim for at least 20% lower p95 chat-open latency and no regression in startup, frame overruns or idle drain. Review results before setting final budgets.
- Run 100 scripted disconnect and restart cycles with the fake adapter. Require zero wrong-account sends or notifications, duplicate test sends, lost committed messages, leaked expired content or sessions resumed after unlink. Never load-test WhatsApp.
- Require Kotlin and Rust tests, migration tests, screenshot comparisons against approved references, accessibility checks at large text sizes, and device tests for real lifecycle behavior. The current CI records screenshots. Add comparison to reviewed baselines so visual changes are visible in review.

**First deliverable after steps 1 and 2** — Open a shared group from the Work row in All accounts. Reply offline, switch to Personal, write a different draft in the same group and restart the app. Simulate Work reconnecting. Only the Work reply should send, exactly once in the test. The Personal draft should remain unsent. Both threads should still appear separately in the unified inbox.

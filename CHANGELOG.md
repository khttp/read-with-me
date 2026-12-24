# Changelog

This file tracks completed milestones, recent work, and upcoming tasks for Musamer.

## Unreleased

### Done

#### Shared-room annotations
- Added shared page comments and freehand pen/highlighter strokes for shared-room PDFs through authenticated Worker endpoints.
- Restricted shared annotation reads to room members. Members are view-only; only room owners (the creator, or a member the creator promotes to owner) can add, edit, or delete shared comments and strokes.
- Kept reading progress local; existing device-local pen strokes on shared PDFs remain on that device.
- Added `database/sql/V3__create_shared_comments_and_highlights.sql` for the shared annotation tables.
- Added `database/sql/V4__support_shared_pen_strokes.sql` to support shared pen stroke types.

#### Usernames and room access
- Added case-insensitive unique usernames, username-based room invitations requiring invitee acceptance, and owner-approved room-code join requests.
- Added room member management with creator-only co-owner promotion/removal and owner-only shared comment posting.
- Added `database/sql/V5__usernames_room_invitations_and_roles.sql`.
- Granted the Worker `service_role` profile read/update privileges required for username invitations and profile updates in `database/sql/V6__grant_worker_profile_access.sql`.

#### Room and PDF limits
- Limited each room to three shared PDFs with `database/sql/V7__limit_room_pdf_count.sql`; the reservation function also counts active uploads so concurrent uploads cannot pass the limit.
- Limited each account to nine created shared rooms with `database/sql/V8__limit_rooms_per_account.sql`; rooms joined as a member do not count. The SQL number, `RoomRepository.MAX_ROOMS_PER_ACCOUNT`, and the Worker message constant hold the same value.
- Added `RoomRepository.MAX_ROOMS_PER_ACCOUNT` so the join/create flow shows the limit message before it opens the create dialog.
- Blocked sending a room-code join request for a room the user already belongs to, and blocked inviting a username that is already a room member. The Worker returns the same two errors (`409`), so the app check is a fast path only.

#### Docs
- Recorded the shared-room rule in `requirement.md` (now version 1.2): members are read-only, and the creator can promote a member to owner, who can then write. `README.md`, `docs/STUDY_GUIDE.md`, `CHANGELOG.md`, and `docs/CODING_AGENT_HANDOFF.md` now say the same.

#### PDF reader & performance
- Implemented focal-point pinch zoom (anchors the exact point between two fingers both horizontally and vertically, including single-page centered PDFs) with smooth float scaling during pinches.
- Centered toolbar zoom (`+` / `-`) around the viewport center instead of drifting to the top-left.
- Added `PdfDocumentSession` with a single thread-safe `PdfRenderer` session per open book (guarded by a coroutine `Mutex` on `Dispatchers.IO`).
- Added a byte-sized in-memory bitmap `LruCache` (`1/6` of `ActivityManager.memoryClass`, clamped between 24 MB and 96 MB) with `ComponentCallbacks2` memory-trim handling and synchronous cache reads to eliminate reload flashes on recently viewed pages.
- Added a separate 100-page `LruCache` for extracted text / OCR lines so revisiting evicted pages skips re-running ML Kit OCR (which also now runs outside the renderer mutex).
- Added cancellable `±1` page prefetching after settling on a page.
- Switched PDF page frames from rounded clipping (`12.dp`) to crisp `RectangleShape` so corner content isn't clipped.
- Added a draggable page scrubber and a validated go-to-page dialog in the PDF reader.

#### UI & Material 3 redesign
- Added a full Material 3 surface container tonal hierarchy (`surfaceContainerLowest` → `surfaceContainerHighest`) harmonized to the existing warm-paper / forest-green / terracotta light and dark palette.
- Completed the Material 3 typography scale (`titleSmall`, `bodySmall`, `labelMedium`, `labelSmall`) and shape scale (`extraSmall` → `extraLarge`).
- Split the PDF reader controls into dedicated top and bottom bars with zero horizontal scrolling for both Reading mode (`ReaderTopBar` + floating pill `ReaderBottomBar` with tabular numbers) and Drawing mode (`DrawingTopBar` + floating `DrawingBottomBar` with M3 `SingleChoiceSegmentedButtonRow` and double-ring color swatches).
- Paused the 3-second toolbar auto-hide timer while drawing mode is active, and ensured exiting drawing mode via Back resets `eraserMode`.
- Upgraded the page comments dialog to an M3 `ModalBottomSheet` with tonal comment cards and `imePadding()`, and upgraded `"Comment on selection"` to a pill `FilledTonalButton`.
- Refactored `HomeScreen` and `RoomDetailScreen` with M3 `TopAppBar`s, `ExtendedFloatingActionButton`s (`Create room`, `Add PDF`), tonal cards, monogram room badges, and a compact account/guest banner.
- Wrapped `AuthScreen` in an M3 `Scaffold` + transparent `TopAppBar` with `imePadding()` and scroll, and switched guest mode (`offlineMode`) to `rememberSaveable` so rotation no longer exits guest mode.

#### Rooms, accounts & earlier unreleased work
- Added short, unambiguous shareable room codes (`XXXX-XXXX`, e.g., `K7MP-4W9Q`, excluding `0/O/1/I/L`) stored in a unique `room_code` column while keeping the internal UUID `id` as the primary key. Added Room migration `8 → 9` with deterministic backfill for existing rooms and exported schema `9.json`.
- Displayed and copied the short room code on both room list cards and the room detail **Room code** card.
- Added a persistent light/dark theme toggle on the account and Home screens.
- Synchronized horizontal pan position across PDF pages while zoomed.
- Added an eraser tool that removes complete pen or highlighter strokes when touched.
- Added optional Supabase email sign-up, sign-in, sign-out, and editable display names.
- Added an explicit guest mode that bypasses authentication and keeps reading data local.
- Added an RLS-protected PostgreSQL `profiles` table migration (`database/sql/V1__create_profiles.sql`) and local development config template.

#### Code refactoring
- Split the ~1,580-line `PdfReaderScreen.kt` into focused modules under `ui/reader/`: `PdfReaderScreen.kt` (screen coordinator), `PdfDocumentView.kt` (rendering, zoom, gestures, overlays), `PdfReaderToolbars.kt` (top/bottom bars & swatches), `PageCommentsSheet.kt` (comments sheet & delete dialog), and `PdfDocumentSession.kt` (shared renderer & LRU caches).
- Removed dead `hasConfiguration` branch from `AuthScreen` to eliminate compiler warnings.

### To work on

#### Local reader & architecture polish
- Make the eraser undoable/redoable (soft-delete strokes via `undone_at` or an erase batch instead of hard-deleting rows).
- Migrate `page_comments` to link by `book_id` instead of `document_uri` so the same PDF added to two rooms has separate comments.
- Move direct `ReaderDao` calls out of `PdfReaderScreen.kt` / `PdfDocumentView.kt` into repository interfaces (`CommentRepository`, `ReadingProgressRepository`, `AnnotationRepository`).
- Support tiled or zoom-aware high-resolution PDF rendering so text stays crisp at 200–250% zoom (or evaluate PDFium for cross-version embedded text, RTL/Arabic text, and multi-line highlight rects).
- Add real text-range highlights (multiple page-relative rectangles) in addition to freehand marker strokes.
- Scope comment marker taps to highlight/scroll to the anchored comment, and improve quote matching beyond the first 18 alphanumeric characters.
- Split `HomeScreen.kt` (~830 lines) into `HomeScreen.kt` and `RoomDetailScreen.kt` if it continues to grow.
- Add resend-confirmation-email action and configure custom SMTP in Supabase (default SMTP is restricted to team addresses and rate-limited).
- Support `adb` lookup via `ANDROID_HOME` / `local.properties` inside `scripts/build-and-install-debug.sh`.

#### Collaborative backend & sync (per `requirement.md`)
- Set up Flyway configuration and versioned SQL migrations for `rooms`, `room_members`, `invitations` (hashed codes, expiry, max uses, revoke), `books`, `highlights`, `comments` (`SHARED`/`PRIVATE` visibility), `notes`, and `reading_progress` (`is_shared`).
- Configure PostgreSQL Row Level Security (RLS) policies for room membership, private comments, and progress sharing.
- Implement server-backed room creation, joining by invitation code, roles (`OWNER`/`MEMBER`), and member management.
- Implement Cloudflare Worker + private R2 bucket for authorized PDF upload, download, and deletion (replace placeholder sync button).
- Add local `pending_sync` queue, WorkManager retry worker, soft-delete tombstone sync, and last-write-wins conflict handling (optional Supabase Realtime optimization).

#### Quality & distribution
- Add unit and instrumented tests (Room migrations, zoom math, cache behavior, sync & RLS rules).
- Rebuild `dist/Musamer-v01.apk` from latest changes and add a GitHub Actions release workflow if publishing APKs.

---

## v01 — local prototype

### Android app and learning material

- Set up the Kotlin, Jetpack Compose, Material 3, Gradle, Room, Coroutines, and Flow application structure.
- Added the app launcher artwork and reused it in the Home screen.
- Added a project study guide describing the Android app, local database, backend direction, and how the layers communicate.
- Extracted PDF text recognition and freehand drawing helpers into focused files.
- Fixed Compose/Kotlin integration issues encountered during implementation, including built-in Kotlin/KSP source set configuration and missing Compose API imports.

### Rooms and books

- Added local room creation, listing, renaming, deletion, and per-room PDF libraries.
- Generated a unique local UUID for each room and added copy-ID actions in the room list and room details.
- Added PDF selection through Android's document picker and persisted URI read access.
- Added a room-level last-book resume action and per-book reading progress.
- Added a sync icon beside each PDF as a placeholder for future synchronization.
- Added room counts beside the **Your rooms** heading and moved the reading controls to the bottom of the screen.

### PDF reader

- Added page rendering with Android `PdfRenderer`, page navigation, zoom buttons, pinch-to-zoom, vertical scrolling, and centered single-page layout.
- Added tap-to-show/hide reader controls and Back behavior that exits drawing mode before returning Home.
- Added two-finger vertical scrolling while pen or highlighter mode is active.
- Added selectable text overlays from embedded PDF text on supported Android versions, with on-device ML Kit Latin OCR fallback for older versions and scanned pages.
- Added text selection without changing the rendered appearance of the PDF.

### Comments and annotations

- Added page comments with local persistence, editing, and soft deletion.
- Added comments linked to selected text; the quote is stored for locating the comment marker, while the dialog displays only the user's comment.
- Added comment icons beside matching anchored text that open that page's comments.
- Added freehand pen and translucent highlighter strokes with selectable colors, plus undo and redo.
- Stored annotation points relative to the page so strokes scale with zoom.

### Current boundaries

- All room, book, progress, comment, and annotation data remains on the device.
- There is no authentication, multi-user room membership, invitation system, server authorization, cloud PDF storage, or active synchronization yet.
- Text range highlights, shared/private visibility, notes, and voice notes remain future work.

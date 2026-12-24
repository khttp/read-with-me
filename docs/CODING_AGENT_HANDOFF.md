# Coding Agent Handoff

Updated: 2026-12-19

## Current user goal

Continue developing the Musamer Android app with the user as a learning partner. Recent completed work covered a large Material 3 UI pass, reader performance and refactor work, short room codes, and documentation updates. The immediate state to know about: everything below is built and compiling, but **uncommitted**.

## Repository state

- Project root: `/home/abooh/AndroidStudioProjects/CollaporativeReading`
- Branch `master`, last commit `e856fed some enhancement`. All work described below sits uncommitted in the working tree (modified files plus untracked new files and `docs/CODING_AGENT_HANDOFF.md` itself). Nothing has been pushed or published.
- `.gitignore` excludes `local.properties`, APKs, AABs, `dist/`, and build outputs.
- `local.properties` contains this user's Supabase URL and publishable key. **Do not print, copy, commit, or log those values.** The publishable key is client-safe; a service-role/secret key must never go in the app.
- `database/sql/V1__create_profiles.sql` has already been applied in the user's Supabase project. V7 and V8 are new and may not be applied yet; `cloudflare/worker/README.md` lists the full order (V1–V8).
- This environment runs shell commands through `rtk` (see `/home/abooh/.codex/RTK.md`); prefix shell commands with `rtk`.

## Build status

- `rtk ./gradlew :app:assembleDebug` completed successfully (BUILD SUCCESSFUL, all tasks up to date), so the current working tree compiles, including the refactored reader modules, Room schema version 9, and the Supabase auth imports.
- `scripts/build-debug-apk.sh` refreshed `dist/Musamer-v01.apk` from the current sources. `dist/` is gitignored; the dist copy exists only on this machine until a release is published.

## Implemented since the last commit

### Reader refactor
- The ~1,580-line `PdfReaderScreen.kt` was split into focused internal modules under `app/src/main/java/com/example/musamer/ui/reader/`: `PdfReaderScreen.kt` (screen coordinator, 392 lines), `PdfDocumentView.kt` (rendering, zoom, gestures, overlays), `PdfReaderToolbars.kt` (reading/drawing bars and swatches), `PageCommentsSheet.kt` (comments sheet and delete dialog), and `PdfDocumentSession.kt` (shared renderer session and caches). `PdfDocument` itself now lives in `PdfDocumentView.kt`.
- Direct `ReaderDao` usage still exists inside the reader modules; moving it behind repository interfaces is on the todo list below.

### Reader performance
- Focal-point pinch zoom, viewport-centered toolbar zoom, a bitmap `LruCache` (1/6 memoryClass clamped 24–96 MB) with memory-trim handling, a 100-page extracted-text/OCR cache, and cancellable adjacent-page prefetching.

### Room codes
- Schema version 9 adds a unique `room_code` column to `reading_rooms` with migration `8 → 9` (backfill derived from the UUID) and exported schema `app/schemas/.../9.json`. New rooms get a `XXXX-XXXX` code from an alphabet excluding `0/O/1/I/L`; `LocalRoomRepository` retries on collisions via `ReaderDao.roomCodeExists`. Codes are shown and copyable in the room list and room details. Codes are local conveniences only — joining by code is not implemented.

### Shared-room permissions (user decision)
- Members are view-only. They can read a room's PDFs, comments, and strokes, and they cannot add or change anything.
- Only room owners can add shared PDFs, comments, and strokes. An owner is the room creator, or a member the creator promotes with the `Make owner` action (`PATCH /rooms/:id/members/:memberId` with `role: "owner"`).
- Only the room creator changes roles. A co-owner cannot remove another owner, and the creator cannot be demoted or removed.
- `can_edit` and `can_comment` in Worker responses are `true` only for owners, and the app hides the comment and drawing buttons when they are `false`. Do not loosen `requireBookOwner` without asking the user: this rule is intended.

### Room and PDF limits
- `database/sql/V7__limit_room_pdf_count.sql` replaces `reserve_r2_upload` so a room cannot hold more than three shared PDFs, and active upload reservations count toward the limit.
- `database/sql/V8__limit_rooms_per_account.sql` adds a `BEFORE INSERT` trigger on `reading_rooms` that stops an account from creating more than nine rooms (the number the app constant and the Worker message also use). Rooms joined as a member do not count, and existing rooms above the limit are kept.
- The Worker maps both database errors to `409` messages, and the app checks first: `RoomRepository.MAX_ROOMS_PER_ACCOUNT` in `HomeScreen.kt`, the user's own room list for the join dialog, and the member list for the invite dialog. Change the constant and the SQL number together if the limit changes.
- V7 and V8 were added locally; whether they are applied in the user's Supabase project is not confirmed. The user reported not running V7.

### UI / Material 3
- Surface-container tonal palette, full typography and shape scales, tonal comments bottom sheet, segmented drawing controls, refreshed Home/room detail/auth screens with M3 app bars, persistent theme toggle, and `rememberSaveable` guest mode.

### Earlier unreleased work included in this batch
- Supabase email auth plus RLS-protected profiles, guest mode, eraser (hard-deletes whole strokes; not undoable), light/dark toggle, and synchronized horizontal page pan while zoomed.

## Documentation state

- `README.md`, `CHANGELOG.md` (Unreleased section: Done and To-work-on), and `docs/STUDY_GUIDE.md` were refreshed to match the working tree: room codes instead of copyable UUIDs, the reader module map, focal zoom and cache behavior, and the code column in the local schema tables.
- `requirement.md` remains the target specification for the shared backend and is unchanged.

## To work on (matches `CHANGELOG.md` → Unreleased → To work on)

- Make the eraser undoable (soft-delete strokes instead of hard-deleting rows).
- Link `page_comments` by `book_id` instead of `document_uri` (same PDF in two rooms currently shares comments).
- Move direct `ReaderDao` calls out of reader UI files behind `CommentRepository` / `ReadingProgressRepository` / `AnnotationRepository`.
- Zoom-aware/tiled rendering (or evaluate PDFium for RTL text and multi-line highlight rects); add real text-range highlights.
- Split `HomeScreen.kt` (still ~830 lines) into `HomeScreen.kt` + `RoomDetailScreen.kt` if it keeps growing.
- Supabase resend-confirmation action and custom SMTP; `adb` lookup via `ANDROID_HOME` in `scripts/build-and-install-debug.sh`.
- Backend phases from `requirement.md`: Flyway migrations for rooms/members/invitations/books/highlights/comments/notes/progress, RLS policies, Worker + private R2 bucket replacing the placeholder sync button, and the `pending_sync` offline queue.
- Tests and, if desired, a GitHub Actions release workflow. No release has been published; the GitHub APK link in the README stays dead until a `v01` release with the asset exists.

## Security and distribution notes

- Do not commit or echo the values in `local.properties`.
- Do not push, tag, or publish releases without explicit user authorization.
- The user previously pasted a Mux token secret and a Vercel OIDC token into chat. Neither belongs in project files; do not reuse them, and the Mux secret should be rotated if real.
- If asked to automate GitHub APK builds, pass the Supabase URL and publishable key as repository Actions variables written to runner-local `local.properties`, and keep releases drafted until the user reviews them.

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
- Room settings belong to the room creator (`reading_rooms.created_by`) only. The creator renames and deletes the room, invites by username, approves or declines join requests, removes members, and changes member permissions. The `owner` value in `room_members.role` is a label; it grants nothing. The `Make owner` action and the `PATCH .../role` route are removed.
- Every other member gets three permissions, stored on `room_members`: `can_add_books`, `can_remove_books`, and `can_annotate` (shared comments, highlights, and pen strokes). The creator always has all three, whatever the row says.
- The creator picks the permissions in the invite dialog and changes them later with the `Permissions` button on the member row (`PATCH /v1/rooms/:roomId/members/:memberId/permissions`).
- Worker checks use `requireRoomPermission` (add PDFs) and `requireBookPermission` (delete PDFs, annotate). Both read the member row, so a permission change applies on the next request. Do not put the creator-only rule back on roles without asking the user.
- `can_remove`, `can_comment`, and `can_edit` in Worker responses come from these permissions, and the app hides the matching buttons when they are `false`. `can_add_books` in the room listing drives the `Add PDF` button.
- `database/sql/V9__room_member_permissions.sql` adds the columns, grants `can_annotate` to members who were owners, and replaces `respond_room_invitation` so it copies the invitation permissions to the new member and lets only the creator approve join requests. Apply V9 in the Supabase SQL editor before you deploy the Worker.

### Room and PDF limits
- `database/sql/V7__limit_room_pdf_count.sql` replaces `reserve_r2_upload` so a room cannot hold more than three shared PDFs, and active upload reservations count toward the limit.
- `database/sql/V8__limit_rooms_per_account.sql` adds a `BEFORE INSERT` trigger on `reading_rooms` that stops an account from creating more than nine rooms (the number the app constant and the Worker message also use). Rooms joined as a member do not count, and existing rooms above the limit are kept.
- The Worker maps both database errors to `409` messages, and the app checks first: `RoomRepository.MAX_ROOMS_PER_ACCOUNT` in `HomeScreen.kt`, the user's own room list for the join dialog, and the member list for the invite dialog. Change the constant and the SQL number together if the limit changes.
- V7 and V8 were added locally; whether they are applied in the user's Supabase project is not confirmed. The user reported not running V7.

### Account deletion
- Profile tab → "Delete account" (`ProfileTabContent.onDeleteAccount`) opens a confirm dialog in `HomeScreen.kt`. The chain is `PdfReaderScreen` → `HomeScreen` → `ProfileTab`. `PdfReaderScreen` builds the action: `roomRepository.deleteAccount()` then `onSignOut()`.
- `RoomRepository.deleteAccount()` is cloud-only; `CloudflareWorkerLibraryProvider` calls `DELETE /v1/account` and then clears its cached rooms, books, comments, and cached PDF files. `CombinedRoomRepository` forwards the call and fails in guest mode.
- Worker `deleteAccount` (`cloudflare/worker/src/index.ts`) removes the PDFs and rooms the account owns, hands PDFs the user uploaded to other rooms to those room creators (`room_books.uploaded_by` has no cascade), then deletes the Supabase Auth user through `cloudflare/worker/src/account.ts` with `SUPABASE_SECRET_KEY`. All other rows cascade from `auth.users`.
- Device-local guest data (Room database, local rooms) is not deleted. Say this if the user expects a full wipe.

### Password reset
- `AuthRepository` holds `requestPasswordReset`, `updatePassword`, and `acceptAuthLink`; only `SupabaseAuthRepository` talks to Supabase. `acceptAuthLink` is the one entry point for every email link and returns `AuthLinkResult`.
- `PasswordField` (`ui/components/PasswordField.kt`) is the one password field: hidden text, show/hide button, `ContentType.Password` so the keyboard does not suggest it as normal text.
- Every email link opens `musamer://auth` (`SupabaseAuthRepository.AUTH_LINK_URL`). `MainActivity` passes the URL to `AuthGate`, which calls `acceptAuthLink`. A recovery link sets a session and shows `ResetPasswordScreen`; a sign-up link sets a session and the app shows the reader. Links that were used, that are too old, or that carry an error stop at `AuthLinkResult.IGNORED` and write the reason under the `MusamerAuth` log tag.
- `musamer://reset-password` also stays in the manifest, so links that were already sent still open.
- **Supabase setting:** add `musamer://auth` and `musamer://**` to Authentication → URL Configuration → Redirect URLs. Without them, Supabase sends the link to the Site URL (`localhost:3000`) instead of the app.
- If the confirmation mail should open the app, keep `{{ .ConfirmationURL }}` in each template. A mail link works one time only.
- A signed-in user changes the password without email: Profile tab → "Change password" → `ResetPasswordScreen` with the title "Change your password". The chain is `AuthGate` → `PdfReaderScreen` → `HomeScreen` → `ProfileTabContent` through `onChangePassword`, and it calls `AuthRepository.updatePassword`.
- This project has `mailer_autoconfirm = false` (Confirm email is ON), so a new account must open the confirmation link before the first sign-in. The built-in mail sender only sends to the Supabase organization's team addresses, and 2 emails per hour.
- The app saves the last email in `app_preferences` under `last_email`.

### UI structure (follow this pattern)
- Three regions per screen, as Material 3 describes: app bar, navigation, body. `HomeScreen` owns the top bar, the bottom navigation bar, and the floating action button; the tabs render body content only.
- `AppTopBar` is the only top app bar. It shows the page title and the page actions. Theme settings are in the Profile tab: System, Light or Dark, plus optional wallpaper colors on Android 12 and newer. `AppearanceState` stores them.
- `AppCard` is the default card (`shapes.large`, `surfaceContainer`). Only the highlighted cards, such as "Continue reading", use `primaryContainer`.
- `GroupedRow` is the list row for rooms, books, members and settings. Leave `GroupedRowGap` between rows.
- `SectionHeader` starts each group inside a list. Put any count in its title.
- Colors come from the generated Evergreen schemes in `ui/theme/Color.kt`. Use color roles, not fixed colors.
- `EmptyStateCard` replaces a list when the list is empty, and it holds the action that fills the list.
- The brand mark is `res/drawable/ic_brand_mark.xml` (one color, tinted with `onPrimaryContainer`). The launcher icon is `ic_launcher_foreground.xml` on `ic_launcher_background.xml` (forest green, art scaled to the safe circle).

### UI / Material 3
- Surface-container tonal palette, full typography and shape scales, tonal comments bottom sheet, segmented drawing controls, refreshed Home/room detail/auth screens with M3 app bars, persistent theme settings, and `rememberSaveable` guest mode.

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

# Changelog

## Unreleased

- Added a persistent light/dark theme toggle on the account and Home screens.
- Synchronized horizontal pan position across PDF pages while zoomed.
- Added an eraser tool that removes complete pen or highlighter strokes when touched.
- Added optional Supabase email sign-up, sign-in, sign-out, and editable display names.
- Added an explicit guest mode that bypasses authentication and keeps reading data local.
- Added an RLS-protected PostgreSQL `profiles` table migration and local development config template.
- Clarified that authentication does not synchronize existing local rooms, books, or reading data.

This file summarizes the work completed in the local Android prototype. Dates are grouped by current project milestone rather than by individual chat turn.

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

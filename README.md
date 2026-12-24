# Musamer

A local-first Android app for reading PDFs in room-based libraries, built with Kotlin, Jetpack Compose, Android storage, Room/SQLite, PDF rendering, and an optional shared-room backend.

> **Current status:** guest rooms, reading progress, comments, and pen marks are stored on the device. In shared rooms, owners can add cloud PDFs, page comments, and new pen/highlighter strokes. Members are view-only until the room creator makes them an owner. Reading progress remains device-local.

## What works today

- Create, rename, delete, and browse local reading rooms. Each room also gets a short shareable code (`XXXX-XXXX`, e.g. `K7MP-4W9Q`) that can be copied from the room list or the room details screen.
- Add PDFs to a room using Android's document picker, then open them in the in-app reader.
- Scroll through pages, navigate by page number, hide/show the bottom toolbar, and zoom with the controls or a focal-point two-finger pinch; recently viewed pages reload instantly from an in-memory cache.
- Save reading position and zoom for each book. Return to Home and resume the last book from its room.
- Select PDF text. The reader uses embedded PDF text where supported and on-device Latin text recognition as a fallback.
- Add page comments or comments anchored to selected text. Comments sync for shared-room books; anchored comments show a comment icon beside matching text.
- Set a unique username, invite users into shared rooms by username, and approve join requests from room codes before access is granted.
- Draw with a color-selectable pen or translucent highlighter, erase whole strokes by dragging across them, and undo or redo remaining strokes.
- Install the debug APK on a connected phone or transfer it to another Android device.
- Continue as a guest without an account; guest rooms, comments, annotations, and progress stay on that phone.
- Switch between light and dark appearance; the preference is remembered across launches.
- Zoom the PDF and pan horizontally with page positions synchronized across the whole document.

Local PDFs are opened from a persisted Android document URI and are not uploaded. Shared-room PDFs, comments, and new pen/highlighter strokes are stored in cloud services; guest/local room data and reading progress stay on this installation. Existing pen strokes on shared PDFs remain local.

## Project stack

- Kotlin and Jetpack Compose with Material 3
- Android `PdfRenderer`
- ML Kit Text Recognition for selectable text fallback
- Room/SQLite with explicit schema migrations
- Kotlin Coroutines and `Flow`
- Supabase Auth and PostgreSQL profiles with row-level security
- Gradle version catalog (`gradle/libs.versions.toml`)

## Configure Supabase accounts

The app can run fully offline. To enable account creation and sign-in:

1. Create a Supabase project and copy its project URL and **publishable** key from the project API settings.
2. Copy `local.properties.example` to `local.properties` (keep the existing `sdk.dir` line if present), then set `supabase.url` and `supabase.publishableKey`. This file is ignored by Git.
3. In the Supabase SQL editor, run [`database/sql/V1__create_profiles.sql`](database/sql/V1__create_profiles.sql).
4. Sync Gradle and rebuild the app. New accounts may need to confirm their email before signing in, depending on the project's Auth settings.

Never put a Supabase service-role or secret key in the Android app. Row-level security restricts each authenticated user to their own profile. Signing in does not make existing local rooms shared; create or join a shared room to collaborate.

For shared rooms, usernames, and invitations, follow the ordered database and Worker setup in [`cloudflare/worker/README.md`](cloudflare/worker/README.md), including migrations V1–V8.

Shared-room backend setup is documented in [`cloudflare/worker/README.md`](cloudflare/worker/README.md), and the detailed learning guide is [`docs/STUDY_GUIDE.md`](docs/STUDY_GUIDE.md).

## Build the installable APK

Open the project in Android Studio and allow Gradle to sync. Install Android SDK Platform 37 in SDK Manager if it is missing. Android Studio's bundled JDK is the easiest choice for this Gradle setup.

From the project root:

```bash
./scripts/build-debug-apk.sh
```

The generated APK is:

```text
dist/Musamer-v01.apk
```

[Open the local v01 APK](dist/Musamer-v01.apk).

[Download Musamer v01 from GitHub](https://github.com/khttp/read-with-me/releases/download/v01/Musamer-v01.apk).

This is a debug-signed APK for development and sideloading. It is not a Play Store release package. Its current size is around 59 MB because the app bundles text recognition support.

The GitHub download link will work after the `v01` release and its APK asset are published. Until then, the local file to transfer directly to a phone is `dist/Musamer-v01.apk`.

### Install over USB with ADB

Enable Developer options and USB debugging on the phone, connect it, and authorize this computer on the phone. Then run:

```bash
adb devices
./scripts/build-and-install-debug.sh
```

If more than one device is connected, pass the target serial shown by `adb devices`:

```bash
./scripts/build-and-install-debug.sh DEVICE_SERIAL
```

The script builds the debug APK and installs it with `adb install -r`.

### Install on another phone without ADB

Copy `dist/Musamer-v01.apk` to the phone using USB file transfer, Nearby Share, cloud storage, or another file-sharing method. Open the APK on the phone and allow that file manager or browser to install unknown apps when Android prompts. Then install **Musamer**.

The APK supports Android 7.0 (API 24) and newer. Android's package installer may reject an update if the existing app was signed with a different key. In that case, uninstall the old copy first; uninstalling removes that installation's local app data.

## Install script

[`scripts/build-debug-apk.sh`](scripts/build-debug-apk.sh) is an executable helper that builds and copies the APK into `dist/`. [`scripts/build-and-install-debug.sh`](scripts/build-and-install-debug.sh) builds the same APK and installs it to a USB-connected device. The APK itself is the file to transfer for standalone installation.

## Learn the app's architecture

```mermaid
flowchart LR
    AuthUI[Account screen] --> Auth[AuthRepository]
    Auth --> Supabase[Supabase Auth and profiles]
    UI[Compose screens] --> Repo[RoomRepository]
    Repo --> Local[LocalRoomRepository]
    Local --> DAO[Room DAO]
    DAO --> DB[Room / SQLite]
    Reader[PDF reader] --> Renderer[Android PdfRenderer]
    Reader --> OCR[On-device ML Kit]
    Reader --> DB
```

Start with [`MainActivity.kt`](app/src/main/java/com/example/musamer/MainActivity.kt), then trace [`HomeScreen.kt`](app/src/main/java/com/example/musamer/ui/rooms/HomeScreen.kt), [`RoomRepository.kt`](app/src/main/java/com/example/musamer/domain/repository/RoomRepository.kt), [`LocalRoomRepository.kt`](app/src/main/java/com/example/musamer/data/local/LocalRoomRepository.kt), and [`ReaderDao.kt`](app/src/main/java/com/example/musamer/data/local/ReaderDao.kt). The reader and its rendering helpers live under `ui/reader/`.

Supabase currently stores accounts and profiles only. Room remains the source of truth for this installation's books, rooms, comments, annotations, and progress. Shared rooms still need room membership and invitations, secure backend authorization, PDF object storage, and offline synchronization. See [`requirement.md`](requirement.md) for the target behavior and [`CHANGELOG.md`](CHANGELOG.md) for the implementation history so far.

## Requirements and limitations

- Android phone running API 24 or newer; `minSdk` is 24.
- A PDF provider that keeps the selected document available. Removing the original file or revoking access can make a book unavailable.
- Text recognition fallback currently uses the Latin ML Kit model; scanned Arabic text is not recognized by it.
- Text comment markers are positioned by matching extracted text, so a marker may be missing when extraction does not match the saved quote.
- Room codes (`XXXX-XXXX`) are local identifiers for convenient sharing; they are not invitations, and joining a room by code is not implemented yet.
- Shared comments and all new freehand strokes sync for shared-room PDFs; reading progress remains local.

## License

No project license has been added yet. Treat this repository as a private learning project unless its owner adds a license.

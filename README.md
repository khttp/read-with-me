# Collaborative Reading

A local-first Android prototype for reading PDFs in room-based libraries. The project is being built as a learning path through Kotlin, Jetpack Compose, Android storage, Room/SQLite, PDF rendering, and—later—backend synchronization.

> **Current status:** rooms, books, reading progress, comments, and annotations are stored on the device. Authentication, multi-user rooms, cloud PDF storage, and synchronization are planned, not implemented. The room sync button is currently a visual placeholder.

## What works today

- Create, rename, delete, and browse local reading rooms. Each room has a UUID that can be copied.
- Add PDFs to a room using Android's document picker, then open them in the in-app reader.
- Scroll through pages, navigate by page number, hide/show the bottom toolbar, and zoom with the controls or a two-finger pinch.
- Save reading position and zoom for each book. Return to Home and resume the last book from its room.
- Select PDF text. The reader uses embedded PDF text where supported and on-device Latin text recognition as a fallback.
- Add page comments or comments anchored to selected text. Anchored comments show a comment icon beside matching text.
- Draw with a color-selectable pen or translucent highlighter. Undo and redo strokes.
- Install the debug APK on a connected phone or transfer it to another Android device.

PDFs are opened from a persisted Android document URI; the app does not upload or copy them to a server. Room data, comments, progress, and strokes are local to this installation.

## Project stack

- Kotlin and Jetpack Compose with Material 3
- Android `PdfRenderer`
- ML Kit Text Recognition for selectable text fallback
- Room/SQLite with explicit schema migrations
- Kotlin Coroutines and `Flow`
- Gradle version catalog (`gradle/libs.versions.toml`)

The planned shared backend is described in [`requirement.md`](requirement.md). The detailed learning guide is [`docs/STUDY_GUIDE.md`](docs/STUDY_GUIDE.md).

## Build the installable APK

Open the project in Android Studio and allow Gradle to sync. Install Android SDK Platform 37 in SDK Manager if it is missing. Android Studio's bundled JDK is the easiest choice for this Gradle setup.

From the project root:

```bash
./scripts/build-debug-apk.sh
```

The generated APK is:

```text
dist/CollaborativeReading-v01.apk
```

[Open the local v01 APK](dist/CollaborativeReading-v01.apk).

[Download Collaborative Reading v01 from GitHub](https://github.com/khttp/read-with-me/releases/download/v01/CollaborativeReading-v01.apk).

This is a debug-signed APK for development and sideloading. It is not a Play Store release package. Its current size is around 59 MB because the app bundles text recognition support.

The GitHub download link will work after the `v01` release and its APK asset are published. Until then, the local file to transfer directly to a phone is `dist/CollaborativeReading-v01.apk`.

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

Copy `dist/CollaborativeReading-v01.apk` to the phone using USB file transfer, Nearby Share, cloud storage, or another file-sharing method. Open the APK on the phone and allow that file manager or browser to install unknown apps when Android prompts. Then install **Collaborative Reading**.

The APK supports Android 7.0 (API 24) and newer. Android's package installer may reject an update if the existing app was signed with a different key. In that case, uninstall the old copy first; uninstalling removes that installation's local app data.

## Install script

[`scripts/build-debug-apk.sh`](scripts/build-debug-apk.sh) is an executable helper that builds and copies the APK into `dist/`. [`scripts/build-and-install-debug.sh`](scripts/build-and-install-debug.sh) builds the same APK and installs it to a USB-connected device. The APK itself is the file to transfer for standalone installation.

## Learn the app's architecture

```mermaid
flowchart LR
    UI[Compose screens] --> Repo[RoomRepository]
    Repo --> Local[LocalRoomRepository]
    Local --> DAO[Room DAO]
    DAO --> DB[Room / SQLite]
    Reader[PDF reader] --> Renderer[Android PdfRenderer]
    Reader --> OCR[On-device ML Kit]
    Reader --> DB
```

Start with [`MainActivity.kt`](app/src/main/java/com/example/CollaporativeReading/MainActivity.kt), then trace [`HomeScreen.kt`](app/src/main/java/com/example/CollaporativeReading/ui/rooms/HomeScreen.kt), [`RoomRepository.kt`](app/src/main/java/com/example/CollaporativeReading/domain/repository/RoomRepository.kt), [`LocalRoomRepository.kt`](app/src/main/java/com/example/CollaporativeReading/data/local/LocalRoomRepository.kt), and [`ReaderDao.kt`](app/src/main/java/com/example/CollaporativeReading/data/local/ReaderDao.kt). The reader and its rendering helpers live under `ui/reader/`.

The app currently uses Room as its only data store. A real shared version still needs authentication, room membership and invitations, secure backend authorization, PDF object storage, and offline synchronization. See [`requirement.md`](requirement.md) for the target behavior and [`CHANGELOG.md`](CHANGELOG.md) for the implementation history so far.

## Requirements and limitations

- Android phone running API 24 or newer; `minSdk` is 24.
- A PDF provider that keeps the selected document available. Removing the original file or revoking access can make a book unavailable.
- Text recognition fallback currently uses the Latin ML Kit model; scanned Arabic text is not recognized by it.
- Text comment markers are positioned by matching extracted text, so a marker may be missing when extraction does not match the saved quote.
- Room IDs are local identifiers, not invitations or server-backed room codes.
- Sync, authentication, shared notes, and cloud uploads are not implemented yet.

## License

No project license has been added yet. Treat this repository as a private learning project unless its owner adds a license.

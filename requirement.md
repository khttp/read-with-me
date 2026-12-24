# Collaborative PDF Reading App — Software Requirements Specification

**Version:** 1.2  
**Status:** MVP Specification  
**Platform:** Android  
**Primary Language:** Kotlin

---

## 1. Project Overview

A native Android application that allows users to create private reading rooms, invite other people, upload PDF books, and read together.

Room members can:
- Read the same PDF books.
- Read the shared highlights and comments.
- Keep their own reading progress.
- Download books and continue reading offline.

Room owners (the creator, or a member the creator promotes to owner) can:
- Upload and remove PDF books.
- Create shared highlights.
- Add comments to highlighted text or entire pages.
- Create shared book-level and page-level notes.

Members are read-only until the creator makes them an owner.

The application focuses on collaborative reading, not messaging or social networking.

## 2. Goals

- Build a functional Android MVP.
- Support multiple rooms per user.
- Support multiple PDF books per room.
- Keep shared annotations synchronized between room members.
- Support offline reading and offline annotation creation.
- Keep infrastructure costs as low as reasonably possible.
- Keep storage and backend providers replaceable through abstractions.

## 3. Scope

### 3.1 Included in MVP

- User registration and login.
- User profile.
- Create and manage multiple rooms.
- Invite users using invitation codes.
- Room membership and roles.
- Upload and manage multiple PDF books per room.
- In-app PDF reader.
- PDF page navigation and zoom.
- Text selection and shared highlights.
- Comments attached to highlights.
- Page-level comments without text selection.
- Shared book-level and page-level notes.
- Shared/private comment visibility in the data model.
- Per-user reading progress.
- Optional reading-progress sharing.
- Download books for offline reading.
- Local data persistence.
- Offline changes and synchronization.
- Database migrations managed by Flyway.

### 3.2 Excluded from MVP

- Audio notes and recordings.
- Chat or direct messaging.
- P2P or WebRTC file sharing.
- EPUB or DOCX support.
- OCR.
- Editing the original PDF.
- Web frontend.
- iOS application.
- Push notifications.
- Social feed or recommendations.
- Payments.
- Private notes.
- Advanced live collaboration or presence.

## 4. Technology Stack

### Android Application

- Kotlin
- Jetpack Compose
- Material 3
- Gradle
- Navigation Compose
- Kotlin Coroutines and Flow
- Room / SQLite
- Android app-managed file storage
- PDF rendering library to be selected after a proof of concept
- Ktor Client or Retrofit for networking

### Backend and Cloud

- Supabase Auth — authentication.
- Supabase PostgreSQL — application database.
- Supabase Row Level Security (RLS) — authorization.
- Cloudflare R2 — private PDF object storage.
- Cloudflare Workers — secure file upload, download, and deletion operations.
- Flyway — PostgreSQL schema and database policy migrations.

No Spring Boot backend is required for the MVP.

No Vercel or Cloudflare D1 is required.

## 5. High-Level Architecture

The Android APK contains:
- UI and navigation.
- Application and domain logic.
- Repository interfaces and implementations.
- Local Room database.
- Local PDF file management.
- PDF reader.
- Synchronization logic.
- API clients.

Cloud services run independently of the APK:

**Supabase**
- Authentication.
- PostgreSQL database.
- RLS authorization.
- Optional Realtime updates.

**Cloudflare**
- R2 private bucket containing original PDF files.
- Worker API responsible for secure file operations.

**Flyway**
- Runs from the development environment or CI/CD pipeline.
- Connects to Supabase PostgreSQL.
- Applies versioned SQL migrations.
- Is not included in the APK and does not run on users' phones.

### 5.1 Provider Independence

The domain layer must not depend directly on Supabase or Cloudflare SDK-specific models.

Define interfaces such as:

- AuthRepository
- RoomRepository
- BookRepository
- AnnotationRepository
- CommentRepository
- NoteRepository
- ReadingProgressRepository
- FileStorage
- RealtimeSync

Implementations can use Supabase and Cloudflare initially.

Store logical storage keys rather than permanent public URLs.

Example:

`rooms/{roomId}/books/{bookId}/original.pdf`

Replacing a provider may still require data migration and implementation changes; abstractions do not make provider replacement automatic.

## 6. User Roles and Permissions

Each room has:
- OWNER
- MEMBER

The room owner creates the room and manages invitations and room membership.

Members can read the room's books and shared content. They cannot change shared content.

An owner is the room creator, or a member the creator promotes. Only the creator changes roles. The creator always stays an owner.

Users must be authenticated and must be members of the relevant room to access its shared content.

The backend database and Worker must enforce authorization. Hiding UI elements is not a security mechanism.

## 7. Functional Requirements

### FR-01: Authentication

- Users can register and log in.
- Users can log out.
- Each authenticated user has a profile.
- The profile contains a display name and optional avatar path.

Authentication is provided by Supabase Auth.

### FR-02: Rooms

- A user can create multiple rooms.
- A room has at least one owner: the creator. Promoted members also have the owner role.
- A room can have multiple members.
- A user can belong to multiple rooms.
- Room owners can manage invitations.
- Room membership is required to access room content.

### FR-03: Invitations

- Owners can generate invitation codes.
- Users can join a room using a valid code.
- Codes can expire.
- Codes can have a maximum number of uses.
- Codes can be revoked.
- A user cannot become a duplicate member of the same room.

Store a hash of the invitation code, not the raw code.

### FR-04: Books

- A room can contain multiple PDF books.
- A room owner can upload a PDF to a room.
- The book metadata is stored in PostgreSQL.
- The original PDF is stored in a private R2 bucket.
- The original PDF must not be modified by annotations.
- Users can view the room's book library.
- Users can download a book for offline reading.

For the MVP, each book record belongs to exactly one room. Uploading the same PDF to another room creates another book record and storage object.

### FR-05: PDF Reader

- Open PDFs inside the application.
- Render pages.
- Navigate between pages.
- Zoom in and out.
- Track the current page.
- Restore the user's last reading position.
- Support text selection where the PDF library allows it.
- Support annotation overlays without modifying the original PDF.

The PDF library must be evaluated before the main implementation begins.

Evaluation criteria:
- Android compatibility.
- License and commercial-use restrictions.
- Maintenance and stability.
- Rendering performance.
- Text extraction and selection.
- Multi-line selection.
- Page-coordinate mapping.
- Large-file memory usage.
- Scanned PDF behavior.

Android PdfRenderer may be considered for rendering, but it may not provide all the selection and annotation capabilities required by this application.

### FR-06: Highlights

- A room owner can select text and create a highlight.
- Highlights are shared with all room members.
- Highlights are associated with a book and page.
- Highlights are displayed as overlays.
- Highlights must remain aligned when zooming, rotating, or changing device size.
- The original PDF remains unchanged.

Store position data relative to the original PDF page dimensions, not screen pixels.

A selection may contain multiple rectangles, for example when selected text spans multiple lines.

### FR-07: Comments

Comments can be associated with either:
- A highlight.
- An entire page.

A page-level comment does not require text selection, allowing comments on scanned PDFs.

Each comment has a visibility setting:

- `SHARED`
- `PRIVATE`

The default visibility is `SHARED`.

#### Shared comment behavior

- All room members can read shared comments.
- A room owner can edit any shared comment.
- An edit is synchronized and becomes visible to all room members.
- A room owner can delete any shared comment.
- A deletion is synchronized and the comment disappears for all room members.
- Offline members receive the updated or deleted state when they synchronize.

#### Private comment behavior

- Only the creator can read a private comment.
- Only the creator can edit or delete it.
- Other room members must not receive its content through database queries or synchronization.
- Private visibility must be enforced by RLS, not only by the UI.

The database must support both visibility values from the beginning, even if the first MVP UI only creates shared comments.

Changing a comment from shared to private or private to shared, if exposed in a later version, must also be enforced through authorization rules and synchronized correctly.

#### Comment ownership

Members cannot create comments in this version, so room owners write and manage all shared comments. If members get permission to write later, only the author should edit or delete their own comment.

A comment is not physically deleted immediately. Use a soft-delete timestamp so offline devices can receive the deletion.

### FR-08: Notes

Room owners can create shared notes at two levels:

- Book-level note: `page_number` is null.
- Page-level note: `page_number` contains the target page.

Notes are visible to room members.

Only room owners can edit or delete shared notes.

Edits and deletions must synchronize with other room members.

Private notes are excluded from the MVP.

### FR-09: Reading Progress

- Each user has independent progress for each book.
- Progress includes the current page and percentage.
- Reading progress is private by default.
- A user may opt in to share their progress.
- Other users can only read progress that the owner has chosen to share.
- Users can only modify their own progress.

### FR-10: Offline Reading

- Downloaded PDFs can be opened without an internet connection.
- Cached books and annotations remain accessible offline.
- Users can create highlights, comments, and notes while offline.
- Reading progress can be updated offline.
- Offline changes are saved locally immediately.
- Pending changes are synchronized when connectivity returns.

For the MVP, download the entire PDF before opening it. Progressive or page-by-page downloading can be considered later.

## 8. Logical Database Schema

All shared application data is stored in Supabase PostgreSQL.

UUIDs should be used for entity identifiers.

### 8.1 profiles

| Column | Type | Description |
|---|---|---|
| id | UUID | PK, references auth.users |
| display_name | TEXT | User display name |
| avatar_path | TEXT | Nullable avatar path |
| created_at | TIMESTAMPTZ | Creation time |
| updated_at | TIMESTAMPTZ | Last update |

### 8.2 rooms

| Column | Type | Description |
|---|---|---|
| id | UUID | PK |
| name | TEXT | Room name |
| owner_id | UUID | FK to profiles |
| created_at | TIMESTAMPTZ | Creation time |
| updated_at | TIMESTAMPTZ | Last update |
| deleted_at | TIMESTAMPTZ | Nullable soft delete |

### 8.3 room_members

| Column | Type | Description |
|---|---|---|
| room_id | UUID | FK to rooms |
| user_id | UUID | FK to profiles |
| role | TEXT | OWNER or MEMBER |
| joined_at | TIMESTAMPTZ | Join time |

Primary key: `(room_id, user_id)`.

### 8.4 invitations

| Column | Type | Description |
|---|---|---|
| id | UUID | PK |
| room_id | UUID | FK to rooms |
| code_hash | TEXT | Hashed invitation code |
| created_by | UUID | FK to profiles |
| expires_at | TIMESTAMPTZ | Expiration time |
| max_uses | INTEGER | Maximum uses |
| usage_count | INTEGER | Current uses |
| revoked_at | TIMESTAMPTZ | Nullable revocation time |
| created_at | TIMESTAMPTZ | Creation time |

### 8.5 books

| Column | Type | Description |
|---|---|---|
| id | UUID | PK |
| room_id | UUID | FK to rooms |
| title | TEXT | Display title |
| original_filename | TEXT | Uploaded filename |
| storage_provider | TEXT | Initial value: cloudflare_r2 |
| storage_path | TEXT | Logical object key |
| file_size | BIGINT | File size |
| mime_type | TEXT | Expected application/pdf |
| page_count | INTEGER | Number of pages |
| uploaded_by | UUID | FK to profiles |
| created_at | TIMESTAMPTZ | Creation time |
| updated_at | TIMESTAMPTZ | Last update |
| deleted_at | TIMESTAMPTZ | Nullable soft delete |

### 8.6 highlights

| Column | Type | Description |
|---|---|---|
| id | UUID | PK |
| book_id | UUID | FK to books |
| user_id | UUID | FK to profiles |
| page_number | INTEGER | PDF page |
| selected_text | TEXT | Selected text |
| position_data | JSONB | Page-relative rectangles |
| created_at | TIMESTAMPTZ | Creation time |
| updated_at | TIMESTAMPTZ | Last update |
| deleted_at | TIMESTAMPTZ | Nullable soft delete |

Highlights are shared with room members.

### 8.7 comments

| Column | Type | Description |
|---|---|---|
| id | UUID | PK |
| book_id | UUID | FK to books |
| user_id | UUID | FK to profiles |
| page_number | INTEGER | PDF page |
| highlight_id | UUID | Nullable FK to highlights |
| content | TEXT | Comment content |
| visibility | TEXT | SHARED or PRIVATE |
| created_at | TIMESTAMPTZ | Creation time |
| updated_at | TIMESTAMPTZ | Last update |
| deleted_at | TIMESTAMPTZ | Nullable soft delete |

Constraints:
- `visibility` defaults to `SHARED`.
- `visibility` must be either `SHARED` or `PRIVATE`.
- `page_number` must be positive.
- `highlight_id` null means page-level comment.
- `highlight_id` non-null means passage comment.
- A referenced highlight must belong to the same book as the comment. Enforce this using a composite foreign key or equivalent database constraint.

### 8.8 notes

| Column | Type | Description |
|---|---|---|
| id | UUID | PK |
| book_id | UUID | FK to books |
| user_id | UUID | FK to profiles |
| page_number | INTEGER | Nullable page number |
| content | TEXT | Note content |
| created_at | TIMESTAMPTZ | Creation time |
| updated_at | TIMESTAMPTZ | Last update |
| deleted_at | TIMESTAMPTZ | Nullable soft delete |

`page_number = NULL` means book-level note.

Notes are shared with room members in the MVP.

### 8.9 reading_progress

| Column | Type | Description |
|---|---|---|
| id | UUID | PK |
| user_id | UUID | FK to profiles |
| book_id | UUID | FK to books |
| current_page | INTEGER | Last page |
| progress_percentage | NUMERIC | Progress percentage |
| is_shared | BOOLEAN | Defaults to false |
| updated_at | TIMESTAMPTZ | Last update |

Unique constraint: `(user_id, book_id)`.

### 8.10 Local-only tables

These tables exist in the local Room database and are not part of the Supabase schema.

`pending_sync`:

- id
- entity_type
- entity_id
- operation
- payload
- created_at
- retry_count
- last_error

Additional local tables can track downloaded files, cached metadata, and synchronization state.

## 9. Database Migrations — Flyway

Flyway is the official database migration mechanism for this project.

### 9.1 Responsibilities

Flyway manages:
- PostgreSQL table creation and modification.
- Foreign keys and constraints.
- Indexes.
- Database functions and triggers, when needed.
- RLS enablement and policies.
- Database-level changes required by new application versions.

Flyway does not manage Android Room schema migrations. Room migrations remain part of the Android application.

### 9.2 Migration location

Keep database migrations in a dedicated project directory:

`database/`
- `flyway.conf`
- `sql/`
  - `V1__create_profiles_and_rooms.sql`
  - `V2__create_memberships_and_invitations.sql`
  - `V3__create_books.sql`
  - `V4__create_highlights_comments_and_notes.sql`
  - `V5__create_reading_progress.sql`
  - `V6__add_comment_visibility.sql`
  - `V7__configure_rls_policies.sql`

The exact migration sequence may be consolidated or adjusted before the first database deployment. Once a migration has been applied to a shared environment, it must not be edited or renamed. Create a new migration for subsequent changes.

### 9.3 Migration execution

- Developers run Flyway from their development environment.
- CI/CD can validate and apply migrations to the target database.
- Flyway connects to Supabase PostgreSQL using JDBC.
- Use a direct database connection or a compatible session-based connection for migration execution.
- Keep credentials in environment variables or a secure secrets manager.
- Never commit database passwords or privileged credentials.
- Never include database migration credentials in the Android APK.

Example commands:

`flyway -configFiles=database/flyway.conf -locations=filesystem:database/sql info`

`flyway -configFiles=database/flyway.conf -locations=filesystem:database/sql migrate`

### 9.4 Migration rules

1. Every database schema change must have a migration.
2. Do not make manual production schema changes outside the migration process.
3. Never edit an already-applied migration.
4. Use descriptive versioned migration names.
5. Review SQL before applying it to production.
6. Test migrations against a development database first.
7. Keep RLS policies and database authorization changes version-controlled.
8. Do not modify Supabase-managed internal schemas such as `auth` unless a documented platform-supported requirement explicitly calls for it.
9. Keep Flyway's schema history table in the application database schema.
10. Database migrations must be backward-compatible with the currently deployed app where practical.

## 10. Security and Authorization

### Authentication

Use Supabase Auth.

### PostgreSQL RLS

Enable RLS on all application tables containing user or room data.

Policies must enforce:

- Users can only access rooms they belong to.
- Room members can read shared room content.
- Users can create content only as themselves.
- Room owners can create, modify, or delete shared highlights, comments, and notes. Members can only read them.
- Private comments are visible only to their creator.
- Shared comments are visible to room members.
- Reading progress is visible to its owner and, when opted in, authorized room members.
- Users cannot modify another user's reading progress.
- Invitation usage and membership creation must be validated securely.

Private comments must not leak through broad room-member SELECT policies. The RLS policy must explicitly distinguish shared comments from private comments.

### Cloudflare R2

- Keep the R2 bucket private.
- Do not expose R2 credentials in the APK.
- Do not use permanent public PDF URLs.
- File operations go through the Cloudflare Worker.
- The Worker validates the user's Supabase JWT.
- The Worker checks room membership and book authorization before allowing access.
- Upload, download, and deletion operations must be authorized.

The Worker must not trust a room or book identifier supplied by the client without verifying the user's access.

## 11. File Upload and Download

### Upload

1. User selects a PDF.
2. Android validates the file type and size.
3. The app requests an authorized upload operation.
4. Worker validates the JWT and room membership.
5. Worker handles the R2 upload.
6. Book metadata is stored in PostgreSQL.
7. The book becomes available to room members.

The exact upload protocol should be selected during implementation, considering file size and retry behavior.

### Download

1. User selects a book.
2. Android requests access to the PDF.
3. Worker validates the JWT and room membership.
4. Worker provides the authorized download response.
5. Android downloads the complete PDF.
6. The file is stored in app-managed local storage.
7. The app records the local download state.

A local PDF copy can be removed without deleting the cloud original.

## 12. Offline Synchronization

### Local-first behavior

- Persist changes to Room immediately.
- Add unsynchronized operations to `pending_sync`.
- Retry when connectivity returns.
- Use stable client-generated UUIDs.
- Make write operations idempotent.
- Keep local data available when the network is unavailable.

### Synchronization rules

- New highlights, comments, and notes created offline must be preserved and uploaded later.
- Edits must synchronize to the cloud.
- Deletions must synchronize using soft-delete tombstones.
- Other devices must receive edits and deletions during their next synchronization.
- Private comments must never be synchronized to another user's account.
- Reading progress is tracked independently per user and book.
- Realtime can improve update delivery but must not be required for correctness.

### Conflict handling

- Independent creates must not overwrite each other.
- For concurrent edits to the same note or comment, use a documented last-write-wins policy for the MVP.
- Progress is independent per user/book.
- Deletion must not be silently undone by an older offline copy.
- Use timestamps and synchronization state to identify changes.
- Retry failed operations safely without creating duplicate records.

## 13. Realtime

Supabase Realtime may be used as an optimization for notifying connected members about new or updated shared data.

It is not the source of truth.

The application must still work correctly through normal synchronization and refresh if realtime is disconnected or unavailable.

Private comments must not be broadcast to other room members.

## 14. Main Application Screens

1. Splash / session restoration.
2. Login.
3. Registration.
4. User profile.
5. Rooms list.
6. Create room.
7. Join room using invitation code.
8. Room details and members.
9. Room book library.
10. Upload PDF.
11. PDF reader.
12. Highlights and comments.
13. Book and page notes.
14. Reading progress.
15. Download management.
16. Settings and logout.

## 15. Non-Functional Requirements

### Performance
- Smooth PDF page rendering for supported file sizes.
- Avoid loading entire PDF pages into memory unnecessarily.
- Keep scrolling and zoom responsive.
- Avoid blocking the UI during database and network operations.

### Reliability
- Local changes must survive application restarts.
- Failed synchronization must be retryable.
- Duplicate retries must not create duplicate entities.
- Cloud originals must not be modified by annotation operations.

### Security
- Enforce authorization on the backend.
- Keep secrets out of the APK.
- Protect private comments using RLS.
- Keep R2 objects private.
- Validate uploaded files.

### Maintainability
- Separate UI, domain, and data layers.
- Keep provider-specific implementations behind interfaces.
- Keep database changes versioned with Flyway.
- Keep Android local database changes versioned with Room migrations.
- Write tests for synchronization and authorization rules.

## 16. Testing Requirements

### Android
- Authentication flow.
- Room creation and joining.
- PDF rendering and navigation.
- Zoom and page changes.
- Text selection.
- Multi-line highlights.
- Page comments on scanned PDFs.
- Offline PDF reading.
- Local persistence after app restart.
- Offline creation, editing, and deletion.
- Sync retry and duplicate prevention.

### Backend and Database
- Room membership authorization.
- Invitation expiration and usage limits.
- Shared comment visibility.
- Private comment isolation.
- Comment edit propagation.
- Comment deletion propagation.
- Note and highlight authorization.
- Reading progress privacy.
- R2 upload/download authorization.
- Flyway migration validation and execution.

### Cross-device
Test with at least two accounts in the same room:

1. Account A creates a shared comment.
2. Account B sees it.
3. Account A edits it.
4. Account B receives the updated content.
5. Account A deletes it.
6. Account B sees it disappear after synchronization.
7. Account A creates a private comment.
8. Account B cannot read or receive it.
9. Account A edits or deletes the private comment.
10. Account B still cannot access it.

## 17. Development Roadmap

### Phase 1 — Android Foundation and PDF Proof of Concept

No backend implementation yet.

- Create the Kotlin Android project.
- Configure Gradle.
- Set up Compose and navigation.
- Evaluate PDF libraries.
- Open a local PDF.
- Render and navigate pages.
- Implement zoom.
- Track current page.
- Test text selection and highlight overlays.
- Test page comments on scanned PDFs.
- Persist basic local state.

**Exit condition:** A working local PDF reader prototype with validated annotation capabilities.

### Phase 2 — Backend Foundation

- Configure Supabase.
- Set up Flyway.
- Create initial SQL migrations.
- Create database tables and constraints.
- Configure RLS policies.
- Configure private R2 bucket.
- Implement Worker authorization.
- Test secure upload and download.

### Phase 3 — Authentication and Rooms

- Registration and login.
- Profiles.
- Room creation.
- Invitations.
- Membership and roles.

### Phase 4 — Book Library

- Upload PDFs.
- Store book metadata.
- Download PDFs.
- Cache local files.
- Offline access.

### Phase 5 — Collaborative Annotations

- Shared highlights.
- Shared and private comment data model.
- Passage comments.
- Page comments.
- Shared notes.
- Edit and delete synchronization.

### Phase 6 — Reading Progress

- Per-user progress.
- Optional progress sharing.

### Phase 7 — Offline Synchronization

- Persistent pending queue.
- Retry mechanism.
- Conflict handling.
- Soft-delete synchronization.
- Realtime optimization if needed.

### Phase 8 — Testing and Release

- Security tests.
- Cross-device tests.
- Offline tests.
- Performance tests.
- Generate release APK.

## 18. Acceptance Criteria

The MVP is considered ready when:

- A user can register and log in.
- A user can create multiple rooms.
- A user can invite others.
- A room can contain multiple PDF books.
- Room owners can upload PDFs and members can download them securely.
- A member cannot create a highlight, a comment, or a note until the creator makes them an owner.
- Users can read downloaded PDFs offline.
- Room owners can create shared highlights.
- Room owners can comment on highlighted text.
- Room owners can comment on entire pages without selecting text.
- Shared comment edits and deletions propagate to other members.
- Private comments remain visible only to their creators.
- Room owners can create and manage shared notes.
- Reading progress is independent per user.
- Progress sharing is opt-in.
- Offline changes synchronize reliably.
- RLS protects all shared and private data.
- Database schema changes are managed through Flyway.
- The application can be built as an installable Android APK.

## 19. Instructions for AI Development Agents

- Treat this SRS as the source of truth.
- Implement one phase at a time.
- Start with Phase 1 only.
- Do not implement Supabase, Flyway, R2, or room functionality before the PDF proof of concept is validated.
- Evaluate PDF library licensing and capabilities before choosing one.
- Do not introduce Spring Boot.
- Do not introduce a web frontend.
- Do not add excluded MVP features without approval.
- Keep the domain layer provider-independent.
- Use Room for local persistence.
- Use Flyway for Supabase PostgreSQL migrations.
- Use Room migrations for local SQLite schema changes.
- Never put privileged credentials in the APK.
- Enforce authorization using RLS and Worker-side checks.
- Preserve offline changes and synchronize them safely.
- Report files created, tests executed, build status, limitations, and remaining tasks.
- Do not move to the next phase without approval.

**Immediate first task:** Build the smallest Android application, run it on an emulator or physical device, then implement and validate the local PDF reader proof of concept.
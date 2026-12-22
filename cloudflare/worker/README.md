# Shared-room cloud backend

The Android app sends shared-room requests to this Worker. It validates the Supabase access token, checks room membership, stores metadata in Supabase Postgres, and streams private PDFs to and from the bound R2 bucket. Supabase service-role credentials and R2 access credentials are never placed in the Android app.

## Initial setup

1. Run `database/sql/V1__create_profiles.sql` and then `database/sql/V2__create_shared_rooms_and_books.sql` in the Supabase SQL editor.
2. Create the private R2 bucket:

   ```sh
   npx wrangler r2 bucket create read-with-me-pdfs
   ```

3. Install and deploy the Worker:

   ```sh
   cd cloudflare/worker
   npm install
   npx wrangler secret put SUPABASE_URL
   npx wrangler secret put SUPABASE_PUBLISHABLE_KEY
   npx wrangler secret put SUPABASE_SECRET_KEY
   npm run deploy
   ```

   Enter values in Wrangler's prompts. The Supabase secret key must stay in the Worker secret store; never put it in `local.properties`, Android resources, or `BuildConfig`.

4. Copy the deployed Worker URL into the ignored Android `local.properties` file:

   ```properties
   cloudflare.workerUrl=https://read-with-me-storage.YOUR_SUBDOMAIN.workers.dev
   ```

   Keep the existing `supabase.url` and `supabase.publishableKey` entries there too. `local.properties.example` documents the expected keys.

## Current limits and sync scope

- The database reservation function caps this app's tracked R2 usage at 8,000,000,000 bytes, leaving headroom below R2's 10 GB-month free allowance.
- Uploads are limited to 95 MiB per PDF to stay below Cloudflare's 100 MB request-body limit on Free/Pro zones.
- Guests and existing on-device rooms remain local. New rooms created while signed in are shared; a member joins with the room code.
- PDFs are downloaded into the app cache before opening in PDFium. Deleting a shared room removes its cloud PDFs for all members; deleting a book is allowed to its uploader or the room owner.
- Reading progress, comments, and annotations are still device-local and are not synchronized in this first cloud layer.
- Updates made by other members appear after the room or library is reopened; this first layer does not use realtime subscriptions.
- Cloud room metadata and PDF operations are isolated behind `CloudLibraryProvider`; replacing the cloud backend does not require changing Compose screens or the local repository.

## Worker provider boundaries

`src/providers.ts` is the Worker composition point. Authentication, room/book metadata, and PDF object storage are exposed through separate interfaces; the current adapters use Supabase Auth/Postgres and Cloudflare R2. Replacing one backend means implementing its interface and changing the composition there, while the route handlers keep their existing API behavior.

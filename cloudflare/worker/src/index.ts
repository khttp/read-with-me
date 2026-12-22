import { ApiError } from "./errors";
import type { AuthenticatedUser } from "./auth";
import type { CloudMetadataProvider, CloudRoom } from "./metadata";
import { createCloudProviders } from "./providers";
import type { PdfStorageProvider } from "./storage";
import type { WorkerEnv } from "./env";

const MAX_UPLOAD_BYTES = 95 * 1024 * 1024;
const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET,POST,PATCH,DELETE,OPTIONS",
  "Access-Control-Allow-Headers": "Authorization,Content-Type,Content-Length,X-Book-Title",
};

export default {
  async fetch(request: Request, env: WorkerEnv): Promise<Response> {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    try {
      const providers = createCloudProviders(env);
      const user = await providers.auth.authenticate(request);
      if (!user) return json({ error: "Sign in is required." }, 401);
      const { metadata, pdfStorage } = providers;

      const url = new URL(request.url);
      const parts = url.pathname.split("/").filter(Boolean);
      if (parts[0] !== "v1") return json({ error: "Not found." }, 404);

      if (parts.length === 2 && parts[1] === "rooms" && request.method === "GET") {
        return json(await metadata.listRooms(user.id));
      }
      if (parts.length === 2 && parts[1] === "rooms" && request.method === "POST") {
        return json(await createRoom(request, metadata, user), 201);
      }
      if (parts.length === 2 && parts[1] === "books" && request.method === "GET") {
        return json(await metadata.listBooks(user.id));
      }
      if (parts.length === 3 && parts[1] === "rooms" && parts[2] === "join" && request.method === "POST") {
        return json(await joinRoom(request, metadata, user));
      }
      if (parts.length === 3 && parts[1] === "rooms" && request.method === "GET") {
        return json(await listBooks(metadata, user, parts[2]));
      }
      if (parts.length === 3 && parts[1] === "rooms" && request.method === "PATCH") {
        return json(await renameRoom(request, metadata, user, parts[2]));
      }
      if (parts.length === 3 && parts[1] === "rooms" && request.method === "DELETE") {
        return json(await deleteRoom(metadata, pdfStorage, user, parts[2]));
      }
      if (parts.length === 4 && parts[1] === "rooms" && parts[3] === "books" && request.method === "POST") {
        return json(await uploadBook(request, metadata, pdfStorage, user, parts[2]), 201);
      }
      if (parts.length === 3 && parts[1] === "books" && request.method === "DELETE") {
        return json(await deleteBook(metadata, pdfStorage, user, parts[2]));
      }
      if (parts.length === 4 && parts[1] === "books" && parts[3] === "file" && request.method === "GET") {
        return await downloadBook(metadata, pdfStorage, user, parts[2]);
      }
      return json({ error: "Not found." }, 404);
    } catch (error) {
      console.error("Cloud API request failed", error);
      if (error instanceof ApiError) {
        return json({ error: error.message }, error.status);
      }
      return json(
        { error: "The cloud request failed. Please try again." },
        500,
      );
    }
  },
};

async function createRoom(
  request: Request,
  metadata: CloudMetadataProvider,
  user: AuthenticatedUser,
): Promise<unknown> {
  const body = (await request.json()) as { name?: string };
  const name = body.name?.trim();
  if (!name || name.length > 80) {
    throw new ApiError(400, "Room name must be between 1 and 80 characters.");
  }

  const code = `${randomCode()}-${randomCode()}`;
  return metadata.createRoom(name, user.id, code);
}

async function joinRoom(
  request: Request,
  metadata: CloudMetadataProvider,
  user: AuthenticatedUser,
): Promise<unknown> {
  const body = (await request.json()) as { code?: string };
  const code = body.code?.trim().toUpperCase();
  if (!code || !/^[A-Z0-9]{4}-[A-Z0-9]{4}$/.test(code)) {
    throw new ApiError(400, "Enter a valid room code.");
  }
  return metadata.joinRoom(code, user.id);
}

async function listBooks(
  metadata: CloudMetadataProvider,
  user: AuthenticatedUser,
  roomId: string,
): Promise<unknown[]> {
  await requireMembership(metadata, roomId, user.id);
  return metadata.getRoomBooks(roomId, user.id);
}

async function uploadBook(
  request: Request,
  metadata: CloudMetadataProvider,
  pdfStorage: PdfStorageProvider,
  user: AuthenticatedUser,
  roomId: string,
): Promise<unknown> {
  await requireMembership(metadata, roomId, user.id);

  const rawTitle = request.headers.get("X-Book-Title");
  let title = "";
  try {
    title = rawTitle ? decodeURIComponent(rawTitle.replace(/\+/g, "%20")).trim() : "";
  } catch {
    throw new ApiError(400, "Invalid book title.");
  }
  const expectedBytes = Number(request.headers.get("Content-Length"));
  if (!title || title.length > 240) {
    throw new ApiError(400, "Book title must be between 1 and 240 characters.");
  }
  if (!Number.isSafeInteger(expectedBytes) || expectedBytes <= 0 || expectedBytes > MAX_UPLOAD_BYTES) {
    throw new ApiError(413, "PDFs must be smaller than 95 MiB on the current Cloudflare upload limit.");
  }

  const objectKey = `${roomId}/${crypto.randomUUID()}.pdf`;
  const reservationId = await metadata.reserveUpload({
    roomId,
    userId: user.id,
    objectKey,
    title,
    expectedBytes,
  });

  try {
    if (!request.body) throw new Error("The PDF upload body is empty.");
    const storedSize = await pdfStorage.put(objectKey, request.body, expectedBytes);

    const book = await metadata.completeUpload(reservationId, storedSize);
    if (!book) throw new Error("The uploaded PDF could not be added to the room.");
    return { ...book, document_uri: `shared://${book.id}`, can_remove: true };
  } catch (error) {
    const cleanupResults = await Promise.allSettled([
      pdfStorage.delete(objectKey),
      metadata.cancelUpload(reservationId),
    ]);
    cleanupResults.forEach((result) => {
      if (result.status === "rejected") console.error("Upload cleanup failed", result.reason);
    });
    throw error;
  }
}

async function downloadBook(
  metadata: CloudMetadataProvider,
  pdfStorage: PdfStorageProvider,
  user: AuthenticatedUser,
  bookId: string,
): Promise<Response> {
  requireUuid(bookId);
  const book = await metadata.getBookForDownload(bookId);
  if (!book) return json({ error: "PDF not found." }, 404);
  await requireMembership(metadata, book.room_id, user.id);

  const object = await pdfStorage.get(book.object_key);
  if (!object) return json({ error: "PDF file is missing from storage." }, 404);
  const headers = new Headers(CORS_HEADERS);
  object.writeHttpMetadata(headers);
  headers.set("Content-Length", object.size.toString());
  headers.set("Content-Type", "application/pdf");
  headers.set("Cache-Control", "private, no-store");
  return new Response(object.body, { headers });
}

async function deleteBook(
  metadata: CloudMetadataProvider,
  pdfStorage: PdfStorageProvider,
  user: AuthenticatedUser,
  bookId: string,
): Promise<unknown> {
  requireUuid(bookId);
  const book = await metadata.getBookForDeletion(bookId);
  if (!book) return { deleted: true };
  await requireMembership(metadata, book.room_id, user.id);
  if (book.uploaded_by !== user.id) await requireOwner(metadata, book.room_id, user.id);
  await pdfStorage.delete(book.object_key);
  await metadata.deleteBookRecord(bookId);
  return { deleted: true };
}

async function renameRoom(
  request: Request,
  metadata: CloudMetadataProvider,
  user: AuthenticatedUser,
  roomId: string,
): Promise<unknown> {
  await requireOwner(metadata, roomId, user.id);
  const body = (await request.json()) as { name?: string };
  const name = body.name?.trim();
  if (!name || name.length > 80) {
    throw new ApiError(400, "Room name must be between 1 and 80 characters.");
  }
  const room = await metadata.renameRoom(roomId, name);
  if (!room) throw new Error("The room could not be renamed.");
  return { ...room, is_owner: true };
}

async function deleteRoom(
  metadata: CloudMetadataProvider,
  pdfStorage: PdfStorageProvider,
  user: AuthenticatedUser,
  roomId: string,
): Promise<unknown> {
  const room = await requireOwner(metadata, roomId, user.id);
  const books = await metadata.getRoomBooksForDeletion(room.id);
  const objectKeys = books.map((book) => book.object_key);
  await pdfStorage.delete(objectKeys);
  await metadata.deleteRoomBookRecords(room.id);
  await metadata.deleteRoomRecord(room.id);
  return { deleted: true, book_ids: books.map((book) => book.id) };
}

async function requireMembership(
  metadata: CloudMetadataProvider,
  roomId: string,
  userId: string,
): Promise<void> {
  requireUuid(roomId);
  if (!(await metadata.isMember(roomId, userId))) {
    throw new ApiError(403, "You are not a member of this room.");
  }
}

async function requireOwner(
  metadata: CloudMetadataProvider,
  roomId: string,
  userId: string,
): Promise<CloudRoom> {
  requireUuid(roomId);
  const room = await metadata.getOwnerRoom(roomId);
  if (!room) throw new ApiError(404, "Room not found.");
  if (room.created_by !== userId) throw new ApiError(403, "Only the room owner can do this.");
  return room;
}

function randomCode(): string {
  const alphabet = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
  const bytes = crypto.getRandomValues(new Uint8Array(4));
  return Array.from(bytes, (byte) => alphabet[byte % alphabet.length]).join("");
}

function requireUuid(value: string): void {
  if (!UUID_PATTERN.test(value)) throw new ApiError(400, "Invalid resource identifier.");
}

function json(value: unknown, status = 200): Response {
  return new Response(JSON.stringify(value), {
    status,
    headers: {
      ...CORS_HEADERS,
      "Content-Type": "application/json; charset=utf-8",
    },
  });
}

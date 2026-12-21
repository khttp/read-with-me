interface Env {
  PDF_BUCKET: R2Bucket;
  SUPABASE_URL: string;
  SUPABASE_PUBLISHABLE_KEY: string;
  SUPABASE_SECRET_KEY: string;
}

interface AuthenticatedUser {
  id: string;
}

interface CloudRoom {
  id: string;
  room_code: string;
  name: string;
  created_by: string;
  created_at: string;
}

interface CloudBook {
  id: string;
  room_id: string;
  title: string;
  object_key: string;
  file_size_bytes: number;
  uploaded_by?: string;
  created_at: string;
}

const MAX_UPLOAD_BYTES = 95 * 1024 * 1024;
const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET,POST,PATCH,DELETE,OPTIONS",
  "Access-Control-Allow-Headers": "Authorization,Content-Type,Content-Length,X-Book-Title",
};

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    try {
      const user = await authenticate(request, env);
      if (!user) return json({ error: "Sign in is required." }, 401);

      const url = new URL(request.url);
      const parts = url.pathname.split("/").filter(Boolean);
      if (parts[0] !== "v1") return json({ error: "Not found." }, 404);

      if (parts.length === 2 && parts[1] === "rooms" && request.method === "GET") {
        return json(await listRooms(env, user));
      }
      if (parts.length === 2 && parts[1] === "rooms" && request.method === "POST") {
        return json(await createRoom(request, env, user), 201);
      }
      if (parts.length === 2 && parts[1] === "books" && request.method === "GET") {
        return json(await listAllBooks(env, user));
      }
      if (parts.length === 3 && parts[1] === "rooms" && parts[2] === "join" && request.method === "POST") {
        return json(await joinRoom(request, env, user));
      }
      if (parts.length === 3 && parts[1] === "rooms" && request.method === "GET") {
        return json(await listBooks(env, user, parts[2]));
      }
      if (parts.length === 3 && parts[1] === "rooms" && request.method === "PATCH") {
        return json(await renameRoom(request, env, user, parts[2]));
      }
      if (parts.length === 3 && parts[1] === "rooms" && request.method === "DELETE") {
        return json(await deleteRoom(env, user, parts[2]));
      }
      if (parts.length === 4 && parts[1] === "rooms" && parts[3] === "books" && request.method === "POST") {
        return json(await uploadBook(request, env, user, parts[2]), 201);
      }
      if (parts.length === 3 && parts[1] === "books" && request.method === "DELETE") {
        return json(await deleteBook(env, user, parts[2]));
      }
      if (parts.length === 4 && parts[1] === "books" && parts[3] === "file" && request.method === "GET") {
        return await downloadBook(env, user, parts[2]);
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

async function authenticate(request: Request, env: Env): Promise<AuthenticatedUser | null> {
  const token = request.headers.get("Authorization")?.replace(/^Bearer\s+/i, "");
  if (!token) return null;

  const response = await fetch(`${env.SUPABASE_URL.replace(/\/$/, "")}/auth/v1/user`, {
    headers: {
      apikey: env.SUPABASE_PUBLISHABLE_KEY,
      Authorization: `Bearer ${token}`,
    },
  });
  if (!response.ok) return null;
  const user = (await response.json()) as AuthenticatedUser;
  return user.id ? user : null;
}

async function listRooms(env: Env, user: AuthenticatedUser): Promise<unknown[]> {
  const memberships = await supabase< { room_id: string }[]>(
    env,
    `room_members?user_id=eq.${user.id}&select=room_id`,
  );
  if (memberships.length === 0) return [];

  const ids = memberships.map(({ room_id }) => room_id).join(",");
  const rooms = await supabase<CloudRoom[]>(
    env,
    `reading_rooms?id=in.(${ids})&select=id,room_code,name,created_by,created_at&order=created_at.desc`,
  );
  return rooms.map((room) => ({ ...room, is_owner: room.created_by === user.id }));
}

async function createRoom(request: Request, env: Env, user: AuthenticatedUser): Promise<unknown> {
  const body = (await request.json()) as { name?: string };
  const name = body.name?.trim();
  if (!name || name.length > 80) {
    throw new ApiError(400, "Room name must be between 1 and 80 characters.");
  }

  const code = `${randomCode()}-${randomCode()}`;
  const rows = await supabase<CloudRoom[]>(
    env,
    "reading_rooms",
    {
      method: "POST",
      headers: { Prefer: "return=representation" },
      body: JSON.stringify({ name, created_by: user.id, room_code: code }),
    },
  );
  const room = rows[0];
  if (!room) throw new Error("The room could not be created.");
  return { ...room, is_owner: true };
}

async function joinRoom(request: Request, env: Env, user: AuthenticatedUser): Promise<unknown> {
  const body = (await request.json()) as { code?: string };
  const code = body.code?.trim().toUpperCase();
  if (!code || !/^[A-Z0-9]{4}-[A-Z0-9]{4}$/.test(code)) {
    throw new ApiError(400, "Enter a valid room code.");
  }
  const rooms = await supabase<CloudRoom[]>(
    env,
    `reading_rooms?room_code=eq.${encodeURIComponent(code)}&select=id,room_code,name,created_by,created_at&limit=1`,
  );
  const room = rooms[0];
  if (!room) throw new ApiError(404, "No shared room has that code.");

  await supabase(
    env,
    "room_members?on_conflict=room_id,user_id",
    {
      method: "POST",
      headers: { Prefer: "resolution=ignore-duplicates,return=minimal" },
      body: JSON.stringify({ room_id: room.id, user_id: user.id, role: "member" }),
    },
  );
  return { ...room, is_owner: room.created_by === user.id };
}

async function listBooks(env: Env, user: AuthenticatedUser, roomId: string): Promise<unknown[]> {
  await requireMembership(env, roomId, user.id);
  const rooms = await supabase<Pick<CloudRoom, "created_by">[]>(
    env,
    `reading_rooms?id=eq.${roomId}&select=id,created_by&limit=1`,
  );
  const isOwner = rooms[0]?.created_by === user.id;
  const books = await supabase<CloudBook[]>(
    env,
    `room_books?room_id=eq.${roomId}&select=id,room_id,title,file_size_bytes,uploaded_by,created_at&order=created_at.desc`,
  );
  return books.map((book) => ({
    ...book,
    document_uri: `shared://${book.id}`,
    can_remove: isOwner || book.uploaded_by === user.id,
  }));
}

async function listAllBooks(env: Env, user: AuthenticatedUser): Promise<unknown[]> {
  const memberships = await supabase<{ room_id: string }[]>(
    env,
    `room_members?user_id=eq.${user.id}&select=room_id`,
  );
  if (memberships.length === 0) return [];

  const roomIds = memberships.map(({ room_id }) => room_id).join(",");
  const [rooms, books] = await Promise.all([
    supabase<Pick<CloudRoom, "id" | "name" | "created_by">[]>(
      env,
      `reading_rooms?id=in.(${roomIds})&select=id,name,created_by`,
    ),
    supabase<CloudBook[]>(
      env,
      `room_books?room_id=in.(${roomIds})&select=id,room_id,title,file_size_bytes,uploaded_by,created_at&order=created_at.desc`,
    ),
  ]);
  const roomNames = new Map(rooms.map((room) => [room.id, room]));
  return books.map((book) => ({
    ...book,
    room_name: roomNames.get(book.room_id)?.name ?? "",
    can_remove: roomNames.get(book.room_id)?.created_by === user.id || book.uploaded_by === user.id,
    document_uri: `shared://${book.id}`,
  }));
}

async function uploadBook(
  request: Request,
  env: Env,
  user: AuthenticatedUser,
  roomId: string,
): Promise<unknown> {
  await requireMembership(env, roomId, user.id);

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
  const reservationId = await supabase<string>(
    env,
    "rpc/reserve_r2_upload",
    {
      method: "POST",
      body: JSON.stringify({
        p_room_id: roomId,
        p_user_id: user.id,
        p_object_key: objectKey,
        p_title: title,
        p_expected_bytes: expectedBytes,
      }),
    },
  );

  try {
    if (!request.body) throw new Error("The PDF upload body is empty.");
    await env.PDF_BUCKET.put(objectKey, request.body, {
      httpMetadata: { contentType: "application/pdf" },
    });
    const storedObject = await env.PDF_BUCKET.head(objectKey);
    if (!storedObject || storedObject.size !== expectedBytes) {
      throw new Error("The uploaded file size did not match the selected PDF.");
    }

    const completed = await supabase<CloudBook | CloudBook[]>(
      env,
      "rpc/complete_r2_upload",
      {
        method: "POST",
        body: JSON.stringify({
          p_reservation_id: reservationId,
          p_actual_bytes: storedObject.size,
        }),
      },
    );
    const book = Array.isArray(completed) ? completed[0] : completed;
    if (!book) throw new Error("The uploaded PDF could not be added to the room.");
    return { ...book, document_uri: `shared://${book.id}`, can_remove: true };
  } catch (error) {
    const cleanupResults = await Promise.allSettled([
      env.PDF_BUCKET.delete(objectKey),
      supabase(env, "rpc/cancel_r2_upload", {
        method: "POST",
        body: JSON.stringify({ p_reservation_id: reservationId }),
      }),
    ]);
    cleanupResults.forEach((result) => {
      if (result.status === "rejected") console.error("Upload cleanup failed", result.reason);
    });
    throw error;
  }
}

async function downloadBook(
  env: Env,
  user: AuthenticatedUser,
  bookId: string,
): Promise<Response> {
  requireUuid(bookId);
  const books = await supabase<CloudBook[]>(
    env,
    `room_books?id=eq.${bookId}&select=id,room_id,title,object_key&limit=1`,
  );
  const book = books[0];
  if (!book) return json({ error: "PDF not found." }, 404);
  await requireMembership(env, book.room_id, user.id);

  const object = await env.PDF_BUCKET.get(book.object_key);
  if (!object) return json({ error: "PDF file is missing from storage." }, 404);
  const headers = new Headers(CORS_HEADERS);
  object.writeHttpMetadata(headers);
  headers.set("Content-Length", object.size.toString());
  headers.set("Content-Type", "application/pdf");
  headers.set("Cache-Control", "private, no-store");
  return new Response(object.body, { headers });
}

async function deleteBook(env: Env, user: AuthenticatedUser, bookId: string): Promise<unknown> {
  requireUuid(bookId);
  const books = await supabase<CloudBook[]>(
    env,
    `room_books?id=eq.${bookId}&select=id,room_id,object_key,uploaded_by&limit=1`,
  );
  const book = books[0];
  if (!book) return { deleted: true };
  await requireMembership(env, book.room_id, user.id);
  if (book.uploaded_by !== user.id) await requireOwner(env, book.room_id, user.id);
  await env.PDF_BUCKET.delete(book.object_key);
  await supabase(env, "rpc/delete_r2_book", {
    method: "POST",
    body: JSON.stringify({ p_book_id: bookId }),
  });
  return { deleted: true };
}

async function renameRoom(
  request: Request,
  env: Env,
  user: AuthenticatedUser,
  roomId: string,
): Promise<unknown> {
  const room = await requireOwner(env, roomId, user.id);
  const body = (await request.json()) as { name?: string };
  const name = body.name?.trim();
  if (!name || name.length > 80) {
    throw new ApiError(400, "Room name must be between 1 and 80 characters.");
  }
  const rows = await supabase<CloudRoom[]>(
    env,
    `reading_rooms?id=eq.${room.id}`,
    {
      method: "PATCH",
      headers: { Prefer: "return=representation" },
      body: JSON.stringify({ name }),
    },
  );
  return { ...rows[0], is_owner: true };
}

async function deleteRoom(env: Env, user: AuthenticatedUser, roomId: string): Promise<unknown> {
  const room = await requireOwner(env, roomId, user.id);
  const books = await supabase<CloudBook[]>(
    env,
    `room_books?room_id=eq.${room.id}&select=id,object_key`,
  );
  const objectKeys = books.map((book) => book.object_key);
  for (let index = 0; index < objectKeys.length; index += 1000) {
    await env.PDF_BUCKET.delete(objectKeys.slice(index, index + 1000));
  }
  await supabase(env, "rpc/delete_r2_room_books", {
    method: "POST",
    body: JSON.stringify({ p_room_id: room.id }),
  });
  await supabase(env, `reading_rooms?id=eq.${room.id}`, { method: "DELETE" });
  return { deleted: true, book_ids: books.map((book) => book.id) };
}

async function requireMembership(env: Env, roomId: string, userId: string): Promise<void> {
  requireUuid(roomId);
  const members = await supabase<{ room_id: string }[]>(
    env,
    `room_members?room_id=eq.${roomId}&user_id=eq.${userId}&select=room_id&limit=1`,
  );
  if (members.length === 0) throw new ApiError(403, "You are not a member of this room.");
}

async function requireOwner(env: Env, roomId: string, userId: string): Promise<CloudRoom> {
  requireUuid(roomId);
  const rooms = await supabase<CloudRoom[]>(
    env,
    `reading_rooms?id=eq.${roomId}&select=id,room_code,name,created_by,created_at&limit=1`,
  );
  const room = rooms[0];
  if (!room) throw new ApiError(404, "Room not found.");
  if (room.created_by !== userId) throw new ApiError(403, "Only the room owner can do this.");
  return room;
}

async function supabase<T = unknown>(
  env: Env,
  path: string,
  init: RequestInit = {},
): Promise<T> {
  const baseUrl = env.SUPABASE_URL.replace(/\/$/, "");
  const response = await fetch(`${baseUrl}/rest/v1/${path}`, {
    ...init,
    headers: {
      apikey: env.SUPABASE_SECRET_KEY,
      "Content-Type": "application/json",
      ...init.headers,
    },
  });
  if (!response.ok) {
    const message = (await response.text()).slice(0, 500);
    if (message.includes("Shared PDF storage is full")) {
      throw new ApiError(507, "Shared PDF storage is full.");
    }
    if (message.includes("Invalid file size")) {
      throw new ApiError(413, "The selected PDF size is invalid.");
    }
    if (message.includes("Room membership required")) {
      throw new ApiError(403, "You are not a member of this room.");
    }
    throw new Error(`Supabase request failed (${response.status}): ${message}`);
  }
  if (response.status === 204) return undefined as T;
  const responseText = await response.text();
  return responseText ? (JSON.parse(responseText) as T) : (undefined as T);
}

function randomCode(): string {
  const alphabet = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
  const bytes = crypto.getRandomValues(new Uint8Array(4));
  return Array.from(bytes, (byte) => alphabet[byte % alphabet.length]).join("");
}

function requireUuid(value: string): void {
  if (!UUID_PATTERN.test(value)) throw new ApiError(400, "Invalid resource identifier.");
}

class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message);
  }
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

import { ApiError } from "./errors";
import type { AuthenticatedUser } from "./auth";
import type {
  CloudMetadataProvider,
  CloudRoom,
  CreatedCursor,
  CursorPage,
  RoomBookListing,
  SharedPageComment,
  SharedStroke,
} from "./metadata";
import { createCloudProviders } from "./providers";
import type { PdfStorageProvider } from "./storage";
import type { WorkerEnv } from "./env";

const MAX_UPLOAD_BYTES = 95 * 1024 * 1024;
const MAX_COMMENT_LENGTH = 2000;
const MAX_HIGHLIGHT_POINTS = 5000;
const MAX_HIGHLIGHT_POINTS_LENGTH = 250000;
const HIGHLIGHT_STROKE_WIDTH_RATIO = 0.035;
const PEN_STROKE_WIDTH_RATIO = 0.005;
const HIGHLIGHT_COLORS = new Set([0x66ffe16a, 0x6656c99a, 0x66f48fb1]);
const PEN_COLORS = new Set([
  0xff1565c0 | 0,
  0xff212121 | 0,
  0xffd32f2f | 0,
  0xff388e3c | 0,
  0xff7b1fa2 | 0,
  0xffef6c00 | 0,
]);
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
        const page = parsePageParameters(url);
        return json(await metadata.listRooms(user.id, page.cursor, page.limit));
      }
      if (parts.length === 2 && parts[1] === "rooms" && request.method === "POST") {
        return json(await createRoom(request, metadata, user), 201);
      }
      if (parts.length === 2 && parts[1] === "books" && request.method === "GET") {
        const page = parsePageParameters(url);
        return json(await metadata.listBooks(user.id, page.cursor, page.limit));
      }
      if (parts.length === 2 && parts[1] === "profile") {
        if (request.method === "GET") {
          const profile = await metadata.getProfile(user.id);
          if (!profile) throw new ApiError(404, "Profile not found.");
          return json(profile);
        }
        if (request.method === "PATCH") {
          const body = await readJsonObject(request);
          const username = typeof body.username === "string" ? body.username.trim().toLowerCase() : "";
          if (!/^[a-z0-9_]{3,24}$/.test(username)) {
            throw new ApiError(400, "Username must be 3–24 characters using letters, numbers, or underscores.");
          }
          await metadata.updateUsername(user.id, username);
          const profile = await metadata.getProfile(user.id);
          if (!profile) throw new Error("The updated profile could not be loaded.");
          return json(profile);
        }
      }
      if (parts.length === 2 && parts[1] === "invitations" && request.method === "GET") {
        return json(await metadata.listPendingInvitations(user.id));
      }
      if (
        parts.length === 3 &&
        parts[1] === "invitations" &&
        request.method === "PATCH"
      ) {
        return json(await respondToInvitation(request, metadata, user, parts[2]));
      }
      if (parts.length === 4 && parts[1] === "books" && parts[3] === "comments") {
        if (request.method === "GET") {
          return json(await listPageComments(url, metadata, user, parts[2]));
        }
        if (request.method === "POST") {
          return json(await createPageComment(request, metadata, user, parts[2]), 201);
        }
      }
      if (
        parts.length === 4 &&
        parts[1] === "books" &&
        (parts[3] === "strokes" || parts[3] === "highlights")
      ) {
        if (request.method === "GET") {
          return json(await listStrokes(url, metadata, user, parts[2]));
        }
        if (request.method === "POST") {
          return json(await createStroke(request, metadata, user, parts[2]), 201);
        }
      }
      if (
        parts.length === 5 &&
        parts[1] === "books" &&
        (parts[3] === "strokes" || parts[3] === "highlights") &&
        parts[4] === "erase" &&
        request.method === "POST"
      ) {
        return json(await deleteStrokes(request, metadata, user, parts[2]));
      }
      if (parts.length === 3 && parts[1] === "comments") {
        if (request.method === "PATCH") {
          return json(await updatePageComment(request, metadata, user, parts[2]));
        }
        if (request.method === "DELETE") {
          return json(await deletePageComment(metadata, user, parts[2]));
        }
      }
      if (
        parts.length === 3 &&
        (parts[1] === "strokes" || parts[1] === "highlights") &&
        request.method === "PATCH"
      ) {
        return json(await updateStroke(request, metadata, user, parts[2]));
      }
      if (parts.length === 3 && parts[1] === "rooms" && parts[2] === "join" && request.method === "POST") {
        return json(await joinRoom(request, metadata, user));
      }
      if (
        parts.length === 4 &&
        parts[1] === "rooms" &&
        parts[3] === "invitations" &&
        request.method === "POST"
      ) {
        await requireRoomOwner(metadata, parts[2], user.id);
        const body = await readJsonObject(request);
        const username = typeof body.username === "string" ? body.username.trim().toLowerCase() : "";
        if (!/^[a-z0-9_]{3,24}$/.test(username)) {
          throw new ApiError(400, "Enter a valid username.");
        }
        await metadata.createRoomInvitation(parts[2], user.id, username);
        return json({ invited: true }, 201);
      }
      if (
        parts.length === 4 &&
        parts[1] === "rooms" &&
        parts[3] === "members" &&
        request.method === "GET"
      ) {
        await requireMembership(metadata, parts[2], user.id);
        return json(await metadata.listRoomMembers(parts[2]));
      }
      if (
        parts.length === 5 &&
        parts[1] === "rooms" &&
        parts[3] === "members" &&
        request.method === "DELETE"
      ) {
        return json(await removeRoomMember(metadata, user, parts[2], parts[4]));
      }
      if (
        parts.length === 6 &&
        parts[1] === "rooms" &&
        parts[3] === "members" &&
        parts[5] === "role" &&
        request.method === "PATCH"
      ) {
        return json(await updateRoomMemberRole(request, metadata, user, parts[2], parts[4]));
      }
      if (parts.length === 3 && parts[1] === "rooms" && request.method === "GET") {
        const page = parsePageParameters(url);
        return json(await listBooks(metadata, user, parts[2], page.cursor, page.limit));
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
  const joinRequest = await metadata.joinRoom(code, user.id);
  return { request_created: true, ...joinRequest };
}

async function respondToInvitation(
  request: Request,
  metadata: CloudMetadataProvider,
  user: AuthenticatedUser,
  invitationId: string,
): Promise<{ accepted: boolean }> {
  requireUuid(invitationId);
  const invitation = await metadata.getInvitation(invitationId);
  if (!invitation || invitation.status !== "pending") {
    throw new ApiError(404, "Pending invitation not found.");
  }
  const body = await readJsonObject(request);
  const action = body.action;
  if (action !== "accept" && action !== "decline") {
    throw new ApiError(400, "Choose whether to accept or decline.");
  }

  if (invitation.request_type === "username_invite") {
    if (invitation.invitee_id !== user.id) {
      throw new ApiError(403, "Only the invited user can respond.");
    }
  } else {
    if (invitation.inviter_id === user.id) {
      throw new ApiError(403, "The requester cannot approve their own room request.");
    }
    await requireRoomOwner(metadata, invitation.room_id, user.id);
  }
  await metadata.respondToInvitation(
    invitationId,
    user.id,
    action === "accept" ? "accepted" : "declined",
  );
  return { accepted: action === "accept" };
}

async function updateRoomMemberRole(
  request: Request,
  metadata: CloudMetadataProvider,
  user: AuthenticatedUser,
  roomId: string,
  memberId: string,
): Promise<{ updated: true }> {
  requireUuid(memberId);
  const room = await metadata.getOwnerRoom(roomId);
  if (!room) throw new ApiError(404, "Room not found.");
  if (room.created_by !== user.id) {
    throw new ApiError(403, "Only the room creator can change owner roles.");
  }
  const body = await readJsonObject(request);
  const role = body.role;
  if (role !== "owner" && role !== "member") {
    throw new ApiError(400, "Choose owner or member.");
  }
  if (memberId === room.created_by && role !== "owner") {
    throw new ApiError(400, "The room creator must remain an owner.");
  }
  if (!(await metadata.getRoomMembershipRole(roomId, memberId))) {
    throw new ApiError(404, "Room member not found.");
  }
  await metadata.updateRoomMemberRole(roomId, memberId, role);
  return { updated: true };
}

async function removeRoomMember(
  metadata: CloudMetadataProvider,
  user: AuthenticatedUser,
  roomId: string,
  memberId: string,
): Promise<{ removed: true }> {
  requireUuid(memberId);
  await requireRoomOwner(metadata, roomId, user.id);
  const room = await metadata.getOwnerRoom(roomId);
  if (!room) throw new ApiError(404, "Room not found.");
  if (memberId === room.created_by) {
    throw new ApiError(400, "The room creator cannot be removed.");
  }
  const memberRole = await metadata.getRoomMembershipRole(roomId, memberId);
  if (!memberRole) throw new ApiError(404, "Room member not found.");
  if (memberRole === "owner" && room.created_by !== user.id) {
    throw new ApiError(403, "Only the room creator can remove another owner.");
  }
  await metadata.removeRoomMember(roomId, memberId);
  return { removed: true };
}

async function requireRoomOwner(
  metadata: CloudMetadataProvider,
  roomId: string,
  userId: string,
): Promise<void> {
  requireUuid(roomId);
  const role = await metadata.getRoomMembershipRole(roomId, userId);
  if (role !== "owner") throw new ApiError(403, "Only room owners can do this.");
}

async function requireBookOwner(
  metadata: CloudMetadataProvider,
  bookId: string,
  userId: string,
): Promise<void> {
  requireUuid(bookId);
  const roomId = await metadata.getBookRoomId(bookId);
  if (!roomId) throw new ApiError(404, "Shared PDF not found.");
  await requireRoomOwner(metadata, roomId, userId);
}

async function listBooks(
  metadata: CloudMetadataProvider,
  user: AuthenticatedUser,
  roomId: string,
  cursor: CreatedCursor | null,
  limit: number,
): Promise<CursorPage<RoomBookListing>> {
  await requireMembership(metadata, roomId, user.id);
  return metadata.getRoomBooks(roomId, user.id, cursor, limit);
}

function parsePageParameters(url: URL): { cursor: CreatedCursor | null; limit: number } {
  const rawCursor = url.searchParams.get("cursor");
  const rawLimit = url.searchParams.get("limit") ?? "100";
  const limit = Number(rawLimit);
  if (
    !Number.isSafeInteger(limit) ||
    limit < 1 ||
    limit > 100
  ) {
    throw new ApiError(400, "Page limit must be between 1 and 100.");
  }
  if (rawCursor === null) return { cursor: null, limit };
  try {
    const base64 = rawCursor.replace(/-/g, "+").replace(/_/g, "/");
    const paddedBase64 = base64 + "=".repeat((4 - base64.length % 4) % 4);
    const cursor = JSON.parse(atob(paddedBase64)) as Partial<CreatedCursor>;
    if (
      typeof cursor.created_at !== "string" ||
      !Number.isFinite(Date.parse(cursor.created_at)) ||
      typeof cursor.id !== "string" ||
      !UUID_PATTERN.test(cursor.id)
    ) {
      throw new Error("Invalid cursor.");
    }
    return { cursor: { created_at: cursor.created_at, id: cursor.id }, limit };
  } catch {
    throw new ApiError(400, "Invalid page cursor.");
  }
}

async function listPageComments(
  url: URL,
  metadata: CloudMetadataProvider,
  user: AuthenticatedUser,
  bookId: string,
): Promise<
  (SharedPageComment & {
    author_display_name: string;
    author_username: string;
    can_edit: boolean;
  })[]
> {
  const role = await getBookMembershipRole(metadata, bookId, user.id);
  const pageNumber = parsePageNumber(url.searchParams.get("page"));
  const comments = await metadata.listSharedPageComments(bookId, pageNumber);
  const profiles = await metadata.getProfiles(comments.map((comment) => comment.created_by));
  const profilesById = new Map(profiles.map((profile) => [profile.id, profile]));
  return comments.map((comment) => {
    const author = profilesById.get(comment.created_by);
    return {
      ...comment,
      author_display_name: author?.display_name ?? "Reader",
      author_username: author?.username ?? "",
      can_edit: role === "owner",
    };
  });
}

async function createPageComment(
  request: Request,
  metadata: CloudMetadataProvider,
  user: AuthenticatedUser,
  bookId: string,
): Promise<
  SharedPageComment & {
    author_display_name: string;
    author_username: string;
    can_edit: true;
  }
> {
  await requireBookOwner(metadata, bookId, user.id);
  const body = await readJsonObject(request);
  const pageNumber = parsePageNumber(body.page_number);
  const content = typeof body.content === "string" ? body.content.trim() : "";
  const anchorText = body.anchor_text;
  if (!content || content.length > MAX_COMMENT_LENGTH) {
    throw new ApiError(400, "Comments must be between 1 and 2,000 characters.");
  }
  if (
    anchorText !== undefined &&
    anchorText !== null &&
    (typeof anchorText !== "string" || anchorText.length > MAX_COMMENT_LENGTH)
  ) {
    throw new ApiError(400, "The selected text is too long to attach to a comment.");
  }
  const comment = await metadata.createSharedPageComment({
    bookId,
    pageNumber,
    anchorText: typeof anchorText === "string" ? anchorText : null,
    content,
    userId: user.id,
  });
  if (!comment) throw new Error("The shared comment could not be created.");
  const author = await metadata.getProfile(user.id);
  return {
    ...comment,
    author_display_name: author?.display_name ?? "Reader",
    author_username: author?.username ?? "",
    can_edit: true,
  };
}

async function updatePageComment(
  request: Request,
  metadata: CloudMetadataProvider,
  user: AuthenticatedUser,
  commentIdValue: string,
): Promise<{ updated: true }> {
  const commentId = parseCommentId(commentIdValue);
  const comment = await metadata.getSharedPageComment(commentId);
  if (!comment || comment.deleted_at) throw new ApiError(404, "Comment not found.");
  await requireBookOwner(metadata, comment.book_id, user.id);
  const body = await readJsonObject(request);
  const content = typeof body.content === "string" ? body.content.trim() : "";
  if (!content || content.length > MAX_COMMENT_LENGTH) {
    throw new ApiError(400, "Comments must be between 1 and 2,000 characters.");
  }
  if (!(await metadata.updateSharedPageComment(commentId, content))) {
    throw new ApiError(404, "Comment not found.");
  }
  return { updated: true };
}

async function deletePageComment(
  metadata: CloudMetadataProvider,
  user: AuthenticatedUser,
  commentIdValue: string,
): Promise<{ deleted: true }> {
  const commentId = parseCommentId(commentIdValue);
  const comment = await metadata.getSharedPageComment(commentId);
  if (!comment || comment.deleted_at) throw new ApiError(404, "Comment not found.");
  await requireBookOwner(metadata, comment.book_id, user.id);
  if (!(await metadata.deleteSharedPageComment(commentId))) {
    throw new ApiError(404, "Comment not found.");
  }
  return { deleted: true };
}

async function listStrokes(
  url: URL,
  metadata: CloudMetadataProvider,
  user: AuthenticatedUser,
  bookId: string,
): Promise<(SharedStroke & { can_edit: boolean })[]> {
  const role = await getBookMembershipRole(metadata, bookId, user.id);
  const pageNumber = parsePageNumber(url.searchParams.get("page"));
  const strokes = await metadata.listSharedStrokes(bookId, pageNumber);
  return strokes.map((stroke) => ({
    ...stroke,
    can_edit: role === "owner",
  }));
}

async function createStroke(
  request: Request,
  metadata: CloudMetadataProvider,
  user: AuthenticatedUser,
  bookId: string,
): Promise<SharedStroke & { can_edit: true }> {
  await requireBookOwner(metadata, bookId, user.id);
  const body = await readJsonObject(request);
  const id = typeof body.id === "string" ? body.id : "";
  const pageNumber = parsePageNumber(body.page_number);
  const points = typeof body.points === "string" ? body.points : "";
  const strokeColor = body.stroke_color;
  const strokeWidthRatio = body.stroke_width_ratio;
  const strokeType = body.stroke_type ?? "highlighter";
  if (!UUID_PATTERN.test(id)) throw new ApiError(400, "Invalid stroke identifier.");
  if (!isValidHighlightPoints(points)) {
    throw new ApiError(400, "The stroke data is invalid or too large.");
  }
  if (strokeType !== "pen" && strokeType !== "highlighter") {
    throw new ApiError(400, "Invalid stroke type.");
  }
  const allowedColors = strokeType === "pen" ? PEN_COLORS : HIGHLIGHT_COLORS;
  const expectedWidth = strokeType === "pen"
    ? PEN_STROKE_WIDTH_RATIO
    : HIGHLIGHT_STROKE_WIDTH_RATIO;
  if (typeof strokeColor !== "number" || !allowedColors.has(strokeColor)) {
    throw new ApiError(400, `Choose one of the available ${strokeType} colors.`);
  }
  if (
    typeof strokeWidthRatio !== "number" ||
    !Number.isFinite(strokeWidthRatio) ||
    Math.abs(strokeWidthRatio - expectedWidth) > 0.00001
  ) {
    throw new ApiError(400, "Invalid stroke width.");
  }
  const stroke = await metadata.createSharedStroke({
    id,
    bookId,
    pageNumber,
    points,
    strokeColor,
    strokeWidthRatio,
    strokeType,
    userId: user.id,
  });
  if (!stroke) throw new Error("The shared stroke could not be created.");
  return { ...stroke, can_edit: true };
}

async function deleteStrokes(
  request: Request,
  metadata: CloudMetadataProvider,
  user: AuthenticatedUser,
  bookId: string,
): Promise<{ deleted: true }> {
  await requireBookOwner(metadata, bookId, user.id);
  const body = await readJsonObject(request);
  const ids = body.ids;
  if (
    !Array.isArray(ids) ||
    ids.length > 100 ||
    ids.some((id) => typeof id !== "string" || !UUID_PATTERN.test(id))
  ) {
    throw new ApiError(400, "Invalid stroke identifiers.");
  }
  const strokeIds = ids.filter((id): id is string => typeof id === "string");
  await metadata.deleteSharedStrokes(bookId, strokeIds);
  return { deleted: true };
}

async function updateStroke(
  request: Request,
  metadata: CloudMetadataProvider,
  user: AuthenticatedUser,
  strokeId: string,
): Promise<{ updated: true }> {
  requireUuid(strokeId);
  const stroke = await metadata.getSharedStroke(strokeId);
  if (!stroke) throw new ApiError(404, "Stroke not found.");
  await requireBookOwner(metadata, stroke.book_id, user.id);
  const body = await readJsonObject(request);
  if (typeof body.undone !== "boolean") {
    throw new ApiError(400, "Choose whether to undo or redo the stroke.");
  }
  const undoneAt = body.undone ? new Date().toISOString() : null;
  if (!(await metadata.updateSharedStrokeUndo(strokeId, undoneAt))) {
    throw new ApiError(404, "Stroke not found.");
  }
  return { updated: true };
}

async function uploadBook(
  request: Request,
  metadata: CloudMetadataProvider,
  pdfStorage: PdfStorageProvider,
  user: AuthenticatedUser,
  roomId: string,
): Promise<unknown> {
  await requireRoomOwner(metadata, roomId, user.id);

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
  await requireRoomOwner(metadata, book.room_id, user.id);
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
  return { ...room, is_owner: true, is_creator: true };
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

async function requireBookMembership(
  metadata: CloudMetadataProvider,
  bookId: string,
  userId: string,
): Promise<void> {
  await getBookMembershipRole(metadata, bookId, userId);
}

async function getBookMembershipRole(
  metadata: CloudMetadataProvider,
  bookId: string,
  userId: string,
): Promise<"owner" | "member"> {
  requireUuid(bookId);
  const roomId = await metadata.getBookRoomId(bookId);
  if (!roomId) throw new ApiError(404, "Shared PDF not found.");
  const role = await metadata.getRoomMembershipRole(roomId, userId);
  if (!role) throw new ApiError(403, "You are not a member of this room.");
  return role;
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

function parsePageNumber(value: unknown): number {
  const pageNumber = typeof value === "number"
    ? value
    : typeof value === "string" && value.trim().length > 0
      ? Number(value)
      : Number.NaN;
  if (!Number.isSafeInteger(pageNumber) || pageNumber < 0 || pageNumber > 10000) {
    throw new ApiError(400, "Invalid page number.");
  }
  return pageNumber;
}

function parseCommentId(value: string): number {
  if (!/^[1-9]\d{0,15}$/.test(value)) throw new ApiError(400, "Invalid comment identifier.");
  const id = Number(value);
  if (!Number.isSafeInteger(id)) throw new ApiError(400, "Invalid comment identifier.");
  return id;
}

async function readJsonObject(request: Request): Promise<Record<string, unknown>> {
  let body: unknown;
  try {
    body = await request.json();
  } catch {
    throw new ApiError(400, "The request body must contain valid JSON.");
  }
  if (typeof body !== "object" || body === null || Array.isArray(body)) {
    throw new ApiError(400, "The request body must be a JSON object.");
  }
  return body as Record<string, unknown>;
}

function isValidHighlightPoints(points: string): boolean {
  if (points.length === 0 || points.length > MAX_HIGHLIGHT_POINTS_LENGTH) return false;
  const entries = points.split(";");
  if (entries.length > MAX_HIGHLIGHT_POINTS) return false;
  return entries.every((entry) => {
    const coordinates = entry.split(",");
    if (coordinates.length !== 2 || coordinates.some((coordinate) => coordinate.trim() === "")) {
      return false;
    }
    const numericPattern = /^[+-]?(?:\d+\.?\d*|\.\d+)(?:e[+-]?\d+)?$/i;
    if (coordinates.some((coordinate) => !numericPattern.test(coordinate.trim()))) return false;
    const x = Number(coordinates[0]);
    const y = Number(coordinates[1]);
    return Number.isFinite(x) && Number.isFinite(y) && x >= 0 && x <= 1 && y >= 0 && y <= 1;
  });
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

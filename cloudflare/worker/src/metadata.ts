import { ApiError } from "./errors";

// Message-only copies of the database limits. Keep them in sync with
// database/sql/V7__limit_room_pdf_count.sql, database/sql/V8__limit_rooms_per_account.sql,
// and app/src/main/java/com/example/musamer/domain/repository/RoomRepository.kt.
const MAX_BOOKS_PER_ROOM = 3;
const MAX_ROOMS_PER_ACCOUNT = 9;

type DownloadableBook = Pick<CloudBook, "id" | "room_id" | "title" | "object_key">;
type DeletableBook = Pick<CloudBook, "id" | "room_id" | "object_key" | "uploaded_by">;
type StoredRoomBook = Pick<CloudBook, "id" | "object_key">;

export interface CloudRoom {
  id: string;
  room_code: string;
  name: string;
  created_by: string;
  created_at: string;
}

export interface CloudBook {
  id: string;
  room_id: string;
  title: string;
  object_key: string;
  file_size_bytes: number;
  uploaded_by?: string;
  created_at: string;
}

export interface RoomListing extends CloudRoom {
  is_owner: boolean;
  is_creator: boolean;
}

export interface RoomBookListing extends CloudBook {
  document_uri: string;
  can_remove: boolean;
  can_comment: boolean;
}

export interface LibraryBookListing extends RoomBookListing {
  room_name: string;
}

export interface SharedPageComment {
  id: number;
  book_id: string;
  page_number: number;
  anchor_text: string | null;
  content: string;
  created_by: string;
  created_at: string;
  updated_at: string;
  deleted_at: string | null;
}

export interface SharedStroke {
  id: string;
  book_id: string;
  page_number: number;
  points: string;
  stroke_color: number;
  stroke_width_ratio: number;
  stroke_type: "pen" | "highlighter";
  created_by: string;
  created_at: string;
  undone_at: string | null;
}

export interface UserProfileListing {
  id: string;
  username: string;
  display_name: string;
}

export interface RoomMemberListing extends UserProfileListing {
  role: "owner" | "member";
  joined_at: string;
  is_creator: boolean;
}

export interface RoomInvitationListing {
  id: string;
  room_id: string;
  room_name: string;
  inviter_id: string;
  inviter_username: string;
  invitee_id: string | null;
  invitee_username: string | null;
  request_type: "username_invite" | "code_request";
  status: "pending" | "accepted" | "declined" | "cancelled";
  created_at: string;
}

export interface CloudMetadataProvider {
  listRooms(
    userId: string,
    cursor: CreatedCursor | null,
    limit: number,
  ): Promise<CursorPage<RoomListing>>;
  createRoom(name: string, userId: string, code: string): Promise<RoomListing>;
  joinRoom(code: string, userId: string): Promise<{
    room_id: string;
    invitation_id: string;
    room_name: string;
  }>;
  getProfile(userId: string): Promise<UserProfileListing | null>;
  getProfiles(userIds: string[]): Promise<UserProfileListing[]>;
  updateUsername(userId: string, username: string): Promise<void>;
  createRoomInvitation(roomId: string, inviterId: string, username: string): Promise<void>;
  listPendingInvitations(userId: string): Promise<{
    incoming: RoomInvitationListing[];
    join_requests: RoomInvitationListing[];
  }>;
  getInvitation(invitationId: string): Promise<RoomInvitationListing | null>;
  respondToInvitation(
    invitationId: string,
    userId: string,
    status: "accepted" | "declined",
  ): Promise<void>;
  getRoomMembershipRole(roomId: string, userId: string): Promise<"owner" | "member" | null>;
  listRoomMembers(roomId: string): Promise<RoomMemberListing[]>;
  updateRoomMemberRole(roomId: string, userId: string, role: "owner" | "member"): Promise<void>;
  removeRoomMember(roomId: string, userId: string): Promise<void>;
  isMember(roomId: string, userId: string): Promise<boolean>;
  getRoomBooks(
    roomId: string,
    userId: string,
    cursor: CreatedCursor | null,
    limit: number,
  ): Promise<CursorPage<RoomBookListing>>;
  listBooks(
    userId: string,
    cursor: CreatedCursor | null,
    limit: number,
  ): Promise<CursorPage<LibraryBookListing>>;
  reserveUpload(input: {
    roomId: string;
    userId: string;
    objectKey: string;
    title: string;
    expectedBytes: number;
  }): Promise<string>;
  completeUpload(reservationId: string, actualBytes: number): Promise<CloudBook | null>;
  cancelUpload(reservationId: string): Promise<void>;
  getBookForDownload(bookId: string): Promise<DownloadableBook | null>;
  getBookForDeletion(bookId: string): Promise<DeletableBook | null>;
  deleteBookRecord(bookId: string): Promise<void>;
  getOwnerRoom(roomId: string): Promise<CloudRoom | null>;
  renameRoom(roomId: string, name: string): Promise<CloudRoom | null>;
  getRoomBooksForDeletion(roomId: string): Promise<StoredRoomBook[]>;
  deleteRoomBookRecords(roomId: string): Promise<void>;
  deleteRoomRecord(roomId: string): Promise<void>;
  getBookRoomId(bookId: string): Promise<string | null>;
  listSharedPageComments(bookId: string, pageNumber: number): Promise<SharedPageComment[]>;
  createSharedPageComment(input: {
    bookId: string;
    pageNumber: number;
    anchorText: string | null;
    content: string;
    userId: string;
  }): Promise<SharedPageComment | null>;
  getSharedPageComment(commentId: number): Promise<SharedPageComment | null>;
  updateSharedPageComment(commentId: number, content: string): Promise<boolean>;
  deleteSharedPageComment(commentId: number): Promise<boolean>;
  listSharedStrokes(bookId: string, pageNumber: number): Promise<SharedStroke[]>;
  createSharedStroke(input: {
    id: string;
    bookId: string;
    pageNumber: number;
    points: string;
    strokeColor: number;
    strokeWidthRatio: number;
    strokeType: "pen" | "highlighter";
    userId: string;
  }): Promise<SharedStroke | null>;
  getSharedStroke(strokeId: string): Promise<SharedStroke | null>;
  updateSharedStrokeUndo(
    strokeId: string,
    undoneAt: string | null,
  ): Promise<boolean>;
  deleteSharedStrokes(bookId: string, strokeIds: string[]): Promise<void>;
}

export interface CursorPage<T> {
  items: T[];
  next_cursor: string | null;
}

export interface CreatedCursor {
  created_at: string;
  id: string;
}

interface SupabaseMetadataEnv {
  SUPABASE_URL: string;
  SUPABASE_SECRET_KEY: string;
}

export class SupabaseMetadataProvider implements CloudMetadataProvider {
  constructor(private readonly env: SupabaseMetadataEnv) {}

  async listRooms(
    userId: string,
    cursor: CreatedCursor | null,
    limit: number,
  ): Promise<CursorPage<RoomListing>> {
    const memberships = await this.requestAllPages<{ room_id: string; role: "owner" | "member" }>(
      `room_members?user_id=eq.${userId}&select=room_id,role&order=room_id.asc`,
    );
    if (memberships.length === 0) return { items: [], next_cursor: null };

    const rooms = await this.requestBatchedPage<CloudRoom>(
      "reading_rooms",
      memberships.map(({ room_id }) => room_id),
      "select=id,room_code,name,created_by,created_at&order=created_at.desc,id.desc",
      cursor,
      limit + 1,
    );
    const roles = new Map(memberships.map(({ room_id, role }) => [room_id, role]));
    const items = rooms.map((room) => ({
      ...room,
      is_owner: roles.get(room.id) === "owner",
      is_creator: room.created_by === userId,
    }));
    return this.cursorPage(items, limit);
  }

  async createRoom(name: string, userId: string, code: string): Promise<RoomListing> {
    const rows = await this.request<CloudRoom[]>(
      "reading_rooms",
      {
        method: "POST",
        headers: { Prefer: "return=representation" },
        body: JSON.stringify({ name, created_by: userId, room_code: code }),
      },
    );
    const room = rows[0];
    if (!room) throw new Error("The room could not be created.");
    return { ...room, is_owner: true, is_creator: true };
  }

  async joinRoom(
    code: string,
    userId: string,
  ): Promise<{ room_id: string; invitation_id: string; room_name: string }> {
    const rooms = await this.request<CloudRoom[]>(
      `reading_rooms?room_code=eq.${encodeURIComponent(code)}&select=id,room_code,name,created_by,created_at&limit=1`,
    );
    const room = rooms[0];
    if (!room) throw new ApiError(404, "No shared room has that code.");
    if (await this.isMember(room.id, userId)) {
      throw new ApiError(409, "You are already a member of this room.");
    }
    const pending = await this.request<{ id: string }[]>(
      `room_invitations?room_id=eq.${room.id}&inviter_id=eq.${userId}&request_type=eq.code_request&status=eq.pending&select=id&limit=1`,
    );
    if (pending[0]) throw new ApiError(409, "Your request to join is already waiting for approval.");
    const invitations = await this.request<{ id: string }[]>(
      "room_invitations",
      {
        method: "POST",
        headers: { Prefer: "return=representation" },
        body: JSON.stringify({
          room_id: room.id,
          inviter_id: userId,
          request_type: "code_request",
        }),
      },
    );
    const invitation = invitations[0];
    if (!invitation) throw new Error("The room join request could not be created.");
    return { room_id: room.id, invitation_id: invitation.id, room_name: room.name };
  }

  async getProfile(userId: string): Promise<UserProfileListing | null> {
    const rows = await this.getProfiles([userId]);
    return rows[0] ?? null;
  }

  async getProfiles(userIds: string[]): Promise<UserProfileListing[]> {
    const uniqueIds = [...new Set(userIds)];
    if (uniqueIds.length === 0) return [];
    return this.request<UserProfileListing[]>(
      `profiles?id=in.(${uniqueIds.join(",")})&select=id,username,display_name`,
    );
  }

  async updateUsername(userId: string, username: string): Promise<void> {
    const rows = await this.request<{ id: string }[]>(
      `profiles?id=eq.${userId}`,
      {
        method: "PATCH",
        headers: { Prefer: "return=representation" },
        body: JSON.stringify({ username }),
      },
    );
    if (rows.length === 0) throw new ApiError(404, "Profile not found.");
  }

  async createRoomInvitation(
    roomId: string,
    inviterId: string,
    username: string,
  ): Promise<void> {
    const profiles = await this.request<UserProfileListing[]>(
      `profiles?username=eq.${encodeURIComponent(username)}&select=id,username,display_name&limit=1`,
    );
    const invitee = profiles[0];
    if (!invitee) throw new ApiError(404, "No user has that username.");
    if (invitee.id === inviterId) throw new ApiError(400, "You cannot invite yourself.");
    if (await this.isMember(roomId, invitee.id)) {
      throw new ApiError(409, "That user is already a room member.");
    }
    const pending = await this.request<{ id: string }[]>(
      `room_invitations?room_id=eq.${roomId}&invitee_id=eq.${invitee.id}&request_type=eq.username_invite&status=eq.pending&select=id&limit=1`,
    );
    if (pending[0]) throw new ApiError(409, "An invitation for that user is already pending.");
    await this.request("room_invitations", {
      method: "POST",
      headers: { Prefer: "return=minimal" },
      body: JSON.stringify({
        room_id: roomId,
        inviter_id: inviterId,
        invitee_id: invitee.id,
        request_type: "username_invite",
      }),
    });
  }

  async listPendingInvitations(userId: string): Promise<{
    incoming: RoomInvitationListing[];
    join_requests: RoomInvitationListing[];
  }> {
    const incoming = await this.request<RoomInvitationListing[]>(
      `room_invitations?invitee_id=eq.${userId}&request_type=eq.username_invite&status=eq.pending&select=id,room_id,inviter_id,invitee_id,request_type,status,created_at&order=created_at.desc`,
    );
    const ownerMemberships = await this.request<{ room_id: string }[]>(
      `room_members?user_id=eq.${userId}&role=eq.owner&select=room_id`,
    );
    const roomIds = ownerMemberships.map(({ room_id }) => room_id);
    const requests = roomIds.length === 0 ? [] : await this.request<RoomInvitationListing[]>(
      `room_invitations?room_id=in.(${roomIds.join(",")})&request_type=eq.code_request&status=eq.pending&select=id,room_id,inviter_id,request_type,status,created_at&order=created_at.desc`,
    );
    return {
      incoming: await this.hydrateInvitations(incoming),
      join_requests: await this.hydrateInvitations(requests),
    };
  }

  async getInvitation(invitationId: string): Promise<RoomInvitationListing | null> {
    const rows = await this.request<RoomInvitationListing[]>(
      `room_invitations?id=eq.${invitationId}&select=id,room_id,inviter_id,invitee_id,request_type,status,created_at&limit=1`,
    );
    return rows[0] ? (await this.hydrateInvitations(rows))[0] : null;
  }

  async respondToInvitation(
    invitationId: string,
    userId: string,
    status: "accepted" | "declined",
  ): Promise<void> {
    await this.request("rpc/respond_room_invitation", {
      method: "POST",
      body: JSON.stringify({
        p_invitation_id: invitationId,
        p_user_id: userId,
        p_action: status,
      }),
    });
  }

  async getRoomMembershipRole(
    roomId: string,
    userId: string,
  ): Promise<"owner" | "member" | null> {
    const rows = await this.request<{ role: "owner" | "member" }[]>(
      `room_members?room_id=eq.${roomId}&user_id=eq.${userId}&select=role&limit=1`,
    );
    return rows[0]?.role ?? null;
  }

  async listRoomMembers(roomId: string): Promise<RoomMemberListing[]> {
    const [roomRows, memberships] = await Promise.all([
      this.request<Pick<CloudRoom, "created_by">[]>(
        `reading_rooms?id=eq.${roomId}&select=created_by&limit=1`,
      ),
      this.request<{ user_id: string; role: "owner" | "member"; joined_at: string }[]>(
        `room_members?room_id=eq.${roomId}&select=user_id,role,joined_at&order=joined_at.asc`,
      ),
    ]);
    const creatorId = roomRows[0]?.created_by;
    const profiles = await Promise.all(memberships.map(({ user_id }) => this.getProfile(user_id)));
    return memberships.flatMap((membership, index) => {
      const profile = profiles[index];
      return profile ? [{
        ...profile,
        role: membership.role,
        joined_at: membership.joined_at,
        is_creator: membership.user_id === creatorId,
      }] : [];
    });
  }

  async updateRoomMemberRole(
    roomId: string,
    userId: string,
    role: "owner" | "member",
  ): Promise<void> {
    const rows = await this.request<{ user_id: string }[]>(
      `room_members?room_id=eq.${roomId}&user_id=eq.${userId}`,
      {
        method: "PATCH",
        headers: { Prefer: "return=representation" },
        body: JSON.stringify({ role }),
      },
    );
    if (rows.length === 0) throw new ApiError(404, "Room member not found.");
  }

  async removeRoomMember(roomId: string, userId: string): Promise<void> {
    await this.request(`room_members?room_id=eq.${roomId}&user_id=eq.${userId}`, {
      method: "DELETE",
    });
  }

  private async hydrateInvitations(
    invitations: RoomInvitationListing[],
  ): Promise<RoomInvitationListing[]> {
    return Promise.all(invitations.map(async (invitation) => {
      const [rooms, inviter, invitee] = await Promise.all([
        this.request<Pick<CloudRoom, "name">[]>(
          `reading_rooms?id=eq.${invitation.room_id}&select=name&limit=1`,
        ),
        this.getProfile(invitation.inviter_id),
        invitation.invitee_id ? this.getProfile(invitation.invitee_id) : Promise.resolve(null),
      ]);
      return {
        ...invitation,
        room_name: rooms[0]?.name ?? "",
        inviter_username: inviter?.username ?? "unknown",
        invitee_username: invitee?.username ?? null,
      };
    }));
  }

  async isMember(roomId: string, userId: string): Promise<boolean> {
    const members = await this.request<{ room_id: string }[]>(
      `room_members?room_id=eq.${roomId}&user_id=eq.${userId}&select=room_id&limit=1`,
    );
    return members.length > 0;
  }

  async getRoomBooks(
    roomId: string,
    userId: string,
    cursor: CreatedCursor | null,
    limit: number,
  ): Promise<CursorPage<RoomBookListing>> {
    const role = await this.getRoomMembershipRole(roomId, userId);
    const isOwner = role === "owner";
    const books = await this.requestCursorPage<CloudBook>(
      `room_books?room_id=eq.${roomId}&select=id,room_id,title,object_key,file_size_bytes,uploaded_by,created_at&order=created_at.desc,id.desc`,
      cursor,
      limit + 1,
    );
    const items = books.map((book) => ({
      ...book,
      document_uri: `shared://${book.id}`,
      can_remove: isOwner,
      can_comment: isOwner,
    }));
    return this.cursorPage(items, limit);
  }

  async listBooks(
    userId: string,
    cursor: CreatedCursor | null,
    limit: number,
  ): Promise<CursorPage<LibraryBookListing>> {
    const memberships = await this.requestAllPages<{ room_id: string; role: "owner" | "member" }>(
      `room_members?user_id=eq.${userId}&select=room_id,role&order=room_id.asc`,
    );
    if (memberships.length === 0) return { items: [], next_cursor: null };

    const roomIds = memberships.map(({ room_id }) => room_id);
    const books = await this.requestBatchedPage<CloudBook>(
      "room_books",
      roomIds,
      "select=id,room_id,title,object_key,file_size_bytes,uploaded_by,created_at&order=created_at.desc,id.desc",
      cursor,
      limit + 1,
      "room_id",
    );
    const bookPage = this.cursorPage(books, limit);
    const pageRoomIds = [...new Set(bookPage.items.map(({ room_id }) => room_id))];
    const rooms = await this.requestBatchedPrefix<Pick<CloudRoom, "id" | "name" | "created_by">>(
      "reading_rooms",
      pageRoomIds,
      "select=id,name,created_by",
      pageRoomIds.length,
    );
    const ownerRooms = new Set(
      memberships.filter(({ role }) => role === "owner").map(({ room_id }) => room_id),
    );
    const roomsById = new Map(rooms.map((room) => [
      room.id,
      { ...room, isOwner: ownerRooms.has(room.id) },
    ]));
    const items = bookPage.items.map((book) => {
      const room = roomsById.get(book.room_id);
      return {
        ...book,
        room_name: room?.name ?? "",
        can_remove: room?.isOwner === true,
        can_comment: room?.isOwner === true,
        document_uri: `shared://${book.id}`,
      };
    });
    return { ...bookPage, items };
  }

  reserveUpload(input: {
    roomId: string;
    userId: string;
    objectKey: string;
    title: string;
    expectedBytes: number;
  }): Promise<string> {
    return this.request<string>(
      "rpc/reserve_r2_upload",
      {
        method: "POST",
        body: JSON.stringify({
          p_room_id: input.roomId,
          p_user_id: input.userId,
          p_object_key: input.objectKey,
          p_title: input.title,
          p_expected_bytes: input.expectedBytes,
        }),
      },
    );
  }

  async completeUpload(reservationId: string, actualBytes: number): Promise<CloudBook | null> {
    const result = await this.request<CloudBook | CloudBook[]>(
      "rpc/complete_r2_upload",
      {
        method: "POST",
        body: JSON.stringify({
          p_reservation_id: reservationId,
          p_actual_bytes: actualBytes,
        }),
      },
    );
    return Array.isArray(result) ? result[0] ?? null : result;
  }

  async cancelUpload(reservationId: string): Promise<void> {
    await this.request("rpc/cancel_r2_upload", {
      method: "POST",
      body: JSON.stringify({ p_reservation_id: reservationId }),
    });
  }

  async getBookForDownload(
    bookId: string,
  ): Promise<DownloadableBook | null> {
    const rows = await this.request<DownloadableBook[]>(
      `room_books?id=eq.${bookId}&select=id,room_id,title,object_key&limit=1`,
    );
    return rows[0] ?? null;
  }

  async getBookForDeletion(
    bookId: string,
  ): Promise<DeletableBook | null> {
    const rows = await this.request<DeletableBook[]>(
      `room_books?id=eq.${bookId}&select=id,room_id,object_key,uploaded_by&limit=1`,
    );
    return rows[0] ?? null;
  }

  async deleteBookRecord(bookId: string): Promise<void> {
    await this.request("rpc/delete_r2_book", {
      method: "POST",
      body: JSON.stringify({ p_book_id: bookId }),
    });
  }

  async getOwnerRoom(roomId: string): Promise<CloudRoom | null> {
    const rooms = await this.request<CloudRoom[]>(
      `reading_rooms?id=eq.${roomId}&select=id,room_code,name,created_by,created_at&limit=1`,
    );
    return rooms[0] ?? null;
  }

  async renameRoom(roomId: string, name: string): Promise<CloudRoom | null> {
    const rows = await this.request<CloudRoom[]>(
      `reading_rooms?id=eq.${roomId}`,
      {
        method: "PATCH",
        headers: { Prefer: "return=representation" },
        body: JSON.stringify({ name }),
      },
    );
    return rows[0] ?? null;
  }

  getRoomBooksForDeletion(roomId: string): Promise<StoredRoomBook[]> {
    return this.request(
      `room_books?room_id=eq.${roomId}&select=id,object_key`,
    );
  }

  async deleteRoomBookRecords(roomId: string): Promise<void> {
    await this.request("rpc/delete_r2_room_books", {
      method: "POST",
      body: JSON.stringify({ p_room_id: roomId }),
    });
  }

  async deleteRoomRecord(roomId: string): Promise<void> {
    await this.request(`reading_rooms?id=eq.${roomId}`, { method: "DELETE" });
  }

  async getBookRoomId(bookId: string): Promise<string | null> {
    const books = await this.request<{ room_id: string }[]>(
      `room_books?id=eq.${bookId}&select=room_id&limit=1`,
    );
    return books[0]?.room_id ?? null;
  }

  listSharedPageComments(
    bookId: string,
    pageNumber: number,
  ): Promise<SharedPageComment[]> {
    return this.request(
      `shared_page_comments?book_id=eq.${bookId}&page_number=eq.${pageNumber}` +
        "&deleted_at=is.null&select=id,book_id,page_number,anchor_text,content,created_by,created_at,updated_at,deleted_at&order=created_at.asc",
    );
  }

  async createSharedPageComment(input: {
    bookId: string;
    pageNumber: number;
    anchorText: string | null;
    content: string;
    userId: string;
  }): Promise<SharedPageComment | null> {
    const rows = await this.request<SharedPageComment[]>(
      "shared_page_comments",
      {
        method: "POST",
        headers: { Prefer: "return=representation" },
        body: JSON.stringify({
          book_id: input.bookId,
          page_number: input.pageNumber,
          anchor_text: input.anchorText,
          content: input.content,
          created_by: input.userId,
        }),
      },
    );
    return rows[0] ?? null;
  }

  async getSharedPageComment(commentId: number): Promise<SharedPageComment | null> {
    const rows = await this.request<SharedPageComment[]>(
      `shared_page_comments?id=eq.${commentId}&select=id,book_id,page_number,anchor_text,content,created_by,created_at,updated_at,deleted_at&limit=1`,
    );
    return rows[0] ?? null;
  }

  async updateSharedPageComment(
    commentId: number,
    content: string,
  ): Promise<boolean> {
    const rows = await this.request<{ id: number }[]>(
      `shared_page_comments?id=eq.${commentId}&deleted_at=is.null&select=id`,
      {
        method: "PATCH",
        headers: { Prefer: "return=representation" },
        body: JSON.stringify({ content, updated_at: new Date().toISOString() }),
      },
    );
    return rows.length > 0;
  }

  async deleteSharedPageComment(commentId: number): Promise<boolean> {
    const rows = await this.request<{ id: number }[]>(
      `shared_page_comments?id=eq.${commentId}&deleted_at=is.null&select=id`,
      {
        method: "PATCH",
        headers: { Prefer: "return=representation" },
        body: JSON.stringify({
          deleted_at: new Date().toISOString(),
          updated_at: new Date().toISOString(),
        }),
      },
    );
    return rows.length > 0;
  }

  listSharedStrokes(bookId: string, pageNumber: number): Promise<SharedStroke[]> {
    return this.request(
      `shared_highlights?book_id=eq.${bookId}&page_number=eq.${pageNumber}` +
        "&select=id,book_id,page_number,points,stroke_color,stroke_width_ratio,stroke_type,created_by,created_at,undone_at&order=created_at.asc",
    );
  }

  async createSharedStroke(input: {
    id: string;
    bookId: string;
    pageNumber: number;
    points: string;
    strokeColor: number;
    strokeWidthRatio: number;
    strokeType: "pen" | "highlighter";
    userId: string;
  }): Promise<SharedStroke | null> {
    const rows = await this.request<SharedStroke[]>(
      "shared_highlights",
      {
        method: "POST",
        headers: { Prefer: "return=representation" },
        body: JSON.stringify({
          id: input.id,
          book_id: input.bookId,
          page_number: input.pageNumber,
          points: input.points,
          stroke_color: input.strokeColor,
          stroke_width_ratio: input.strokeWidthRatio,
          stroke_type: input.strokeType,
          created_by: input.userId,
        }),
      },
    );
    return rows[0] ?? null;
  }

  async getSharedStroke(strokeId: string): Promise<SharedStroke | null> {
    const rows = await this.request<SharedStroke[]>(
      `shared_highlights?id=eq.${strokeId}&select=id,book_id,page_number,points,stroke_color,stroke_width_ratio,stroke_type,created_by,created_at,undone_at&limit=1`,
    );
    return rows[0] ?? null;
  }

  async updateSharedStrokeUndo(
    strokeId: string,
    undoneAt: string | null,
  ): Promise<boolean> {
    const rows = await this.request<{ id: string }[]>(
      `shared_highlights?id=eq.${strokeId}&select=id`,
      {
        method: "PATCH",
        headers: { Prefer: "return=representation" },
        body: JSON.stringify({ undone_at: undoneAt }),
      },
    );
    return rows.length > 0;
  }

  async deleteSharedStrokes(
    bookId: string,
    strokeIds: string[],
  ): Promise<void> {
    if (strokeIds.length === 0) return;
    const ids = strokeIds.join(",");
    await this.request(
      `shared_highlights?book_id=eq.${bookId}&id=in.(${ids})`,
      { method: "DELETE" },
    );
  }

  private async request<T = unknown>(path: string, init: RequestInit = {}): Promise<T> {
    const baseUrl = this.env.SUPABASE_URL.replace(/\/$/, "");
    const response = await fetch(`${baseUrl}/rest/v1/${path}`, {
      ...init,
      headers: {
        apikey: this.env.SUPABASE_SECRET_KEY,
        "Content-Type": "application/json",
        ...init.headers,
      },
    });
    if (!response.ok) {
      const message = (await response.text()).slice(0, 500);
      const normalizedMessage = message.toLowerCase();
      const missingRoomAccessSchema =
        (
          normalizedMessage.includes("room_invitations") &&
          /(pgrst205|schema cache|does not exist|could not find)/.test(normalizedMessage)
        ) ||
        (
          normalizedMessage.includes("profiles") &&
          normalizedMessage.includes("username") &&
          /(42703|schema cache|does not exist|could not find)/.test(normalizedMessage)
        );
      if (missingRoomAccessSchema) {
        throw new ApiError(
          503,
          "Room invitations are not configured yet. Apply database migration V5, then redeploy the Worker.",
        );
      }
      if (message.includes("Shared PDF storage is full")) {
        throw new ApiError(507, "Shared PDF storage is full.");
      }
      if (message.includes("Room limit reached")) {
        throw new ApiError(
          409,
          `You can create up to ${MAX_ROOMS_PER_ACCOUNT} rooms with this account. Delete a room before you create another.`,
        );
      }
      if (message.includes("Room PDF limit reached")) {
        throw new ApiError(
          409,
          `This room already has the maximum of ${MAX_BOOKS_PER_ROOM} PDFs. Remove one before adding another.`,
        );
      }
      if (message.includes("Invalid file size")) {
        throw new ApiError(413, "The selected PDF size is invalid.");
      }
      if (message.includes("Room membership required")) {
        throw new ApiError(403, "You are not a member of this room.");
      }
      if (message.includes("Invitation is no longer pending")) {
        throw new ApiError(409, "This invitation is no longer pending.");
      }
      if (message.includes("Only the invited user can respond")) {
        throw new ApiError(403, "Only the invited user can respond.");
      }
      if (message.includes("Only room owners can approve join requests")) {
        throw new ApiError(403, "Only room owners can approve join requests.");
      }
      if (message.includes("duplicate key value violates unique constraint") &&
          message.includes("profiles_username_lower_unique")) {
        throw new ApiError(409, "That username is already taken.");
      }
      if (
        message.includes("duplicate key value violates unique constraint") &&
        message.includes("room_invitations_pending_username_unique")
      ) {
        throw new ApiError(409, "An invitation for that user is already pending.");
      }
      throw new Error(`Supabase request failed (${response.status}): ${message}`);
    }
    if (response.status === 204) return undefined as T;
    const responseText = await response.text();
    return responseText ? (JSON.parse(responseText) as T) : (undefined as T);
  }

  private async requestAllPages<T>(path: string): Promise<T[]> {
    const pageSize = 500;
    const rows: T[] = [];
    for (let offset = 0; ; offset += pageSize) {
      const page = await this.requestRange<T>(path, offset, pageSize);
      rows.push(...page);
      if (page.length < pageSize) return rows;
    }
  }

  private async requestPrefix<T>(path: string, count: number): Promise<T[]> {
    const pageSize = 500;
    const rows: T[] = [];
    for (let offset = 0; offset < count; offset += pageSize) {
      const page = await this.requestRange<T>(path, offset, Math.min(pageSize, count - offset));
      rows.push(...page);
      if (page.length < Math.min(pageSize, count - offset)) return rows;
    }
    return rows;
  }

  private async requestBatchedPrefix<T>(
    table: string,
    ids: string[],
    selection: string,
    count: number,
    filterColumn = "id",
  ): Promise<T[]> {
    const batches: string[][] = [];
    for (let index = 0; index < ids.length; index += 100) {
      batches.push(ids.slice(index, index + 100));
    }
    const rows = await Promise.all(batches.map((batch) =>
      this.requestPrefix<T>(
        `${table}?${filterColumn}=in.(${batch.join(",")})&${selection}`,
        count,
      )
    ));
    return rows.flat();
  }

  private requestCursorPage<T>(
    path: string,
    cursor: CreatedCursor | null,
    limit: number,
  ): Promise<T[]> {
    return this.requestRange<T>(`${path}${this.cursorQuery(cursor)}`, 0, limit);
  }

  private async requestBatchedPage<T>(
    table: string,
    ids: string[],
    selection: string,
    cursor: CreatedCursor | null,
    limit: number,
    filterColumn = "id",
  ): Promise<T[]> {
    const batches: string[][] = [];
    for (let index = 0; index < ids.length; index += 100) {
      batches.push(ids.slice(index, index + 100));
    }
    const cursorQuery = this.cursorQuery(cursor);
    const rows = await Promise.all(batches.map((batch) =>
      this.requestRange<T>(
        `${table}?${filterColumn}=in.(${batch.join(",")})&${selection}${cursorQuery}`,
        0,
        limit,
      )
    ));
    return rows.flat();
  }

  private cursorQuery(cursor: CreatedCursor | null): string {
    if (!cursor) return "";
    const query = new URLSearchParams({
      or: `(created_at.lt.${cursor.created_at},and(created_at.eq.${cursor.created_at},id.lt.${cursor.id}))`,
    });
    return `&${query.toString()}`;
  }

  private requestRange<T>(path: string, offset: number, limit: number): Promise<T[]> {
    return this.request<T[]>(path, {
      headers: {
        Range: `${offset}-${offset + limit - 1}`,
        "Range-Unit": "items",
      },
    });
  }

  private cursorPage<T extends CreatedCursor>(items: T[], limit: number): CursorPage<T> {
    items.sort(compareNewestFirst);
    const pageItems = items.slice(0, limit);
    return {
      items: pageItems,
      next_cursor: items.length > limit ? encodeCursor(pageItems.at(-1) ?? null) : null,
    };
  }
}

function compareNewestFirst(
  a: { created_at: string; id: string },
  b: { created_at: string; id: string },
): number {
  return b.created_at.localeCompare(a.created_at) || b.id.localeCompare(a.id);
}

function encodeCursor(cursor: CreatedCursor | null): string | null {
  if (!cursor) return null;
  return btoa(JSON.stringify(cursor))
    .replace(/\+/g, "-")
    .replace(/\//g, "_")
    .replace(/=+$/, "");
}

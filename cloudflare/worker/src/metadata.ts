import { ApiError } from "./errors";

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
}

export interface RoomBookListing extends CloudBook {
  document_uri: string;
  can_remove: boolean;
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

export interface CloudMetadataProvider {
  listRooms(userId: string): Promise<RoomListing[]>;
  createRoom(name: string, userId: string, code: string): Promise<RoomListing>;
  joinRoom(code: string, userId: string): Promise<RoomListing>;
  isMember(roomId: string, userId: string): Promise<boolean>;
  getRoomBooks(roomId: string, userId: string): Promise<RoomBookListing[]>;
  listBooks(userId: string): Promise<LibraryBookListing[]>;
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
  updateSharedPageComment(commentId: number, userId: string, content: string): Promise<boolean>;
  deleteSharedPageComment(commentId: number, userId: string): Promise<boolean>;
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
    userId: string,
    undoneAt: string | null,
  ): Promise<boolean>;
  deleteSharedStrokes(bookId: string, strokeIds: string[], userId: string): Promise<void>;
}

interface SupabaseMetadataEnv {
  SUPABASE_URL: string;
  SUPABASE_SECRET_KEY: string;
}

export class SupabaseMetadataProvider implements CloudMetadataProvider {
  constructor(private readonly env: SupabaseMetadataEnv) {}

  async listRooms(userId: string): Promise<RoomListing[]> {
    const memberships = await this.request<{ room_id: string }[]>(
      `room_members?user_id=eq.${userId}&select=room_id`,
    );
    if (memberships.length === 0) return [];

    const roomIds = memberships.map(({ room_id }) => room_id).join(",");
    const rooms = await this.request<CloudRoom[]>(
      `reading_rooms?id=in.(${roomIds})&select=id,room_code,name,created_by,created_at&order=created_at.desc`,
    );
    return rooms.map((room) => ({ ...room, is_owner: room.created_by === userId }));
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
    return { ...room, is_owner: true };
  }

  async joinRoom(code: string, userId: string): Promise<RoomListing> {
    const rooms = await this.request<CloudRoom[]>(
      `reading_rooms?room_code=eq.${encodeURIComponent(code)}&select=id,room_code,name,created_by,created_at&limit=1`,
    );
    const room = rooms[0];
    if (!room) throw new ApiError(404, "No shared room has that code.");

    await this.request(
      "room_members?on_conflict=room_id,user_id",
      {
        method: "POST",
        headers: { Prefer: "resolution=ignore-duplicates,return=minimal" },
        body: JSON.stringify({ room_id: room.id, user_id: userId, role: "member" }),
      },
    );
    return { ...room, is_owner: room.created_by === userId };
  }

  async isMember(roomId: string, userId: string): Promise<boolean> {
    const members = await this.request<{ room_id: string }[]>(
      `room_members?room_id=eq.${roomId}&user_id=eq.${userId}&select=room_id&limit=1`,
    );
    return members.length > 0;
  }

  async getRoomBooks(roomId: string, userId: string): Promise<RoomBookListing[]> {
    const rooms = await this.request<Pick<CloudRoom, "created_by">[]>(
      `reading_rooms?id=eq.${roomId}&select=id,created_by&limit=1`,
    );
    const isOwner = rooms[0]?.created_by === userId;
    const books = await this.request<CloudBook[]>(
      `room_books?room_id=eq.${roomId}&select=id,room_id,title,object_key,file_size_bytes,uploaded_by,created_at&order=created_at.desc`,
    );
    return books.map((book) => ({
      ...book,
      document_uri: `shared://${book.id}`,
      can_remove: isOwner || book.uploaded_by === userId,
    }));
  }

  async listBooks(userId: string): Promise<LibraryBookListing[]> {
    const memberships = await this.request<{ room_id: string }[]>(
      `room_members?user_id=eq.${userId}&select=room_id`,
    );
    if (memberships.length === 0) return [];

    const roomIds = memberships.map(({ room_id }) => room_id).join(",");
    const [rooms, books] = await Promise.all([
      this.request<Pick<CloudRoom, "id" | "name" | "created_by">[]>(
        `reading_rooms?id=in.(${roomIds})&select=id,name,created_by`,
      ),
      this.request<CloudBook[]>(
        `room_books?room_id=in.(${roomIds})&select=id,room_id,title,object_key,file_size_bytes,uploaded_by,created_at&order=created_at.desc`,
      ),
    ]);
    const roomsById = new Map(rooms.map((room) => [room.id, room]));
    return books.map((book) => {
      const room = roomsById.get(book.room_id);
      return {
        ...book,
        room_name: room?.name ?? "",
        can_remove: room?.created_by === userId || book.uploaded_by === userId,
        document_uri: `shared://${book.id}`,
      };
    });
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
    userId: string,
    content: string,
  ): Promise<boolean> {
    const rows = await this.request<{ id: number }[]>(
      `shared_page_comments?id=eq.${commentId}&created_by=eq.${userId}&deleted_at=is.null&select=id`,
      {
        method: "PATCH",
        headers: { Prefer: "return=representation" },
        body: JSON.stringify({ content, updated_at: new Date().toISOString() }),
      },
    );
    return rows.length > 0;
  }

  async deleteSharedPageComment(commentId: number, userId: string): Promise<boolean> {
    const rows = await this.request<{ id: number }[]>(
      `shared_page_comments?id=eq.${commentId}&created_by=eq.${userId}&deleted_at=is.null&select=id`,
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
    userId: string,
    undoneAt: string | null,
  ): Promise<boolean> {
    const rows = await this.request<{ id: string }[]>(
      `shared_highlights?id=eq.${strokeId}&created_by=eq.${userId}&select=id`,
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
    userId: string,
  ): Promise<void> {
    if (strokeIds.length === 0) return;
    const ids = strokeIds.join(",");
    await this.request(
      `shared_highlights?book_id=eq.${bookId}&created_by=eq.${userId}&id=in.(${ids})`,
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
}

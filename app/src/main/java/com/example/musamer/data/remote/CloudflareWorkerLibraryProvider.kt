package com.example.musamer.data.remote

import android.content.Context
import android.net.Uri
import com.example.musamer.domain.model.BookWithProgress
import com.example.musamer.domain.model.FreehandStroke
import com.example.musamer.domain.model.PageComment
import com.example.musamer.domain.model.ReadingBook
import com.example.musamer.domain.model.ReadingRoom
import com.example.musamer.domain.model.RoomCodeJoinResult
import com.example.musamer.domain.model.PendingRoomInvitations
import com.example.musamer.domain.model.RoomInvitation
import com.example.musamer.domain.model.RoomMember
import com.example.musamer.domain.model.RoomPermissions
import com.example.musamer.domain.repository.CloudLibraryProvider
import com.example.musamer.domain.repository.SharedRoomAnnotationsRepository
import com.example.musamer.domain.repository.SharedStrokeType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.OffsetDateTime
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal fun parseCloudTimestamp(value: String): Long =
    OffsetDateTime.parse(value).toInstant().toEpochMilli()

/**
 * Android adapter for the Supabase-authenticated Cloudflare Worker API.
 * UI/domain code depends only on [CloudLibraryProvider], not on the Worker protocol.
 */
class CloudflareWorkerLibraryProvider(
    context: Context,
    workerUrl: String,
    private val accessToken: suspend () -> String?,
    private val refreshAccessToken: suspend () -> Unit = {}
) : CloudLibraryProvider, SharedRoomAnnotationsRepository {
    private val appContext = context.applicationContext
    private val baseUrl = workerUrl.trim().trimEnd('/')
    private val rooms = MutableStateFlow<List<ReadingRoom>>(emptyList())
    private val booksByRoom = ConcurrentHashMap<String, MutableStateFlow<List<ReadingBook>>>()
    private val allBooks = MutableStateFlow<List<BookWithProgress>>(emptyList())
    private val commentsByPage = ConcurrentHashMap<PageKey, MutableStateFlow<List<PageComment>>>()
    private val sharedStrokesByPage =
        ConcurrentHashMap<PageKey, MutableStateFlow<List<FreehandStroke>>>()
    private val pendingStrokeIds = ConcurrentHashMap.newKeySet<String>()

    override val sharedAnnotations: SharedRoomAnnotationsRepository
        get() = this

    override fun observeRooms(): Flow<List<ReadingRoom>> = rooms.asStateFlow()

    /** Loads the room list only. PDF lists load when a screen needs them. */
    override suspend fun refresh() {
        val currentRooms = fetchRooms()
        rooms.value = currentRooms
        dropBooksOfMissingRooms(currentRooms)
    }

    override suspend fun refreshRoomBooks(roomId: String) {
        booksState(roomId).value = fetchRoomBooks(roomId)
    }

    override suspend fun refreshLibrary() {
        allBooks.value = fetchAllBooks()
    }

    private fun dropBooksOfMissingRooms(currentRooms: List<ReadingRoom>) {
        val currentRoomIds = currentRooms.mapTo(mutableSetOf(), ReadingRoom::id)
        booksByRoom.keys.toList().filterNot(currentRoomIds::contains).forEach(booksByRoom::remove)
    }

    override suspend fun createRoom(name: String): ReadingRoom {
        val room = toRoom(requestObject("POST", "/v1/rooms", JSONObject().put("name", name.trim())))
        rooms.update { current -> listOf(room) + current.filterNot { it.id == room.id } }
        return room
    }

    override suspend fun joinRoomByCode(code: String): RoomCodeJoinResult {
        val response = requestObject(
                "POST",
                "/v1/rooms/join",
                JSONObject().put("code", code.trim().uppercase())
            )
        return RoomCodeJoinResult.ApprovalRequested(response.getString("room_name"))
    }

    override suspend fun renameRoom(roomId: String, newName: String) {
        val updated = toRoom(
            requestObject(
                "PATCH",
                "/v1/rooms/${roomId.remoteId()}",
                JSONObject().put("name", newName.trim())
            )
        )
        rooms.update { current -> current.map { if (it.id == roomId) updated else it } }
    }

    override suspend fun deleteRoom(roomId: String) {
        val result = requestObject("DELETE", "/v1/rooms/${roomId.remoteId()}")
        val deletedBookIds = result.optJSONArray("book_ids")
            ?.let { array -> List(array.length()) { index -> array.getString(index) } }
            .orEmpty()
        val sharedBookIds = deletedBookIds.map { "${CombinedRoomRepository.SHARED_ID_PREFIX}$it" }
        sharedBookIds.forEach(::deleteCachedPdf)
        rooms.update { current -> current.filterNot { it.id == roomId } }
        booksByRoom.remove(roomId)
        allBooks.update { current ->
            current.filterNot { it.bookId in sharedBookIds }
        }
    }

    override suspend fun deleteAccount() {
        val cachedBookIds = allBooks.value.map { it.bookId }
        requestObject("DELETE", "/v1/account")
        // The server deleted the account, so drop the local copies of its data.
        cachedBookIds.forEach(::deleteCachedPdf)
        rooms.value = emptyList()
        booksByRoom.clear()
        allBooks.value = emptyList()
        commentsByPage.clear()
        sharedStrokesByPage.clear()
        pendingStrokeIds.clear()
    }

    override fun observeBooks(roomId: String): Flow<List<ReadingBook>> =
        booksState(roomId).asStateFlow()

    override suspend fun addBook(
        roomId: String,
        title: String,
        documentUri: String,
        onProgress: (Float) -> Unit
    ): ReadingBook = withContext(Dispatchers.IO) {
        val stagedPdf = stagePdf(documentUri)
        try {
            var token = requireToken()
            var attempt = 0
            while (true) {
                try {
                    return@withContext uploadStagedBook(roomId, title, stagedPdf, token, onProgress)
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    val isAuthError = error is IOException &&
                        error.message?.contains("Sign in is required", ignoreCase = true) == true
                    if (isAuthError && attempt == 0) {
                        refreshAccessToken()
                        token = requireToken()
                        attempt++
                        continue
                    }
                    throw error
                }
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        } finally {
            stagedPdf.delete()
        }
    }

    private suspend fun uploadStagedBook(
        roomId: String,
        title: String,
        stagedPdf: File,
        token: String,
        onProgress: (Float) -> Unit
    ): ReadingBook {
        val connection = openConnection(
            path = "/v1/rooms/${roomId.remoteId()}/books",
            method = "POST",
            token = token
        )
        try {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/pdf")
            connection.setRequestProperty("X-Book-Title", encodeHeader(title.trim()))
            connection.setFixedLengthStreamingMode(stagedPdf.length())
            val totalBytes = stagedPdf.length()
            var uploadedBytes = 0L
            connection.outputStream.use { output ->
                stagedPdf.inputStream().use { input ->
                    val buffer = ByteArray(8192)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        uploadedBytes += read
                        onProgress(
                            if (totalBytes > 0) uploadedBytes.toFloat() / totalBytes else 1f
                        )
                    }
                }
            }
            val book = toBook(readJsonResponse(connection), roomId)
            booksState(roomId).update { current -> listOf(book) + current.filterNot { it.id == book.id } }
            allBooks.update { current ->
                listOf(book.toProgress()) + current.filterNot { it.bookId == book.id }
            }
            return book
        } finally {
            connection.disconnect()
        }
    }

    override suspend fun removeBook(bookId: String) {
        requestObject("DELETE", "/v1/books/${bookId.remoteId()}")
        deleteCachedPdf(bookId)
        booksByRoom.values.forEach { state ->
            state.update { current -> current.filterNot { it.id == bookId } }
        }
        allBooks.update { current -> current.filterNot { it.bookId == bookId } }
    }

    override suspend fun inviteRoomUser(
        roomId: String,
        username: String,
        permissions: RoomPermissions
    ) {
        requestObject(
            "POST",
            "/v1/rooms/${roomId.remoteId()}/invitations",
            JSONObject().put("username", username.trim().lowercase()).putPermissions(permissions)
        )
    }

    override suspend fun listRoomMembers(roomId: String): List<RoomMember> =
        requestArray("GET", "/v1/rooms/${roomId.remoteId()}/members")
            .asArray()
            .map { member ->
                RoomMember(
                    userId = member.getString("id"),
                    username = member.getString("username"),
                    displayName = member.getString("display_name"),
                    role = member.getString("role"),
                    isCreator = member.optBoolean("is_creator", false),
                    permissions = permissionsOf(member)
                )
            }

    override suspend fun listPendingRoomInvitations(): PendingRoomInvitations {
        val response = requestObject("GET", "/v1/invitations")
        fun parseInvitations(key: String, usernameKey: String): List<RoomInvitation> =
            response.optJSONArray(key)?.let { array ->
                List(array.length()) { index ->
                    val invitation = array.getJSONObject(index)
                    RoomInvitation(
                        id = invitation.getString("id"),
                        roomId = "${CombinedRoomRepository.SHARED_ID_PREFIX}${invitation.getString("room_id")}",
                        roomName = invitation.optString("room_name"),
                        requestType = invitation.getString("request_type"),
                        otherUsername = invitation.optString(usernameKey, "unknown")
                    )
                }
            }.orEmpty()
        return PendingRoomInvitations(
            incoming = parseInvitations("incoming", "inviter_username"),
            joinRequests = parseInvitations("join_requests", "inviter_username")
        )
    }

    override suspend fun respondToRoomInvitation(invitationId: String, accept: Boolean) {
        requestObject(
            "PATCH",
            "/v1/invitations/$invitationId",
            JSONObject().put("action", if (accept) "accept" else "decline")
        )
    }

    override suspend fun updateRoomMemberPermissions(
        roomId: String,
        userId: String,
        permissions: RoomPermissions
    ) {
        requestObject(
            "PATCH",
            "/v1/rooms/${roomId.remoteId()}/members/${userId.remoteId()}/permissions",
            JSONObject().putPermissions(permissions)
        )
    }

    override suspend fun removeRoomMember(roomId: String, userId: String) {
        requestObject(
            "DELETE",
            "/v1/rooms/${roomId.remoteId()}/members/${userId.remoteId()}"
        )
    }

    override suspend fun resolveDocumentUri(documentUri: String): String {
        val bookId = documentUri.removePrefix(CombinedRoomRepository.SHARED_DOCUMENT_PREFIX)
            .remoteId()
        val targetDirectory = File(appContext.cacheDir, "shared-pdfs").apply { mkdirs() }
        val targetFile = File(targetDirectory, "$bookId.pdf")
        if (targetFile.isFile && targetFile.length() > 0) return Uri.fromFile(targetFile).toString()

        val token = accessToken() ?: error("Your sign-in session expired. Sign in again.")
        withContext(Dispatchers.IO) {
            val tempFile = File(targetDirectory, "$bookId-${UUID.randomUUID()}.tmp")
            try {
                val connection = openConnection("/v1/books/$bookId/file", "GET", token)
                try {
                    checkResponse(connection)
                    val expectedLength = connection.contentLengthLong
                    connection.inputStream.use { input ->
                        tempFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    if (expectedLength > 0 && tempFile.length() != expectedLength) {
                        throw IOException("The downloaded PDF is incomplete.")
                    }
                    if (!tempFile.renameTo(targetFile)) {
                        throw IOException("The downloaded PDF could not be cached.")
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (error: Exception) {
                tempFile.delete()
                throw error
            }
        }
        return Uri.fromFile(targetFile).toString()
    }

    override fun observeAllBooksWithProgress(): Flow<List<BookWithProgress>> = allBooks.asStateFlow()

    override fun observeSharedPageComments(
        bookId: String,
        pageNumber: Int
    ): Flow<List<PageComment>> =
        commentsState(bookId, pageNumber).asStateFlow()

    override suspend fun refreshSharedPageComments(bookId: String, pageNumber: Int) {
        val remoteBookId = bookId.remoteId()
        val comments = requestArray(
            "GET",
            "/v1/books/$remoteBookId/comments?page=$pageNumber"
        ).asArray().map(::toSharedComment)
        commentsState(bookId, pageNumber).value = comments
    }

    override suspend fun addSharedPageComment(
        bookId: String,
        pageNumber: Int,
        anchorText: String?,
        content: String
    ) {
        val comment = requestObject(
            "POST",
            "/v1/books/${bookId.remoteId()}/comments",
            JSONObject()
                .put("page_number", pageNumber)
                .put("anchor_text", anchorText)
                .put("content", content)
        ).let(::toSharedComment)
        commentsState(bookId, pageNumber).update { current ->
            (current.filterNot { it.id == comment.id } + comment).sortedBy(PageComment::createdAt)
        }
    }

    override suspend fun editSharedPageComment(commentId: Long, content: String) {
        requestObject(
            "PATCH",
            "/v1/comments/$commentId",
            JSONObject().put("content", content)
        )
        commentsByPage.values.forEach { state ->
            state.update { comments ->
                comments.map {
                    if (it.id == commentId) it.copy(
                        content = content,
                        updatedAt = System.currentTimeMillis()
                    ) else it
                }
            }
        }
    }

    override suspend fun deleteSharedPageComment(commentId: Long) {
        requestObject("DELETE", "/v1/comments/$commentId")
        commentsByPage.values.forEach { state ->
            state.update { comments -> comments.filterNot { it.id == commentId } }
        }
    }

    override fun observeSharedStrokes(
        bookId: String,
        pageNumber: Int
    ): Flow<List<FreehandStroke>> =
        strokesState(bookId, pageNumber).asStateFlow()

    override suspend fun refreshSharedStrokes(bookId: String, pageNumber: Int) {
        val remoteBookId = bookId.remoteId()
        val strokes = requestArray(
            "GET",
            "/v1/books/$remoteBookId/strokes?page=$pageNumber"
        ).asArray().map(::toSharedStroke)
        strokesState(bookId, pageNumber).update { current ->
            // Keep strokes that are still uploading. The server does not
            // list them yet, and they must not vanish from the page.
            val pending = current.filter { it.id in pendingStrokeIds }
            (strokes + pending)
                .distinctBy(FreehandStroke::id)
                .sortedBy(FreehandStroke::createdAt)
        }
    }

    override suspend fun addSharedStroke(stroke: FreehandStroke, type: SharedStrokeType) {
        val state = strokesState(stroke.bookId, stroke.pageNumber)
        // Show the stroke at once. Then send it to the server, so a slow reply
        // does not hold back the pen or the highlighter.
        val pendingStroke = stroke.copy(isShared = true, canEdit = true)
        pendingStrokeIds.add(pendingStroke.id)
        state.update { current ->
            (current.filterNot { it.id == pendingStroke.id } + pendingStroke)
                .sortedBy(FreehandStroke::createdAt)
        }
        val savedStroke = try {
            requestObject(
                "POST",
                "/v1/books/${stroke.bookId.remoteId()}/strokes",
                JSONObject()
                    .put("id", stroke.id)
                    .put("page_number", stroke.pageNumber)
                    .put("points", stroke.points)
                    .put("stroke_color", stroke.strokeColor)
                    .put("stroke_width_ratio", stroke.strokeWidthRatio)
                    .put("stroke_type", type.apiValue)
            ).let(::toSharedStroke)
        } catch (error: Exception) {
            pendingStrokeIds.remove(pendingStroke.id)
            state.update { current -> current.filterNot { it.id == pendingStroke.id } }
            throw error
        }
        pendingStrokeIds.remove(pendingStroke.id)
        state.update { current ->
            (current.filterNot { it.id == savedStroke.id } + savedStroke)
                .sortedBy(FreehandStroke::createdAt)
        }
    }

    override suspend fun eraseSharedStrokes(bookId: String, strokeIds: List<String>) {
        if (strokeIds.isEmpty()) return
        requestObject(
            "POST",
            "/v1/books/${bookId.remoteId()}/strokes/erase",
            JSONObject().put("ids", JSONArray(strokeIds))
        )
        sharedStrokesByPage.values.forEach { state ->
            state.update { strokes -> strokes.filterNot { it.id in strokeIds } }
        }
    }

    override suspend fun setSharedStrokeUndone(strokeId: String, undoneAt: Long?) {
        requestObject(
            "PATCH",
            "/v1/strokes/$strokeId",
            JSONObject().put("undone", undoneAt != null)
        )
        sharedStrokesByPage.values.forEach { state ->
            state.update { strokes ->
                strokes.map {
                    if (it.id == strokeId) it.copy(undoneAt = undoneAt) else it
                }
            }
        }
    }

    private suspend fun fetchRooms(): List<ReadingRoom> =
        requestPagedArray("/v1/rooms").map(::toRoom)

    private suspend fun fetchRoomBooks(roomId: String): List<ReadingBook> =
        requestPagedArray("/v1/rooms/${roomId.remoteId()}")
            .map { toBook(it, roomId) }

    private suspend fun fetchAllBooks(): List<BookWithProgress> =
        requestPagedArray("/v1/books").map { book ->
            BookWithProgress(
                bookId = "${CombinedRoomRepository.SHARED_ID_PREFIX}${book.getString("id")}",
                bookTitle = book.getString("title"),
                documentUri = book.getString("document_uri"),
                roomName = book.getString("room_name"),
                currentPage = null,
                pageCount = null,
                addedAt = parseCloudTimestamp(book.getString("created_at")),
                roomId = book.optString("room_id")
                    .takeIf(String::isNotEmpty)
                    ?.let { "${CombinedRoomRepository.SHARED_ID_PREFIX}$it" }
                    .orEmpty()
            )
        }

    private suspend fun requestPagedArray(path: String): List<JSONObject> {
        val items = mutableListOf<JSONObject>()
        var cursor: String? = null
        while (true) {
            val cursorParameter = cursor?.let {
                "&cursor=${java.net.URLEncoder.encode(it, Charsets.UTF_8.name())}"
            }.orEmpty()
            val response = requestJson("GET", "$path?limit=100$cursorParameter")
            if (response is JSONArray) {
                repeat(response.length()) { index ->
                    items += response.getJSONObject(index)
                }
                return items
            }
            val page = response as? JSONObject
                ?: throw IOException("Cloud server returned an invalid page.")
            val pageItems = page.optJSONArray("items")
                ?: throw IOException("Cloud server returned an invalid page.")
            repeat(pageItems.length()) { index ->
                items += pageItems.getJSONObject(index)
            }
            val nextCursor = page.opt("next_cursor")
            if (nextCursor == null || nextCursor == JSONObject.NULL) return items
            cursor = nextCursor as? String
                ?: throw IOException("Cloud server returned an invalid page cursor.")
        }
    }

    private suspend fun requestJson(
        method: String,
        path: String,
        body: JSONObject? = null
    ): Any = withContext(Dispatchers.IO) {
        retryReadOnce(method) { parseJsonResponse(method, path, body) }
    }

    private suspend fun requestObject(
        method: String,
        path: String,
        body: JSONObject? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        retryReadOnce(method) {
            parseJsonResponse(method, path, body) as? JSONObject
                ?: throw IOException("Cloud server returned an invalid response.")
        }
    }

    private suspend fun requestArray(
        method: String,
        path: String,
        body: JSONObject? = null
    ): JSONArray = withContext(Dispatchers.IO) {
        retryReadOnce(method) {
            parseJsonResponse(method, path, body) as? JSONArray
                ?: throw IOException("Cloud server returned an invalid response.")
        }
    }

    /**
     * Runs a read again once when the network drops a reused connection.
     * Android reports that as a socket error, and the retry usually works.
     */
    private suspend fun <T> retryReadOnce(method: String, block: suspend () -> T): T =
        try {
            block()
        } catch (error: IOException) {
            if (method != "GET") throw error
            block()
        }

    private suspend fun parseJsonResponse(
        method: String,
        path: String,
        body: JSONObject?
    ): Any {
        val token = accessToken() ?: error("Your sign-in session expired. Sign in again.")
        val connection = openConnection(path, method, token)
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }
        }
        val text = readTextResponse(connection)
        return if (text.isBlank()) JSONObject() else JSONTokener(text).nextValue()
    }

    private fun openConnection(path: String, method: String, token: String): HttpURLConnection =
        (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $token")
        }

    private fun readJsonResponse(connection: HttpURLConnection): JSONObject =
        JSONObject(readTextResponse(connection))

    /**
     * Reads the reply and leaves a good connection in the pool, so the next call
     * reuses it and skips a new secure handshake. A failed reply closes it.
     */
    private fun readTextResponse(connection: HttpURLConnection): String =
        try {
            checkResponse(connection)
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (error: Exception) {
            connection.disconnect()
            throw error
        }

    private fun checkResponse(connection: HttpURLConnection) {
        val status = connection.responseCode
        if (status in 200..299) return
        val message = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        val errorMessage = runCatching { JSONObject(message.orEmpty()).optString("error") }
            .getOrNull()
            ?.takeIf(String::isNotBlank)
        throw IOException(errorMessage ?: "Cloud request failed (HTTP $status).")
    }

    private fun stagePdf(documentUri: String): File {
        val resolver = appContext.contentResolver
        val source = Uri.parse(documentUri)
        val staging = File(appContext.cacheDir, "upload-${UUID.randomUUID()}.pdf")
        try {
            resolver.openInputStream(source)?.use { input ->
                staging.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IOException("The selected PDF could not be opened.")
            if (staging.length() <= 0) throw IOException("The selected PDF is empty.")
            if (staging.length() > MAX_UPLOAD_BYTES) {
                throw IOException("PDFs must be smaller than 95 MiB on the current Cloudflare upload limit.")
            }
            return staging
        } catch (error: Exception) {
            staging.delete()
            throw error
        }
    }

    private fun deleteCachedPdf(bookId: String) {
        val remoteId = bookId.remoteId()
        File(appContext.cacheDir, "shared-pdfs/$remoteId.pdf").delete()
    }

    private fun toRoom(json: JSONObject): ReadingRoom {
        val id = json.getString("id")
        return ReadingRoom(
            id = "${CombinedRoomRepository.SHARED_ID_PREFIX}$id",
            code = json.getString("room_code"),
            name = json.getString("name"),
            createdAt = parseCloudTimestamp(json.optString("created_at")),
            isShared = true,
            canManage = json.optBoolean("is_creator", false),
            isCreator = json.optBoolean("is_creator", false),
            canAddBooks = json.optBoolean("can_add_books", false)
        )
    }

    private fun toBook(json: JSONObject, roomId: String): ReadingBook =
        ReadingBook(
            id = "${CombinedRoomRepository.SHARED_ID_PREFIX}${json.getString("id")}",
            roomId = roomId,
            title = json.getString("title"),
            documentUri = json.getString("document_uri"),
            addedAt = parseCloudTimestamp(json.optString("created_at")),
            isShared = true,
            canRemove = json.optBoolean("can_remove", false),
            canComment = json.optBoolean("can_comment", false)
        )

    private fun toSharedComment(json: JSONObject): PageComment {
        val bookId = json.getString("book_id")
        val deletedAt = if (json.isNull("deleted_at")) {
            null
        } else {
            parseCloudTimestamp(json.getString("deleted_at"))
        }
        return PageComment(
            id = json.getLong("id"),
            documentUri = "${CombinedRoomRepository.SHARED_DOCUMENT_PREFIX}$bookId",
            pageNumber = json.getInt("page_number"),
            anchorText = if (json.isNull("anchor_text")) null else json.getString("anchor_text"),
            content = json.getString("content"),
            createdAt = parseCloudTimestamp(json.getString("created_at")),
            updatedAt = parseCloudTimestamp(json.getString("updated_at")),
            deletedAt = deletedAt,
            isShared = true,
            canEdit = json.optBoolean("can_edit", false),
            authorDisplayName = json.optString("author_display_name", "Reader"),
            authorUsername = json.optString("author_username")
        )
    }

    private fun toSharedStroke(json: JSONObject): FreehandStroke =
        FreehandStroke(
            id = json.getString("id"),
            bookId = "${CombinedRoomRepository.SHARED_ID_PREFIX}${json.getString("book_id")}",
            pageNumber = json.getInt("page_number"),
            points = json.getString("points"),
            strokeColor = json.getInt("stroke_color"),
            strokeWidthRatio = json.getDouble("stroke_width_ratio").toFloat(),
            createdAt = parseCloudTimestamp(json.getString("created_at")),
            undoneAt = if (json.isNull("undone_at")) null
            else parseCloudTimestamp(json.getString("undone_at")),
            isShared = true,
            canEdit = json.optBoolean("can_edit", false)
        )

    private fun ReadingBook.toProgress(): BookWithProgress =
        BookWithProgress(
            bookId = id,
            bookTitle = title,
            documentUri = documentUri,
            roomName = rooms.value.firstOrNull { it.id == roomId }?.name.orEmpty(),
            currentPage = null,
            pageCount = null,
            addedAt = addedAt,
            roomId = roomId
        )

    private suspend fun requireToken(): String =
        accessToken() ?: error("Your sign-in session expired. Sign in again.")

    private fun booksState(roomId: String): MutableStateFlow<List<ReadingBook>> =
        booksByRoom.getOrPut(roomId) { MutableStateFlow(emptyList()) }

    private fun commentsState(
        bookId: String,
        pageNumber: Int
    ): MutableStateFlow<List<PageComment>> =
        commentsByPage.getOrPut(pageKey(bookId, pageNumber)) { MutableStateFlow(emptyList()) }

    private fun strokesState(
        bookId: String,
        pageNumber: Int
    ): MutableStateFlow<List<FreehandStroke>> =
        sharedStrokesByPage.getOrPut(pageKey(bookId, pageNumber)) { MutableStateFlow(emptyList()) }

    private fun permissionsOf(json: JSONObject): RoomPermissions =
        RoomPermissions(
            canAddBooks = json.optBoolean("can_add_books", false),
            canRemoveBooks = json.optBoolean("can_remove_books", false),
            canAnnotate = json.optBoolean("can_annotate", false)
        )

    private fun JSONObject.putPermissions(permissions: RoomPermissions): JSONObject =
        put("can_add_books", permissions.canAddBooks)
            .put("can_remove_books", permissions.canRemoveBooks)
            .put("can_annotate", permissions.canAnnotate)

    private fun String.remoteId(): String =
        removePrefix(CombinedRoomRepository.SHARED_ID_PREFIX)
            .takeIf { it.isNotBlank() && it.matches(UUID_PATTERN) }
            ?: error("Invalid shared resource identifier.")

    private fun JSONArray.asArray(): List<JSONObject> =
        List(length()) { index -> getJSONObject(index) }

    private data class PageKey(val bookId: String, val pageNumber: Int)

    /**
     * One key for one page, whatever id form the caller uses.
     * The reader passes `cloud:<id>`; the comment and stroke code pass `<id>`.
     */
    private fun pageKey(bookId: String, pageNumber: Int): PageKey =
        PageKey(bookId.remoteId(), pageNumber)

    private fun encodeHeader(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name())

    companion object {
        private const val CONNECT_TIMEOUT_MS = 30_000
        private const val READ_TIMEOUT_MS = 300_000
        private const val MAX_UPLOAD_BYTES = 95L * 1024L * 1024L
        private val UUID_PATTERN = Regex(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}"
        )
    }
}

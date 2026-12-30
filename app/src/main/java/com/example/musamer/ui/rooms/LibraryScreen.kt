package com.example.musamer.ui.rooms

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.musamer.R
import com.example.musamer.domain.model.BookWithProgress
import com.example.musamer.domain.repository.RoomRepository
import com.example.musamer.ui.components.EmptyStateCard
import com.example.musamer.ui.components.GroupedRow
import com.example.musamer.ui.components.GroupedRowGap
import com.example.musamer.ui.components.SectionHeader
import com.example.musamer.ui.reader.BookCoverImage
import kotlinx.coroutines.CancellationException

@Composable
internal fun LibraryScreen(
    repository: RoomRepository,
    allBooks: List<BookWithProgress>,
    innerPadding: PaddingValues,
    onOpenBook: (BookWithProgress) -> Unit
) {
    val context = LocalContext.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(repository) {
        try {
            repository.refreshLibrary()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            Toast.makeText(
                context,
                error.message ?: "Your books could not be loaded.",
                Toast.LENGTH_LONG
            ).show()
        }
    }
    val query = searchQuery.trim()
    val matchingBooks = allBooks.filter { book ->
        book.bookTitle.contains(query, ignoreCase = true) ||
            book.roomName.contains(query, ignoreCase = true)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(innerPadding),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(GroupedRowGap)
    ) {
        if (allBooks.isEmpty()) {
            item(key = "empty_library") {
                EmptyStateCard(
                    title = "Your library is empty",
                    body = "Add PDFs to a room and they appear here."
                )
            }
            return@LazyColumn
        }

        item(key = "library_search") {
            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search by title or room") },
                singleLine = true,
                shape = CircleShape,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                leadingIcon = {
                    Icon(painterResource(R.drawable.ic_search), contentDescription = null)
                },
                trailingIcon = if (searchQuery.isEmpty()) null else {
                    { TextButton(onClick = { searchQuery = "" }) { Text("Clear") } }
                }
            )
        }

        if (matchingBooks.isEmpty()) {
            item(key = "no_matching_books") {
                EmptyStateCard(
                    title = "No matching books",
                    body = "Try another title or room name.",
                    modifier = Modifier.padding(top = 16.dp)
                )
            }
        } else {
            item(key = "library_header") { SectionHeader("Books · ${matchingBooks.size}") }
            itemsIndexed(matchingBooks, key = { _, book -> book.bookId }) { index, book ->
                BookRow(
                    index = index,
                    count = matchingBooks.size,
                    title = book.bookTitle,
                    documentUri = book.documentUri,
                    supporting = listOf(book.roomName, book.pageLabel)
                        .filter(String::isNotBlank)
                        .joinToString(" · "),
                    progress = book.progressFraction,
                    onClick = { onOpenBook(book) }
                )
            }
        }
    }
}

/** A book in the library or in a room. */
@Composable
internal fun BookRow(
    index: Int,
    count: Int,
    title: String,
    documentUri: String,
    supporting: String?,
    progress: Float?,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    GroupedRow(
        index = index,
        count = count,
        title = title,
        supporting = supporting,
        progress = progress,
        onClick = onClick,
        leading = {
            BookCoverImage(
                documentUri = documentUri,
                fallbackLetter = title.firstOrNull()?.uppercase() ?: "B",
                modifier = Modifier.size(width = 48.dp, height = 66.dp)
            )
        },
        trailing = trailing
    )
}

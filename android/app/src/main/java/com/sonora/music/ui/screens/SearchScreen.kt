package com.sonora.music.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.sonora.music.data.Track
import com.sonora.music.ui.SearchUiState
import com.sonora.music.ui.components.TrackActions
import com.sonora.music.ui.components.TrackRow

@Composable
fun SearchScreen(
    state: SearchUiState,
    searchHistory: List<String>,
    musicOnly: Boolean,
    currentId: String?,
    actions: TrackActions,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onClear: () -> Unit,
    onRemoveHistory: (String) -> Unit,
    onMusicOnlyChange: (Boolean) -> Unit,
    onLoadMore: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
) {
    val focus = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (state.query.isEmpty()) runCatching { focusRequester.requestFocus() } }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth().padding(16.dp).focusRequester(focusRequester),
            placeholder = { Text("Songs, artists, podcasts…") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) IconButton(onClick = onClear) { Icon(Icons.Default.Close, "Clear") }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.extraLarge,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); onSubmit(state.query) }),
        )
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = musicOnly, onClick = { onMusicOnlyChange(true); if (state.submitted) onSubmit(state.query) }, label = { Text("Songs (YouTube Music)") })
            FilterChip(selected = !musicOnly, onClick = { onMusicOnlyChange(false); if (state.submitted) onSubmit(state.query) }, label = { Text("All videos") })
        }

        when {
            !state.submitted -> {
                val rows = if (state.query.isBlank()) searchHistory.map { it to true } else state.suggestions.map { it to false }
                LazyColumn(Modifier.fillMaxSize()) {
                    items(rows, key = { it.first + it.second }) { (text, isHistory) ->
                        Row(
                            Modifier.fillMaxWidth().clickable { focus.clearFocus(); onSubmit(text) }.padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(if (isHistory) Icons.Default.History else Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(16.dp))
                            Text(text, Modifier.weight(1f))
                            if (isHistory) IconButton(onClick = { onRemoveHistory(text) }) { Icon(Icons.Default.Close, "Remove") }
                            else IconButton(onClick = { onQueryChange(text) }) { Icon(Icons.Default.NorthWest, "Use") }
                        }
                    }
                }
            }
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            state.error != null -> Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Search failed", style = MaterialTheme.typography.titleMedium)
                Text(state.error, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { onSubmit(state.query) }) { Text("Retry") }
            }
            state.results.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No results") }
            else -> {
                val listState = rememberLazyListState()
                val nearEnd by remember {
                    derivedStateOf {
                        val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        last >= listState.layoutInfo.totalItemsCount - 5
                    }
                }
                LaunchedEffect(nearEnd, state.results.size) { if (nearEnd && state.hasMore) onLoadMore() }
                LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
                    itemsIndexed(state.results, key = { _, t -> t.id }) { i, t ->
                        TrackRow(t, onClick = { onPlay(state.results, i) }, actions = actions, isCurrent = t.id == currentId)
                    }
                    if (state.loadingMore) item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                }
            }
        }
    }
}

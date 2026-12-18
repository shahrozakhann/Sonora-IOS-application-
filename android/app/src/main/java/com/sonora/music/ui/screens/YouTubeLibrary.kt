package com.sonora.music.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.sonora.music.data.Track
import com.sonora.music.data.YouTubeAccount
import com.sonora.music.extractor.YouTubeAuthApi
import com.sonora.music.ui.RemoteList
import com.sonora.music.ui.YouTubeLibraryViewModel
import com.sonora.music.ui.YouTubeSection
import com.sonora.music.ui.components.Artwork
import com.sonora.music.ui.components.TrackActions
import com.sonora.music.ui.components.TrackRow

@Composable
fun YouTubeLibrary(
    vm: YouTubeLibraryViewModel,
    currentId: String?,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onSignIn: () -> Unit,
) {
    val account by vm.account.collectAsStateWithLifecycle()
    when (val a = account) {
        YouTubeAccount.State.SignedOut -> SignInCard(onSignIn)
        is YouTubeAccount.State.SignedIn -> SignedIn(vm, a.profile, currentId, actions, onPlay, onShuffle, onSignIn)
    }
}

@Composable
private fun SignInCard(onSignIn: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Default.AccountCircle, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(16.dp))
        Text("Connect your YouTube account", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.size(8.dp))
        Text(
            "See your YouTube watch history, liked videos and playlists here, and play them without ads.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(20.dp))
        Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) { Text("Sign in with Google") }
        Spacer(Modifier.size(20.dp))
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp)) {
                Icon(Icons.Default.Lock, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(12.dp))
                Text(
                    "You sign in on Google's own page; Sonora never sees your password. Only the session is kept, " +
                        "encrypted on this phone, and it's only sent to youtube.com. Sign out any time to delete it.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun SignedIn(
    vm: YouTubeLibraryViewModel,
    profile: YouTubeAccount.Profile?,
    currentId: String?,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onSignIn: () -> Unit,
) {
    var section by rememberSaveable { mutableStateOf(YouTubeSection.HISTORY) }
    val history by vm.history.collectAsStateWithLifecycle()
    val liked by vm.liked.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val open by vm.openPlaylist.collectAsStateWithLifecycle()
    LaunchedEffect(section) { vm.load(section) }

    Column(Modifier.fillMaxSize()) {
        // Account header
        Row(Modifier.fillMaxWidth().padding(16.dp, 12.dp, 8.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (profile?.avatarUrl != null) {
                AsyncImage(profile.avatarUrl, null, Modifier.size(36.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            } else {
                Icon(Icons.Default.AccountCircle, null, Modifier.size(36.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(profile?.name ?: "Signed in to YouTube", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                profile?.handle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            IconButton(onClick = { vm.load(section, force = true) }) { Icon(Icons.Default.Refresh, "Refresh") }
            TextButton(onClick = vm::signOut) { Text("Sign out") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            YouTubeSection.entries.forEach { s ->
                FilterChip(selected = section == s, onClick = { section = s; vm.closePlaylist() }, label = { Text(s.label) })
            }
        }

        val openPlaylist = open
        when {
            section == YouTubeSection.PLAYLISTS && openPlaylist != null -> {
                val (playlist, list) = openPlaylist
                Row(Modifier.padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = vm::closePlaylist) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    Text(playlist.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                TrackList(list, currentId, actions, onPlay, onShuffle, onSignIn, onLoadMore = vm::loadMoreOpenPlaylist)
            }
            section == YouTubeSection.PLAYLISTS -> PlaylistGrid(playlists, onOpen = vm::open, onSignIn = onSignIn)
            section == YouTubeSection.LIKED ->
                TrackList(liked, currentId, actions, onPlay, onShuffle, onSignIn) { vm.loadMore(YouTubeSection.LIKED) }
            else ->
                TrackList(history, currentId, actions, onPlay, onShuffle, onSignIn) { vm.loadMore(YouTubeSection.HISTORY) }
        }
    }
}

@Composable
private fun TrackList(
    list: RemoteList,
    currentId: String?,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onSignIn: () -> Unit,
    onLoadMore: () -> Unit,
) {
    when {
        list.loading || !list.loaded -> Centered { CircularProgressIndicator() }
        list.error != null -> ErrorMessage(list.error, onSignIn)
        list.tracks.isEmpty() -> Centered { Text("Nothing here yet", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Row(Modifier.padding(16.dp, 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { onPlay(list.tracks, 0) }) {
                        Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Play all")
                    }
                    FilledTonalButton(onClick = { onShuffle(list.tracks) }) {
                        Icon(Icons.Default.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Shuffle")
                    }
                }
            }
            itemsIndexed(list.tracks, key = { _, t -> t.id }) { i, t ->
                TrackRow(t, onClick = { onPlay(list.tracks, i) }, actions = actions, isCurrent = t.id == currentId)
                if (i >= list.tracks.size - 5 && list.continuation != null) LaunchedEffect(list.tracks.size) { onLoadMore() }
            }
            loadingFooter(list.loadingMore)
        }
    }
}

@Composable
private fun PlaylistGrid(state: YouTubeLibraryViewModel.PlaylistsState, onOpen: (YouTubeAuthApi.Playlist) -> Unit, onSignIn: () -> Unit) {
    when {
        state.loading || !state.loaded -> Centered { CircularProgressIndicator() }
        state.error != null -> ErrorMessage(state.error, onSignIn)
        state.items.isEmpty() -> Centered { Text("No playlists", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
            items(state.items, key = { it.id }) { p ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(p) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(p.thumbnailUrl, 56.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (p.subtitle.isNotBlank()) {
                            Text(p.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorMessage(message: String, onSignIn: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("Couldn't load from YouTube", style = MaterialTheme.typography.titleMedium)
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (message.contains("sign in", ignoreCase = true)) {
            Spacer(Modifier.size(12.dp))
            Button(onClick = onSignIn) { Text("Sign in again") }
        }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

private fun LazyListScope.loadingFooter(show: Boolean) {
    if (show) item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
}

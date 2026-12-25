package com.elegantplayer.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.provider.DocumentsContract
import androidx.lifecycle.viewmodel.compose.viewModel
import com.elegantplayer.app.player.EqualizerManager
import com.elegantplayer.app.player.PlayerViewModel
import com.elegantplayer.app.ui.components.EqualizerSheet
import com.elegantplayer.app.ui.components.NowPlayingControls
import com.elegantplayer.app.ui.components.ProgressBar
import com.elegantplayer.app.ui.theme.ElegantAccent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsState()
    var showEq by remember { mutableStateOf(false) }
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    val context = LocalContext.current

    val pickAudio = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            try {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) { }
            viewModel.playMedia(it, title = "Selected Track")
        }
    }
    val pickMusicFolder = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let { viewModel.addMusicFolder(it, getFolderName(context, it)) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.MusicNote, contentDescription = null) },
                    label = { Text("Player") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
                    label = { Text("Library") }
                )
            }
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (selectedTab == 0) "Elegant Player" else "Music library",
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                actions = {
                    if (selectedTab == 0) {
                        IconButton(onClick = { pickAudio.launch(arrayOf("audio/*")) }) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = "Open file")
                        }
                        IconButton(onClick = { showEq = true }) {
                            Icon(Icons.Rounded.Equalizer, contentDescription = "Equalizer")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        }
    ) { padding ->
        if (selectedTab == 1) {
            LibraryScreen(
                modifier = Modifier.padding(padding),
                folders = state.libraryFolders,
                tracks = state.libraryTracks,
                isLoading = state.isLibraryLoading,
                isIndexing = state.isIndexing,
                message = state.libraryMessage,
                onAddFolder = { pickMusicFolder.launch(null) },
                onRescan = { viewModel.rescanMusicFolders() },
                onRemoveFolder = { viewModel.removeMusicFolder(it) },
                onPlayFolder = { tracks, index ->
                    viewModel.playLibraryTracks(tracks, index)
                    selectedTab = 0
                }
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(16.dp))

            // Album art – glass / iOS style card
            Box(
                modifier = Modifier
                    .size(280.dp)
                    .shadow(24.dp, RoundedCornerShape(24.dp), clip = false)
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.surfaceVariant,
                                MaterialTheme.colorScheme.surface
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.MusicNote,
                    contentDescription = null,
                    modifier = Modifier.size(96.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                )
            }

            Spacer(Modifier.height(32.dp))

            // Title & artist
            Text(
                text = state.title,
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = state.artist.ifEmpty { "Unknown Artist" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(28.dp))

            // Progress
            ProgressBar(
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                bufferedMs = state.bufferedMs,
                onSeek = { viewModel.seekTo(it) }
            )

            Spacer(Modifier.height(20.dp))

            // Main controls
            NowPlayingControls(
                isPlaying = state.isPlaying,
                onPlayPause = { viewModel.playPause() },
                onNext = { viewModel.skipToNext() },
                onPrevious = { viewModel.skipToPrevious() },
                repeatMode = state.repeatMode,
                shuffle = state.shuffleMode,
                onRepeat = {
                    val next = when (state.repeatMode) {
                        androidx.media3.common.Player.REPEAT_MODE_OFF ->
                            androidx.media3.common.Player.REPEAT_MODE_ONE
                        androidx.media3.common.Player.REPEAT_MODE_ONE ->
                            androidx.media3.common.Player.REPEAT_MODE_ALL
                        else -> androidx.media3.common.Player.REPEAT_MODE_OFF
                    }
                    viewModel.setRepeatMode(next)
                },
                onShuffle = { viewModel.toggleShuffle() }
            )

            Spacer(Modifier.height(24.dp))

            // Player output volume
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Volume",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "${state.volumePercent}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElegantAccent
                    )
                }
                Slider(
                    value = state.volumePercent.toFloat(),
                    onValueChange = { viewModel.setVolumePercent(it.toInt()) },
                    valueRange = 0f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = ElegantAccent,
                        activeTrackColor = ElegantAccent
                    )
                )
                Text(
                    "Playback volume",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
                }
        }
    }
    }

    if (showEq) {
        EqualizerSheet(
            state = state,
            onDismiss = { showEq = false },
            onBandChange = { band, value -> viewModel.setEqBand(band, value) },
            onPreset = { viewModel.applyPreset(it) },
            onEnabled = { viewModel.setEqEnabled(it) }
        )
    }
}

private fun getFolderName(context: android.content.Context, treeUri: Uri): String {
    val documentUri = DocumentsContract.buildDocumentUriUsingTree(
        treeUri,
        DocumentsContract.getTreeDocumentId(treeUri)
    )
    val displayName = context.contentResolver.query(
        documentUri,
        arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
        null,
        null,
        null
    )?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
    return displayName
        ?.takeIf(String::isNotBlank)
        ?: treeUri.lastPathSegment?.substringAfter(':')?.substringAfterLast('/')?.takeIf(String::isNotBlank)
        ?: "Music folder"
}

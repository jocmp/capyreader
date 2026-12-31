package com.capyreader.app.ui.articles.audio

import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.material3.buttons.PlayPauseButton
import coil3.compose.AsyncImage
import com.capyreader.app.R
import com.capyreader.app.common.AudioEnclosure
import com.capyreader.app.ui.articles.detail.ArticleBarDefaults

/**
 * When [compact], the player is squeezed to a circle showing only the artwork. [showArtwork] applies
 * to the full player.
 */
@kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class)
@OptIn(UnstableApi::class)
@Composable
fun AudioMiniPlayer(
    audio: AudioEnclosure,
    player: Player,
    compact: Boolean,
    showArtwork: Boolean,
    onExpand: () -> Unit,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val embeddedArtwork = rememberEmbeddedArtwork(player)
    val colors = FloatingToolbarDefaults.standardFloatingToolbarColors()
    val controlsAlpha by animateFloatAsState(
        targetValue = if (compact) 0f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "controlsAlpha",
    )

    Surface(
        shape = FloatingToolbarDefaults.ContainerShape,
        color = colors.toolbarContainerColor,
        contentColor = colors.toolbarContentColor,
        modifier = modifier.height(ArticleBarDefaults.FloatingToolbarHeight),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clickable(onClick = if (compact) onExpand else onClick)
                .semantics { if (compact) contentDescription = audio.title }
                .clipOverflow(minWidth = ContentMinWidth)
                .padding(8.dp),
        ) {
            AnimatedVisibility(visible = compact || showArtwork) {
                Artwork(artwork = audio.artworkUrl ?: embeddedArtwork)
            }
            if (!compact || controlsAlpha > 0f) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .graphicsLayer { alpha = controlsAlpha }
                        .then(if (compact) Modifier.clearAndSetSemantics {} else Modifier),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp),
                    ) {
                        Text(
                            text = audio.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(),
                        )
                        Text(
                            text = audio.feedName,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    PlayPauseButton(player = player)
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.audio_player_close),
                        )
                    }
                }
            }
        }
    }
}

/** Cover art stored in the audio file, which is only known once the file starts loading. */
@Composable
private fun rememberEmbeddedArtwork(player: Player): ByteArray? {
    var artwork by remember(player) { mutableStateOf(player.mediaMetadata.artworkData) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                artwork = mediaMetadata.artworkData
            }
        }
        player.addListener(listener)
        artwork = player.mediaMetadata.artworkData

        onDispose { player.removeListener(listener) }
    }

    return artwork
}

@Composable
private fun Artwork(artwork: Any?) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(ArtworkSize)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Icon(
            imageVector = Icons.Rounded.Headphones,
            contentDescription = null,
        )
        if (artwork != null) {
            AsyncImage(
                model = artwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Keeps the content at [minWidth] as the container narrows, so it's covered rather than squashed. */
private fun Modifier.clipOverflow(minWidth: Dp) = layout { measurable, constraints ->
    val width = maxOf(constraints.maxWidth, minWidth.roundToPx())
    val placeable = measurable.measure(Constraints.fixed(width, constraints.maxHeight))

    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.placeRelative(0, 0)
    }
}

private val ArtworkSize = 48.dp

private val ContentMinWidth = 160.dp

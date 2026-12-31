package com.capyreader.app.ui.articles

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.capyreader.app.common.AudioEnclosure
import com.capyreader.app.ui.LocalMarkAllReadButtonPosition
import com.capyreader.app.ui.LocalUnreadCount
import com.capyreader.app.ui.articles.MarkReadPosition
import com.capyreader.app.ui.articles.audio.AudioMiniPlayer
import com.jocmp.capy.ArticleStatus
import java.io.ByteArrayOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArticleStatusBottomBarTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private lateinit var player: Player

    @Before
    fun setUp() {
        instrumentation.runOnMainSync {
            player = ExoPlayer.Builder(instrumentation.targetContext).build()
        }
    }

    @After
    fun tearDown() {
        instrumentation.runOnMainSync { player.release() }
    }

    @Test
    fun narrowPaneShowsPlayerControls() {
        setBottomBar(paneWidth = NarrowPane)

        listOf("Pause", "Play", "Close player")
            .flatMap { composeTestRule.onAllNodesWithContentDescription(it).fetchSemanticsNodes() }
            .also { assertEquals(2, it.size) }
            .forEach { assertVisible(it, minWidth = 40.dp) }
    }

    @Test
    fun narrowPaneShowsEveryFilterAndArtwork() {
        setBottomBar(paneWidth = NarrowPane)

        composeTestRule.onNodeWithContentDescription("Starred").performClick()
        composeTestRule.waitForIdle()

        listOf("Starred", "Unread", "All", "Episode").forEach {
            assertVisible(onlyNode(it), minWidth = 48.dp)
        }
    }

    @Test
    fun largeTextShowsEveryFilter() {
        setBottomBar(paneWidth = 360.dp, fontScale = 2f)

        composeTestRule.onNodeWithContentDescription("Starred").performClick()
        composeTestRule.waitForIdle()

        listOf("Starred", "Unread", "All").forEach {
            assertVisible(onlyNode(it), minWidth = 48.dp)
        }
    }

    @Test
    fun markAllReadHidesOnlyWhileFiltersAreOpen() {
        setBottomBar(paneWidth = 360.dp)

        assertVisible(onlyNode("Mark All as Read"), minWidth = 56.dp)
        assertVisible(onlyNode("Close player"), minWidth = 40.dp)

        composeTestRule.onNodeWithContentDescription("Starred").performClick()
        composeTestRule.onNodeWithContentDescription("Mark All as Read").assertDoesNotExist()

        composeTestRule.onNodeWithContentDescription("Episode").performClick()
        composeTestRule.onNodeWithContentDescription("Mark All as Read").assertExists()
    }

    @Test
    fun tappingArtworkRestoresPlayer() {
        setBottomBar()

        composeTestRule.onNodeWithContentDescription("Starred").performClick()
        composeTestRule.onNodeWithContentDescription("Close player").assertDoesNotExist()

        composeTestRule.onNodeWithContentDescription("Episode").performClick()
        composeTestRule.onNodeWithContentDescription("Close player").assertExists()
        composeTestRule.onNodeWithContentDescription("Unread").assertDoesNotExist()
    }

    @Test
    fun pickingFilterRestoresPlayer() {
        val picked = mutableListOf<ArticleStatus>()
        setBottomBar(onSelectStatus = { picked += it })

        composeTestRule.onNodeWithContentDescription("Starred").performClick()
        assertEquals(emptyList<ArticleStatus>(), picked)

        composeTestRule.onNodeWithContentDescription("Unread").performClick()
        assertEquals(listOf(ArticleStatus.UNREAD), picked)
        composeTestRule.onNodeWithContentDescription("Close player").assertExists()
    }

    @Test
    fun artworkFallsBackToTheAudioFile() {
        setBottomBar()
        composeTestRule.onNodeWithContentDescription("Starred").performClick()

        val cover = ByteArrayOutputStream()
        createBitmap(48, 48)
            .apply { eraseColor(Color.RED) }
            .compress(Bitmap.CompressFormat.PNG, 100, cover)
        val metadata = MediaMetadata.Builder()
            .setArtworkData(cover.toByteArray(), MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            .build()

        instrumentation.runOnMainSync {
            player.setMediaItem(
                MediaItem.Builder()
                    .setUri(audio.url)
                    .setMediaMetadata(metadata)
                    .build()
            )
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            val image = composeTestRule
                .onNodeWithContentDescription("Episode")
                .captureToImage()
                .asAndroidBitmap()

            image.getPixel(image.width / 2, image.height / 2) == Color.RED
        }
    }

    private fun onlyNode(label: String) =
        composeTestRule.onNodeWithContentDescription(label).fetchSemanticsNode()

    /** Bounds in root are clipped, so they shrink when a node is cut off. */
    private fun assertVisible(node: SemanticsNode, minWidth: Dp) {
        val width = with(composeTestRule.density) { node.boundsInRoot.width.toDp() }

        assertTrue("$width wide, expected $minWidth", width >= minWidth - 0.5.dp)
    }

    private fun setBottomBar(
        paneWidth: Dp = 400.dp,
        fontScale: Float = 1f,
        onSelectStatus: (ArticleStatus) -> Unit = {},
    ) {
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalMarkAllReadButtonPosition provides MarkReadPosition.FLOATING_ACTION_BUTTON,
                LocalUnreadCount provides 10L,
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
            ) {
                Box(Modifier.width(paneWidth)) {
                    ArticleStatusBottomBar(
                        status = ArticleStatus.STARRED,
                        onSelectStatus = onSelectStatus,
                        audioPlayer = audioPlayer,
                    )
                }
            }
        }
    }

    private val audioPlayer: @Composable (Boolean, Boolean, () -> Unit) -> Unit =
        { compact, showArtwork, onExpand ->
            AudioMiniPlayer(
                audio = audio,
                player = player,
                compact = compact,
                showArtwork = showArtwork,
                onExpand = onExpand,
                onClick = {},
                onDismiss = {},
            )
        }

    private val audio = AudioEnclosure(
        articleID = "1",
        url = "https://example.com/episode.mp3",
        title = "Episode",
        feedName = "Podcast",
        durationSeconds = null,
        artworkUrl = null,
    )
}

private val NarrowPane = 252.dp

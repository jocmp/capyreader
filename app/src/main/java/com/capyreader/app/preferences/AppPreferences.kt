package com.capyreader.app.preferences

import android.content.Context
import androidx.preference.PreferenceManager
import com.capyreader.app.common.FeedGroup
import com.capyreader.app.common.ImagePreview
import com.capyreader.app.preferences.AndroidPreferenceStore
import com.capyreader.app.refresher.RefreshInterval
import com.capyreader.app.ui.articles.ArticleListFontScale
import com.capyreader.app.ui.articles.DefaultPaneExpansionIndex
import com.capyreader.app.ui.articles.MarkReadPosition
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.articles.FontOption
import com.jocmp.capy.articles.FontSize
import com.jocmp.capy.articles.SortOrder
import com.jocmp.capy.articles.TextAlignment
import com.jocmp.capy.preferences.Preference
import com.jocmp.capy.preferences.PreferenceStore
import com.jocmp.capy.preferences.getEnum
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.json.Json

class AppPreferences(context: Context) {
    private val preferenceStore: PreferenceStore = AndroidPreferenceStore(
        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)
    )

    val readerOptions = ReaderOptions(preferenceStore)

    val articleListOptions = ArticleListOptions(preferenceStore)

    val isLoggedIn
        get() = accountID.get().isNotBlank()

    val accountID: Preference<String>
        get() = preferenceStore.getString("account_id")

    val filter: Preference<ArticleFilter>
        get() = preferenceStore.getObject(
            key = "article_filter",
            defaultValue = ArticleFilter.default(),
            serializer = { Json.encodeToString(it) },
            deserializer = {
                try {
                    Json.decodeFromString(it)
                } catch (e: Throwable) {
                    ArticleFilter.default()
                }
            }
        )

    val refreshInterval: Preference<RefreshInterval>
        get() = preferenceStore.getEnum("refresh_interval", RefreshInterval.default)

    val crashReporting: Preference<Boolean>
        get() = preferenceStore.getBoolean("enable_crash_reporting", false)

    val themeMode: Preference<ThemeMode>
        get() = preferenceStore.getEnum("theme_mode", ThemeMode.default)
    
    val appTheme: Preference<AppTheme>
        get() = preferenceStore.getEnum("app_theme", AppTheme.default)
    
    val pureBlackDarkMode: Preference<Boolean>
        get() = preferenceStore.getBoolean("pure_black_dark_mode", false)

    val accentColors: Preference<Boolean>
        get() = preferenceStore.getBoolean("accent_colors", false)

    val openLinksInternally: Preference<Boolean>
        get() = preferenceStore.getBoolean("open_links_internally", true)

    val enableStickyFullContent: Preference<Boolean>
        get() = preferenceStore.getBoolean("enable_sticky_full_content", false)

    val refreshOnWiFiOnly: Preference<Boolean>
        get() = preferenceStore.getBoolean("refresh_on_wifi_only", false)

    val reduceMotion: Preference<Boolean>
        get() = preferenceStore.getBoolean("reduce_motion", false)

    val eInkDefaultsApplied: Preference<Boolean>
        get() = preferenceStore.getBoolean("e_ink_defaults_applied", false)

    val paneExpansionAnchor: Preference<Int>
        get() = preferenceStore.getInt("pane_expansion_anchor", DefaultPaneExpansionIndex)

    fun pinFeedGroup(type: FeedGroup): Preference<Boolean> {
        return preferenceStore.getBoolean("feed_group_${type.toString().lowercase()}", true)
    }

    val badgeStyle: Preference<BadgeStyle>
        get() = preferenceStore.getEnum("badge_style", BadgeStyle.default)

    fun clearAll() {
        preferenceStore.clearAll()
    }

    class ReaderOptions(private val preferenceStore: PreferenceStore) {
        val pinToolbars: Preference<Boolean>
            get() = preferenceStore.getBoolean("article_pin_top_bar", false)

        val fontSize: Preference<Int>
            get() = preferenceStore.getInt("article_font_size", FontSize.DEFAULT)

        val fontFamily: Preference<FontOption>
            get() = preferenceStore.getEnum("article_font_family", FontOption.default)

        val topSwipeGesture: Preference<ArticleVerticalSwipe>
            get() = preferenceStore.getEnum(
                "article_top_swipe_gesture",
                ArticleVerticalSwipe.topSwipeDefault
            )

        val bottomSwipeGesture: Preference<ArticleVerticalSwipe>
            get() = preferenceStore.getEnum(
                "article_bottom_swipe_gesture",
                ArticleVerticalSwipe.bottomSwipeDefault
            )

        val imageVisibility: Preference<ReaderImageVisibility>
            get() = preferenceStore.getEnum(
                "article_image_visibility",
                ReaderImageVisibility.ALWAYS_SHOW
            )

        val enablePagingTapGesture: Preference<Boolean>
            get() = preferenceStore.getBoolean("article_enable_paging_tap_gesture", false)

        val showTapZoneHint: Preference<Boolean>
            get() = preferenceStore.getBoolean("article_show_tap_zone_hint", true)

        val enableEInkScrollbar: Preference<Boolean>
            get() = preferenceStore.getBoolean("article_enable_e_ink_scrollbar", false)

        val enablePageTurnKeys: Preference<Boolean>
            get() = preferenceStore.getBoolean("article_enable_page_turn_keys", false)

        val keepScreenOn: Preference<Boolean>
            get() = preferenceStore.getBoolean("article_keep_screen_on", false)

        val renderMath: Preference<Boolean>
            get() = preferenceStore.getBoolean("article_render_math", false)

        val enableHorizontaPagination: Preference<Boolean>
            get() = preferenceStore.getBoolean("article_enable_horizontal_pagination", false)

        val titleTextAlignment: Preference<TextAlignment>
            get() = preferenceStore.getEnum("article_title_text_alignment", TextAlignment.default)

        val titleFontSize: Preference<Int>
            get() = preferenceStore.getInt("article_title_font_size", FontSize.TITLE_DEFAULT)

        val titleFollowsBodyFont: Preference<Boolean>
            get() = preferenceStore.getBoolean("article_title_follows_body_font", false)
    }

    class ArticleListOptions(private val preferenceStore: PreferenceStore) {
        val backAction: Preference<BackAction>
            get() = preferenceStore.getEnum("article_list_back_action", BackAction.default)

        fun getSortOrder(status: ArticleStatus): Preference<SortOrder> {
            return preferenceStore.getEnum(
                "article_list_sort_order_${status.name.lowercase()}",
                legacySortOrder.get()
            )
        }

        fun getSortOrder(filter: ArticleFilter): Preference<SortOrder> {
            val statusSortOrder = getSortOrder(filter.status)

            if (!filter.canCurate) {
                return statusSortOrder
            }

            val list = if (filter is ArticleFilter.Today) "today" else "all"

            return preferenceStore.getEnum(
                "article_list_sort_order_unread_$list",
                statusSortOrder.get()
            )
        }

        /** Also follows the order set for the status, which applies until the list has its own. */
        fun sortOrderChanges(filter: ArticleFilter): Flow<SortOrder> {
            return combine(
                getSortOrder(filter.status).changes(),
                getSortOrder(filter).changes(),
            ) { _, _ -> getSortOrder(filter).get() }.distinctUntilChanged()
        }

        private val legacySortOrder: Preference<SortOrder>
            get() = preferenceStore.getEnum(
                "article_list_sort_order",
                SortOrder.default
            )

        val showFeedName: Preference<Boolean>
            get() = preferenceStore.getBoolean("article_display_feed_name", true)

        val showFeedIcons: Preference<Boolean>
            get() = preferenceStore.getBoolean("article_display_feed_icons", true)

        val showSummary: Preference<Boolean>
            get() = preferenceStore.getBoolean("article_display_show_summary", true)

        val imagePreview: Preference<ImagePreview>
            get() = preferenceStore.getEnum("article_display_image_preview", ImagePreview.default)

        val shortenTitles: Preference<Boolean>
            get() = preferenceStore.getBoolean("article_display_shorten_titles", true)

        val fontScale: Preference<ArticleListFontScale>
            get() = preferenceStore.getEnum(
                "article_display_font_scale",
                ArticleListFontScale.default
            )

        val markReadButtonPosition: Preference<MarkReadPosition>
            get() = preferenceStore.getEnum(
                "article_list_mark_read_position",
                MarkReadPosition.default
            )

        val swipeStart: Preference<RowSwipeOption>
            get() = preferenceStore.getEnum("article_list_swipe_start", RowSwipeOption.default)

        val swipeEnd: Preference<RowSwipeOption>
            get() = preferenceStore.getEnum("article_list_swipe_end", RowSwipeOption.default)

        val swipeBottom: Preference<ArticleListVerticalSwipe>
            get() = preferenceStore.getEnum(
                "article_list_swipe_bottom",
                ArticleListVerticalSwipe.default
            )

        val confirmMarkAllRead: Preference<Boolean>
            get() = preferenceStore.getBoolean("article_list_confirm_mark_all_read", true)

        val afterReadAllBehavior: Preference<AfterReadAllBehavior>
            get() = preferenceStore.getEnum(
                "after_read_all_behavior",
                AfterReadAllBehavior.default
            )

        val markReadOnScroll: Preference<Boolean>
            get() = preferenceStore.getBoolean("article_list_mark_read_on_scroll", false)

    }
}

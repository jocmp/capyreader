package com.jocmp.capy

import com.jocmp.capy.accounts.Source
import com.jocmp.capy.common.TimeHelpers
import com.jocmp.capy.preferences.Preference
import com.jocmp.capy.preferences.PreferenceStore
import com.jocmp.capy.preferences.getEnum
import java.time.ZonedDateTime

class AccountPreferences(
    private val store: PreferenceStore,
) {
    val source: Preference<Source>
        get() = store.getEnum("source", Source.LOCAL)

    val username: Preference<String>
        get() = store.getString("username", "")

    val url: Preference<String>
        get() = store.getString("api_url", "")

    val clientCertAlias: Preference<String>
        get() = store.getString("client_cert_alias", "")

    val password: Preference<String>
        get() = store.getString("password", "")

    val filterKeywords: Preference<Set<String>>
        get() = store.getStringSet("keyword_blocklist")

    val canSaveArticleExternally: Preference<Boolean>
        get() = store.getBoolean("can_save_article_externally", false)

    val serverVersion: Preference<String>
        get() = store.getString("server_version", "")

    val lastRefreshedAt: Preference<Long>
        get() = store.getLong("last_refreshed_at", 0L)

    /** The length of time chosen in the retired "Keep read articles" setting. */
    internal val legacyAutoDelete: Preference<String>
        get() = store.getString("auto_delete_articles", "")

    /** Articles published before this were deleted as read under a shorter retention, or 0. */
    internal val readBefore: Preference<Long>
        get() = store.getLong("read_before", 0L)

    /** Epoch seconds of the first background refresh in a row that couldn't reach the server */
    val unreachableSince: Preference<Long>
        get() = store.getLong("unreachable_since", 0L)

    val unreachableAttempts: Preference<Int>
        get() = store.getInt("unreachable_attempts", 0)

    val unreachableNotified: Preference<Boolean>
        get() = store.getBoolean("unreachable_notified", false)

    suspend fun touchLastRefreshedAt(at: ZonedDateTime = TimeHelpers.nowUTC()) {
        lastRefreshedAt.set(at.toEpochSecond())
    }
}

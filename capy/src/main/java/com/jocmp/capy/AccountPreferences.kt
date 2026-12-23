package com.jocmp.capy

import com.jocmp.capy.accounts.AutoDelete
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

    val autoDelete: Preference<AutoDelete>
        get() = store.getEnum("auto_delete_articles", AutoDelete.default)

    val filterKeywords: Preference<Set<String>>
        get() = store.getStringSet("keyword_blocklist")

    val canSaveArticleExternally: Preference<Boolean>
        get() = store.getBoolean("can_save_article_externally", false)

    val serverVersion: Preference<String>
        get() = store.getString("server_version", "")

    val lastRefreshedAt: Preference<Long>
        get() = store.getLong("last_refreshed_at", 0L)

    /** Epoch seconds of the first background refresh in a row that couldn't reach the server */
    val unreachableSince: Preference<Long>
        get() = store.getLong("unreachable_since", 0L)

    val unreachableAttempts: Preference<Int>
        get() = store.getInt("unreachable_attempts", 0)

    val unreachableNotified: Preference<Boolean>
        get() = store.getBoolean("unreachable_notified", false)

    /** Whether background refreshes have failed for long enough to tell the user */
    val serverUnreachable: Preference<Boolean>
        get() = store.getBoolean("server_unreachable", false)

    suspend fun touchLastRefreshedAt(at: ZonedDateTime = TimeHelpers.nowUTC()) {
        lastRefreshedAt.set(at.toEpochSecond())
    }
}

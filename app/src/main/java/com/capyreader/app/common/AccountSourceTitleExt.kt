package com.capyreader.app.common

import android.content.Context
import com.capyreader.app.R
import com.jocmp.capy.accounts.Source

val Source.titleKey: Int
    get() = when (this) {
        Source.FEEDBIN -> R.string.account_source_feedbin
        Source.FRESHRSS -> R.string.account_source_freshrss
        Source.LOCAL -> R.string.account_source_local
        Source.MINIFLUX, Source.MINIFLUX_TOKEN -> R.string.account_source_miniflux
        Source.READER -> R.string.account_source_reader
    }

fun Source.unreachableTitle(context: Context) =
    context.getString(R.string.sync_failure_title, context.getString(titleKey))

package com.jocmp.minifluxclient

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class EntryIDResultSet(
    val total: Int,
    val entry_ids: List<Long>?,
)

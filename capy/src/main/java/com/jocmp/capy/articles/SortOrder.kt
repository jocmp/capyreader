package com.jocmp.capy.articles

enum class SortOrder  {
    NEWEST_FIRST,
    OLDEST_FIRST,

    /** Grouped by feed, fewest posts first. Newest first where [com.jocmp.capy.ArticleFilter.canCurate] is false. */
    CURATED;

    companion object {
        val default = NEWEST_FIRST
    }
}

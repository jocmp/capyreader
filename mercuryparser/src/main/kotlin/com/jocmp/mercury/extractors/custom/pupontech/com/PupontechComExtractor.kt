package com.jocmp.mercury.extractors.custom.pupontech.com

import com.jocmp.mercury.extractors.extractor

val PupontechComExtractor =
    extractor("pupontech.com") {
        title { attr("meta[name=\"og:title\"]", "value") }

        author { attr("meta[name=\"twitter:data1\"]", "value") }

        datePublished { attr("meta[name=\"article:published_time\"]", "value") }

        dek { attr("meta[name=\"og:description\"]", "value") }

        leadImageUrl { attr("meta[name=\"og:image\"]", "value") }

        content {
            compound("article .single-media", "article .single-content")
            selectors("article .single-content")

            // Low-resolution placeholder behind the hero image
            clean(".blur-img")
        }
    }

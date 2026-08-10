package com.forgeandfable.ui.screens.sources

import com.forgeandfable.data.local.entity.ScraperConfigEntity

/** Validated scraper configuration awaiting an explicit save decision. */
data class SourceImportPreview(
    val config: ScraperConfigEntity,
) {
    val name: String = config.name
    val description: String = config.description
    val sourceUrl: String? = config.sourceUrl
}

package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity

data class MetadataEditForm(
    val title: String = "",
    val author: String = "",
    val narrator: String = "",
    val language: String = "",
    val abridged: Boolean? = null,
    val edition: String = "",
    val description: String = "",
    val seriesName: String = "",
    val seriesNumber: String = "",
)

data class MetadataEditValidationResult(
    val metadata: EditableBookMetadata? = null,
    val error: String? = null,
) {
    val isValid: Boolean = metadata != null && error == null
}

data class EditableBookMetadata(
    val title: String,
    val author: String,
    val narrator: String,
    val language: String,
    val abridged: Boolean?,
    val edition: String,
    val description: String,
    val seriesName: String,
    val seriesNumber: Double?,
)

object MetadataEditMapper {

    fun fromItem(item: LibraryItemEntity): MetadataEditForm =
        MetadataEditForm(
            title = item.title,
            author = item.author,
            narrator = item.narrator,
            language = item.language,
            abridged = item.abridged,
            edition = item.edition,
            description = item.description,
            seriesName = item.seriesName,
            seriesNumber = item.seriesNumber?.formatSeriesNumber().orEmpty(),
        )

    fun validate(form: MetadataEditForm): MetadataEditValidationResult {
        val title = form.title.trim()
        if (title.isBlank()) {
            return MetadataEditValidationResult(error = "Title is required.")
        }

        val author = form.author.trim()
        if (author.isBlank()) {
            return MetadataEditValidationResult(error = "Author is required.")
        }

        val seriesName = form.seriesName.trim()
        val seriesNumberText = form.seriesNumber.trim()
        val seriesNumber = if (seriesNumberText.isBlank()) {
            null
        } else {
            seriesNumberText.toDoubleOrNull()?.takeIf { it > 0.0 }
                ?: return MetadataEditValidationResult(error = "Series number must be a positive number.")
        }

        if (seriesName.isBlank() && seriesNumber != null) {
            return MetadataEditValidationResult(error = "Add a series name before setting a number.")
        }

        return MetadataEditValidationResult(
            metadata = EditableBookMetadata(
                title = title,
                author = author,
                narrator = normalizePeople(form.narrator),
                language = form.language.trim(),
                abridged = form.abridged,
                edition = form.edition.trim(),
                description = form.description.trim(),
                seriesName = seriesName,
                seriesNumber = seriesNumber,
            ),
        )
    }
}

fun normalizePeople(value: String): String = value
    .split(',', ';', '\n')
    .map(String::trim)
    .filter(String::isNotBlank)
    .distinctBy(String::lowercase)
    .joinToString(", ")

fun Double.formatSeriesNumber(): String =
    if (this % 1.0 == 0.0) {
        toLong().toString()
    } else {
        toString().trimEnd('0').trimEnd('.')
    }

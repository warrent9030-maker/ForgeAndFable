package com.forgeandfable.data.repository

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.MediaType
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GenreRepository @Inject constructor(
    private val openLibraryRepository: OpenLibraryRepository,
    private val audibleRepository: AudibleRepository,
) {
    suspend fun fetchAllGenres(): Result<List<GenreItem>> = runCatching {
        val audibleGenres = audibleRepository.fetchPopularGenres(limit = 40).getOrElse { emptyList() }
        (CURATED_SUBJECTS + audibleGenres)
            .map { normalizeGenreLabel(it) }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
            .map { label ->
                GenreItem(
                    label = label,
                    subject = label.toOpenLibrarySubject(),
                    icon = genreIconFor(label),
                )
            }
    }

    suspend fun browseGenre(
        genre: String,
        limit: Int,
        offset: Int,
        mediaType: MediaType = MediaType.EBOOK,
    ): Result<List<LibraryItemEntity>> =
        when (mediaType) {
            MediaType.AUDIOBOOK -> audibleRepository.search(
                query = genre.toGenreSearchQuery(),
            ).map { items ->
                items.drop(offset).take(limit)
            }

            MediaType.EBOOK -> openLibraryRepository.browseBySubject(
                subject = genre.toOpenLibrarySubject(),
                limit = limit,
                offset = offset,
                mediaType = MediaType.EBOOK,
            )
        }

    companion object {
        val fallbackGenres: List<GenreItem> =
            CURATED_SUBJECTS.take(12).map { label ->
                GenreItem(
                    label = label,
                    subject = label.toOpenLibrarySubject(),
                    icon = genreIconFor(label),
                )
            }
    }
}

data class GenreItem(
    val label: String,
    val subject: String,
    val icon: String,
)

private val CURATED_SUBJECTS = listOf(
    "Fantasy",
    "Science Fiction",
    "Mystery",
    "Romance",
    "Horror",
    "Thriller",
    "Historical Fiction",
    "Biography",
    "Young Adult",
    "Children",
    "Adventure",
    "Classics",
    "Literary Fiction",
    "Poetry",
    "Drama",
    "History",
    "Science",
    "Philosophy",
    "Religion",
    "Comics",
    "Humor",
    "Travel",
    "Cooking",
    "Art",
)

private fun normalizeGenreLabel(value: String): String =
    value.replace("_", " ")
        .split(" ")
        .filter { it.isNotBlank() }
        .joinToString(" ") { word ->
            word.lowercase().replaceFirstChar { char -> char.titlecase() }
        }

private fun String.toOpenLibrarySubject(): String =
    trim()
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')

private fun String.toGenreSearchQuery(): String =
    trim()
        .replace(Regex("[_\\s]+"), " ")

private fun genreIconFor(label: String): String {
    val normalized = label.lowercase()
    return when {
        "fantasy" in normalized -> "F"
        "science fiction" in normalized || normalized == "sci fi" || normalized == "sci-fi" -> "SF"
        "mystery" in normalized -> "M"
        "romance" in normalized -> "R"
        "horror" in normalized -> "H"
        "thriller" in normalized -> "T"
        "historical" in normalized || "history" in normalized -> "HI"
        "biography" in normalized || "memoir" in normalized -> "B"
        "young adult" in normalized -> "YA"
        "children" in normalized -> "K"
        "adventure" in normalized -> "A"
        "classic" in normalized -> "C"
        "poetry" in normalized -> "P"
        "drama" in normalized -> "D"
        "science" in normalized -> "SC"
        "philosophy" in normalized -> "PH"
        "religion" in normalized -> "RL"
        "comic" in normalized || "graphic" in normalized -> "GN"
        "humor" in normalized || "comedy" in normalized -> "HU"
        "travel" in normalized -> "TR"
        "cooking" in normalized || "food" in normalized -> "CO"
        "art" in normalized -> "AR"
        else -> "BK"
    }
}

package com.forgeandfable.data.repository

import android.text.Html
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.OpenLibraryApi
import com.forgeandfable.data.remote.model.OpenLibrarySearchResult
import com.forgeandfable.data.remote.model.OpenLibrarySubjectWork
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.search.BookSearchRanking
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Wraps [OpenLibraryApi] and maps responses to [LibraryItemEntity]
 * records tagged with [ContentSource.OPEN_LIBRARY].
 */
class OpenLibraryRepository internal constructor(
    private val openLibraryApi: OpenLibraryApi,
    /** Ranking is CPU work; callers such as Discover search from the main thread. */
    private val rankingDispatcher: CoroutineDispatcher,
    private val scoreResult: (OpenLibrarySearchResult, String, Set<String>) -> Int,
) {
    constructor(
        openLibraryApi: OpenLibraryApi,
        rankingDispatcher: CoroutineDispatcher = Dispatchers.Default,
    ) : this(openLibraryApi, rankingDispatcher, ::openLibraryQualityScore)

    /**
     * Search Open Library by title and optional author.
     * Optionally fetches descriptions from the works endpoint (one
     * additional HTTP call per result).
     */
    suspend fun search(
        query: String,
        author: String? = null,
        fetchDescriptions: Boolean = false,
    ): Result<List<LibraryItemEntity>> = runCatching {
        val results = openLibraryApi.search(query, author).getOrThrow()

        val ranked = withContext(rankingDispatcher) {
            rankOpenLibraryResultsForSearch(query, results, scoreResult)
        }.map { result ->
            if (fetchDescriptions && result.workKey != null) {
                result.copy(
                    description = openLibraryApi.fetchDescription(result.workKey)
                        ?: result.description,
                )
            } else {
                result
            }
        }
        withContext(rankingDispatcher) { mapOpenLibrarySearchResultsToLibraryItems(ranked) }
    }

    /** Trending ebooks via Open Library search sort=trending. */
    suspend fun fetchTrending(
        limit: Int = 20,
        subject: String? = null,
    ): Result<List<LibraryItemEntity>> = runCatching {
        val query = subject?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { "subject:${it.replace(' ', '_')} language:eng" }
            ?: "language:eng"
        val results = openLibraryApi.search(
            query = query,
            sort = "trending",
            limit = limit,
        ).getOrThrow()
        mapOpenLibrarySearchResultsToLibraryItems(results)
    }

    /** Recently published ebooks via Open Library search sort=new. */
    suspend fun fetchNew(
        limit: Int = 12,
        subject: String? = null,
    ): Result<List<LibraryItemEntity>> = runCatching {
        val query = subject?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { "subject:${it.replace(' ', '_')} language:eng" }
            ?: "language:eng"
        val results = openLibraryApi.search(
            query = query,
            sort = "new",
            limit = limit,
        ).getOrThrow()
        mapOpenLibrarySearchResultsToLibraryItems(results)
    }

    /** Highly rated ebooks via Open Library search sort=rating. */
    suspend fun fetchHighlyRated(
        limit: Int = 12,
        subject: String? = null,
    ): Result<List<LibraryItemEntity>> = runCatching {
        val query = subject?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { "subject:${it.replace(' ', '_')} language:eng" }
            ?: "language:eng"
        val results = openLibraryApi.search(
            query = query,
            sort = "rating",
            limit = limit,
        ).getOrThrow()
        mapOpenLibrarySearchResultsToLibraryItems(results)
    }

    suspend fun browseBySubject(
        subject: String,
        limit: Int,
        offset: Int,
        mediaType: MediaType = MediaType.EBOOK,
    ): Result<List<LibraryItemEntity>> = runCatching {
        val response = openLibraryApi.browseSubject(subject, limit, offset).getOrThrow()
        mapOpenLibrarySubjectWorks(subject, response.works.orEmpty(), mediaType)
    }
}

internal fun mapOpenLibrarySearchResultsToLibraryItems(
    results: List<OpenLibrarySearchResult>,
): List<LibraryItemEntity> =
    results
        .filter { it.title.isNotBlank() }
        .map { result ->
            LibraryItemEntity(
                title = result.title,
                author = result.author ?: "Unknown Author",
                description = result.description?.stripHtml().orEmpty(),
                genres = result.subjects.joinToGenreString(),
                coverUrl = result.coverUrl,
                mediaType = MediaType.EBOOK,
                format = MediaFormat.EPUB,
                source = ContentSource.OPEN_LIBRARY,
                sourceId = result.openLibrarySourceId(),
                remoteUrl = result.coverUrl,
            )
        }

internal fun mapOpenLibrarySubjectWorks(
    subject: String,
    works: List<OpenLibrarySubjectWork>,
    mediaType: MediaType = MediaType.EBOOK,
): List<LibraryItemEntity> =
    works
        .filter { it.title.isNotBlank() }
        .sortedWith(openLibrarySubjectQualityComparator())
        .map { work ->
            LibraryItemEntity(
                title = work.title,
                author = work.authors
                    ?.mapNotNull { it.name.trim().takeIf(String::isNotBlank) }
                    ?.joinToString(", ")
                    ?.takeIf(String::isNotBlank)
                    ?: "Unknown Author",
                genres = (work.subject.orEmpty() + subject).joinToGenreString(),
                coverUrl = when {
                    !work.coverEditionKey.isNullOrBlank() ->
                        "https://covers.openlibrary.org/b/OLID/${work.coverEditionKey}-L.jpg"
                    work.coverId != null && work.coverId > 0 ->
                        "https://covers.openlibrary.org/b/id/${work.coverId}-L.jpg"
                    else -> null
                },
                mediaType = mediaType,
                format = if (mediaType == MediaType.AUDIOBOOK) MediaFormat.M4B else MediaFormat.EPUB,
                source = ContentSource.OPEN_LIBRARY,
                sourceId = work.key.substringAfterLast("/").ifBlank { work.title },
                pageCount = 0,
                remoteUrl = work.key.takeIf { it.isNotBlank() }?.let { "https://openlibrary.org$it" },
            )
        }

private fun openLibrarySubjectQualityComparator(): Comparator<OpenLibrarySubjectWork> =
    compareByDescending<OpenLibrarySubjectWork> {
        listOf(
            if (!it.coverEditionKey.isNullOrBlank() || it.coverId != null) 50 else 0,
            if (!it.authors.isNullOrEmpty()) 25 else 0,
            if (!it.subject.isNullOrEmpty()) 20 else 0,
            if (it.hasFullText == true) 15 else 0,
            if (it.publicScan == true) 12 else 0,
            if (!it.internetArchiveIds.isNullOrEmpty()) 10 else 0,
            (it.editionCount ?: 0).coerceAtMost(50),
            (it.ebookCount ?: 0).coerceAtMost(25),
        ).sum()
    }.thenBy { it.title.normalizedForBookSearch() }

private fun List<String>.joinToGenreString(): String =
    asSequence()
        .map { it.replace("_", " ").trim() }
        .filter { it.isNotBlank() }
        .distinctBy { it.lowercase() }
        .take(20)
        .joinToString(", ")

internal fun rankOpenLibraryResultsForSearch(
    query: String,
    results: List<OpenLibrarySearchResult>,
    scoreResult: (OpenLibrarySearchResult, String, Set<String>) -> Int = ::openLibraryQualityScore,
): List<OpenLibrarySearchResult> {
    val organizedResults = organizeOpenLibraryResultsForSearch(query, results)
    val dominantAuthors = BookSearchRanking.inferDominantAuthors(
        query = query,
        candidates = organizedResults.map {
            BookSearchRanking.AuthorEvidence(
                title = it.title,
                author = it.author,
                editionCount = it.editionCount,
                ebookCount = it.ebookCount,
            )
        },
    )
    // Each score and sort key is computed once up front. Computing them inside
    // the comparator ran every regex O(n log n) times and blocked the UI (WAR-46).
    return organizedResults
        .map { result ->
            RankedOpenLibraryResult(
                result = result,
                score = scoreResult(result, query, dominantAuthors),
                titleKey = result.title.normalizedForBookSearch(),
            )
        }
        .sortedWith(compareByDescending<RankedOpenLibraryResult> { it.score }.thenBy { it.titleKey })
        .map { it.result }
}

private class RankedOpenLibraryResult(
    val result: OpenLibrarySearchResult,
    val score: Int,
    val titleKey: String,
)

internal fun OpenLibrarySearchResult.openLibrarySourceId(): String =
    editionKey
        ?: workKey?.substringAfterLast("/")
        ?: title

private fun organizeOpenLibraryResultsForSearch(
    query: String,
    results: List<OpenLibrarySearchResult>,
): List<OpenLibrarySearchResult> {
    if (results.size < 2) return results
    if (BookSearchRanking.queryAsksForSecondaryIntent(query)) return results

    return results
        .groupBy { it.workClusterKey() }
        .values
        .map { cluster ->
            if (cluster.size == 1) {
                cluster.first()
            } else {
                cluster.maxWithOrNull(openLibraryRepresentativeComparator(query)) ?: cluster.first()
            }
        }
}

private fun OpenLibrarySearchResult.workClusterKey(): String {
    val workKey = workKey?.takeIf { it.isNotBlank() }
    if (workKey != null) return "work:$workKey"

    val normalizedTitle = BookSearchRanking.normalize(title)
    val normalizedAuthor = BookSearchRanking.normalize(author.orEmpty())
    if (normalizedTitle.isNotBlank() && normalizedAuthor.isNotBlank()) {
        return "title-author:$normalizedTitle:$normalizedAuthor"
    }

    return "title:$normalizedTitle"
}

private fun openLibraryRepresentativeComparator(
    query: String,
): Comparator<OpenLibrarySearchResult> {
    // Scored once per result, not once per comparison.
    val scores = HashMap<OpenLibrarySearchResult, Int>()
    return compareBy<OpenLibrarySearchResult> {
        scores.getOrPut(it) { openLibraryRepresentativeScore(query, it) }
    }.thenBy {
        // Prefer stable work identifiers over edition-only placeholders inside a cluster.
        !it.workKey.isNullOrBlank()
    }.thenBy {
        it.title.normalizedForBookSearch()
    }
}

private fun openLibraryRepresentativeScore(
    query: String,
    result: OpenLibrarySearchResult,
): Int {
    val normalizedQuery = BookSearchRanking.comparableQueryForTitle(query, result.title)
    val title = BookSearchRanking.comparableTitleForQuery(query, result.title)
    val hasEnglishLanguage = result.languages.any { it.equals("eng", ignoreCase = true) }
    val hasOnlyNonEnglishLanguages = result.languages.isNotEmpty() && !hasEnglishLanguage

    return listOf(
        if (title == normalizedQuery) 70 else 0,
        if (title.startsWith(normalizedQuery)) 45 else 0,
        if (BookSearchRanking.containsAllQueryTokens(title, normalizedQuery)) 35 else 0,
        if (!result.coverUrl.isNullOrBlank()) 35 else 0,
        if (!result.author.isNullOrBlank()) 20 else 0,
        if (hasEnglishLanguage) 25 else 0,
        if (result.hasFullText) 25 else 0,
        if (result.publicScan) 20 else 0,
        if (!result.lendingIdentifier.isNullOrBlank()) 15 else 0,
        if (result.internetArchiveIds.isNotEmpty()) 15 else 0,
        result.editionCount.coerceAtMost(40),
        result.ebookCount.coerceAtMost(25),
        -if (hasOnlyNonEnglishLanguages) 35 else 0,
        -BookSearchRanking.translationPenalty(query, result.title),
        -BookSearchRanking.secondaryResultPenalty(
            query,
            result.title,
            result.author,
            result.publisher,
            result.description,
        ),
    ).sum()
}

internal fun openLibraryQualityScore(
    result: OpenLibrarySearchResult,
    query: String,
    dominantAuthors: Set<String>,
): Int {
    val normalizedQuery = BookSearchRanking.comparableQueryForTitle(query, result.title)
    val title = BookSearchRanking.comparableTitleForQuery(query, result.title)
    val secondaryPenalty = BookSearchRanking.secondaryResultPenalty(
        query,
        result.title,
        result.author,
        result.publisher,
        result.description,
    )
    val dominantAuthorBoost = BookSearchRanking.dominantAuthorBoost(result.author, dominantAuthors)
    val missingQueryTitlePenalty = BookSearchRanking.missingQueryTitlePenalty(query, result.title)
    val isExactPrimaryTitle = title == normalizedQuery &&
        secondaryPenalty == 0 &&
        (dominantAuthors.isEmpty() || dominantAuthorBoost > 0)
    return listOf(
        BookSearchRanking.canonicalSeriesBoost(query, result.title, result.author),
        dominantAuthorBoost,
        BookSearchRanking.requestedSecondaryIntentBoost(
            query,
            result.title,
            result.author,
            result.publisher,
            result.description,
            result.subjects.joinToString(" "),
        ),
        if (isExactPrimaryTitle) 260 else if (title == normalizedQuery) 90 else 0,
        if (title.startsWith(normalizedQuery)) 60 else 0,
        if (title.contains(normalizedQuery)) 40 else 0,
        if (BookSearchRanking.containsAllQueryTokens(title, normalizedQuery)) 35 else 0,
        BookSearchRanking.likelyNovelBoost(
            query = query,
            title = result.title,
            author = result.author,
            editionCount = result.editionCount,
            ebookCount = result.ebookCount,
            dominantAuthors = dominantAuthors,
        ),
        if (!result.coverUrl.isNullOrBlank()) 50 else 0,
        if (result.languages.any { it.equals("eng", ignoreCase = true) }) 18 else 0,
        if (
            result.languages.isNotEmpty() &&
            result.languages.none { it.equals("eng", ignoreCase = true) }
        ) -30 else 0,
        if (result.hasFullText) 18 else 0,
        if (result.publicScan) 14 else 0,
        if (!result.lendingIdentifier.isNullOrBlank()) 10 else 0,
        if (result.internetArchiveIds.isNotEmpty()) 10 else 0,
        result.editionCount.coerceAtMost(75),
        result.ebookCount.coerceAtMost(25),
        -BookSearchRanking.broadSeriesTitlePenalty(query, result.title),
        -BookSearchRanking.translationPenalty(query, result.title),
        -missingQueryTitlePenalty.coerceAtMost(
            if (dominantAuthorBoost > 0) 45 else 140,
        ),
        -BookSearchRanking.dominantAuthorMismatchPenalty(
            query = query,
            title = result.title,
            author = result.author,
            dominantAuthors = dominantAuthors,
        ),
        -secondaryPenalty,
    ).sum()
}

private fun String.stripHtml(): String {
    return Html.fromHtml(this, Html.FROM_HTML_MODE_LEGACY).toString().trim()
}

private fun String.normalizedForBookSearch(): String =
    BookSearchRanking.normalize(this)

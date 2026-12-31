package io.github.damienjacinto.fs11

/** A site with titles to list, search and play: [Site], or [AnimeSama] on the anime side. */
interface Catalog {
    val origin: String

    /** One page of a list; the first one is number 1. */
    fun titles(category: Category, filter: Filter?, order: Order, page: Int): TitlePage

    /** One page of search results. */
    fun search(query: String, page: Int): TitlePage

    fun details(id: String): Details

    /** The episodes of a season that can be played, by version, in order. */
    fun episodes(id: String): Map<Version, List<Episode>>

    /** Every season of a series, [title] included, in order. */
    fun seasons(title: Title): List<Title>

    /** The season that goes on after [season], or null. */
    fun seasonAfter(season: Title): Title?

    /** The page of a player, from what an [Episode] has for it. */
    fun embedPage(embed: String): String = embed

    /**
     * What follows an episode: the next one of its [season] or, after the last
     * one, the first of the next season. Only in the same [version], and never
     * past an episode or a season that is missing.
     */
    fun next(season: Title, version: Version, episode: Int): Pair<Title, Episode>? {
        val episodes = episodes(season.id)
        episodes[version].orEmpty().find { it.number == episode + 1 }?.let { return season to it }
        if (episodes.values.flatten().any { it.number > episode }) return null
        val nextSeason = seasonAfter(season) ?: return null
        val first = episodes(nextSeason.id)[version]?.firstOrNull() ?: return null
        return nextSeason to first
    }
}

/** Gives a [Catalog], whose address may first have to be found. */
interface CatalogSource {
    suspend fun get(): Catalog

    /** It stopped answering: find its address again next time. */
    suspend fun forget()
}

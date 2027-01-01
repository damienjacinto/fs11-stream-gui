package io.github.damienjacinto.fs11

import java.text.Normalizer

private const val PREFIX = "ex:"
private const val PER_PAGE = 18

internal val Title.isExample: Boolean get() = id.startsWith(PREFIX)

/** What to show as its poster: an address, or a picture of the app. */
internal val Title.image: Any? get() = if (isExample) Examples.picture(id) else poster

/**
 * The titles of the Children side. They are made up, until this side has a site:
 * nothing here can be played. The desktop app has the same ones, in children.js.
 */
object Examples : Catalog, CatalogSource {
    /** [picture] is one of those of the profiles. */
    private class Example(val picture: String, val film: String, val series: String, val seasons: Int)

    val GENRES = listOf(Genre.ADVENTURE, Genre.COMEDY, Genre.FANTASY, Genre.SCIENCE_FICTION)
    private val GENRE_NAMES = listOf("Aventure", "Comédie", "Fantastique", "Science-fiction")

    private val ALL = listOf(
        Example("fox", "Filou et la forêt de verre", "Filou le renardeau", 3),
        Example("panda", "Bao cherche la lune", "Bao et compagnie", 2),
        Example("robot", "Boulon, robot presque parfait", "Boulon répare tout", 2),
        Example("astronaut", "Mila sur la planète molle", "Mila des étoiles", 3),
        Example("cat", "Moustache prend le large", "Moustache mène l'enquête", 1),
        Example("ninja", "Le Petit Ninja étourdi", "L'École des petits ninjas", 2),
        Example("alien", "Zoup a raté son bus", "Zoup, voisin de l'espace", 1),
        Example("ghost", "Le Fantôme qui avait peur du noir", "Bouh et ses amis", 2),
        Example("monster", "Gribouille sous le lit", "Gribouille et les monstres polis", 1),
        Example("unicorn", "Perle et l'arc-en-ciel perdu", "Les Galops de Perle", 2),
        Example("dinosaur", "Dino Dodo se réveille", "Dino Dodo", 3),
        Example("shark", "Croquette, requin végétarien", "Croquette au fond de l'eau", 1),
        Example("owl", "La Nuit blanche de madame Hulotte", "Hulotte raconte", 2),
        Example("penguin", "Glaçon part au soleil", "Glaçon et la banquise", 1),
        Example("lion", "Le Lion qui chuchotait", "La Savane de Léo Miel", 2),
        Example("pirate", "Capitaine Biscotte", "Les Pirates du bac à sable", 3),
        Example("wizard", "Abracadabric et le chapeau trop grand", "Abracadabric", 1),
        Example("popcorn", "Pop s'envole", "Pop fait son cinéma", 1),
        Example("frog", "Rainette et le nénuphar volant", "La Mare aux secrets", 2),
        Example("octopus", "Huit bras pour un gâteau", "Tentaculine en cuisine", 1),
    )
    private val EPISODES = listOf(
        "Le Grand Départ",
        "La Cabane secrète",
        "Un ami de plus",
        "Le Goûter mystère",
        "Tempête en vue",
        "La Course folle",
        "Le Trésor",
        "La Fête",
    )
    private val FILMS = ALL.map { Title(PREFIX + it.picture, it.film, poster = null, isSeries = false) }

    // As the lists of the other sides: one entry for each season, the last one first
    private val SEASONS = (3 downTo 1).flatMap { number -> ALL.filter { it.seasons >= number }.map { season(it, number) } }

    fun picture(id: String) = ProfileIcon.entries.find { it.name.lowercase() == picturedBy(id) }?.picture

    private fun picturedBy(id: String) = id.removePrefix(PREFIX).substringBefore('/')

    private fun season(example: Example, number: Int) =
        Title("$PREFIX${example.picture}/$number", "${example.series} - Saison $number", poster = null, isSeries = true)

    private fun index(id: String) = ALL.indexOfFirst { it.picture == picturedBy(id) }

    /** The places of its genres in [GENRES]. */
    private fun genres(index: Int) = setOf(index % 4, (index + 1 + index % 3) % 4)

    override val origin = ""
    override suspend fun get() = this
    override suspend fun forget() = Unit

    override fun titles(category: Category, filter: Filter?, order: Order, page: Int): TitlePage {
        // Always the same ones, but not in the same order
        val step = when (order) {
            Order.NEWEST -> 1
            Order.TOP_RATED -> 7
            Order.MOST_WATCHED -> 11
        }
        val all = if (category.isSeries) SEASONS else FILMS
        val sorted = all.withIndex().sortedBy { it.index * step % 37 }.map { it.value }
        val wanted = GENRES.indexOf(filter)
        return page(sorted.filter { filter == null || wanted in genres(index(it.id)) }, page)
    }

    override fun search(query: String, page: Int) = page((FILMS + SEASONS).filter { simplify(query) in simplify(it.name) }, page)

    private fun page(titles: List<Title>, page: Int) =
        TitlePage(titles.drop((page - 1) * PER_PAGE).take(PER_PAGE), hasMore = titles.size > page * PER_PAGE)

    private fun simplify(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase()

    override fun details(id: String): Details {
        val index = index(id)
        return Details(
            description = "Exemple : ce dessin animé n'existe pas. Il montre à quoi ressemble ce côté de l'application.",
            year = "${2016 + index % 10}",
            length = if ('/' in id) "" else "1h ${10 + index}min",
            minimumAge = if (index % 2 == 0) "3" else "6",
            genres = genres(index).joinToString { GENRE_NAMES[it] },
            director = "",
            cast = "",
        )
    }

    override fun episodes(id: String): Map<Version, List<Episode>> {
        val shift = id.substringAfter('/').toInt() + index(id)
        return mapOf(Version.VF to EPISODES.indices.map { Episode(it + 1, EPISODES[(it + shift) % EPISODES.size], emptyMap()) })
    }

    override fun seasons(title: Title): List<Title> = ALL[index(title.id)].let { example -> (1..example.seasons).map { season(example, it) } }

    override fun seasonAfter(season: Title): Title? = seasons(season).let { it.getOrNull(it.indexOf(season) + 1) }
}

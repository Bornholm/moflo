package org.moflo.core

/**
 * Une chose vraie, vérifiée dans un article de Wikipédia et redite à sa façon.
 * Tout est dans l'application : la raconter ne demande aucun réseau.
 */
class Fact(val id: String, val topic: Topic, private val titles: List<String>, private val texts: List<String>) {
    fun text(l: Lang) = texts[l.ordinal]
    fun title(l: Lang) = titles[l.ordinal].removePrefix(ENGLISH)
    /** L'article d'où elle vient, dans la langue de la personne s'il y existe, sinon en anglais. */
    fun source(l: Lang): String {
        val where = if (titles[l.ordinal].startsWith(ENGLISH)) Lang.EN else l
        return "https://${where.name.lowercase()}.wikipedia.org/wiki/" + java.net.URLEncoder.encode(title(l).replace(' ', '_'), "UTF-8")
    }

    private companion object { const val ENGLISH = "en:" }
}

object Facts {
    /** facts.txt : « SUJET nom | titres fr, en, es | textes fr, en, es », une par ligne. */
    val all: List<Fact> by lazy {
        Facts::class.java.getResource("/facts.txt")!!.readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { l ->
            val p = l.split('|').map { it.trim() }; val (topic, id) = p[0].split(' ')
            Fact(id, Topic.valueOf(topic), p.subList(1, 4), p.subList(4, 7))
        }
    }
    private val byId by lazy { all.associateBy { it.id } }
    fun of(id: String): Fact? = byId[id]
}

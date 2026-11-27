package com.personal.mimusica

import java.text.Normalizer

/** La misma canción encontrada en una o varias apps. */
data class SongGroup(val key: String, val versions: List<Track>) {
    /** Versión que se reproduce al tocar: Spotify > SoundCloud > YouTube. */
    val main: Track get() = versions.minBy { it.source.ordinal }
}

/**
 * Mezcla los resultados de las 3 apps en una sola lista:
 * - intercala por relevancia (1º de cada app, luego 2º de cada app, …)
 * - junta la misma canción de distintas apps en una sola fila
 * Así salen también las canciones que solo existen en una de las apps.
 */
object Merge {
    private val featRegex = Regex("""\s(ft|feat|featuring)\.?\s.*$""", RegexOption.IGNORE_CASE)
    private val noiseRegex = Regex(
        """\([^)]*\)|\[[^\]]*]|\b(official|oficial|video|videoclip|lyrics?|letra|audio|hd|hq|4k|visualizer|mv)\b""",
        RegexOption.IGNORE_CASE,
    )

    private fun norm(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "")
            .replace(featRegex, " ")
            .replace(noiseRegex, " ")
            .replace(Regex("[^a-z0-9]"), "")

    fun key(t: Track): String {
        var title = t.title
        var artist = t.artist
        // En YouTube/SoundCloud el título suele ser "Artista - Canción"
        if (t.source != Source.SPOTIFY && title.contains(" - ")) {
            val parts = title.split(" - ", limit = 2)
            artist = parts[0]; title = parts[1]
        }
        val firstArtist = artist.split(",", "&", " x ", " X ", " y ", " feat", " ft.").first()
            .replace("vevo", "", ignoreCase = true)
            .replace("official", "", ignoreCase = true)
        val nt = norm(title)
        if (nt.isEmpty()) return "${t.source}:${t.ref}"
        return norm(firstArtist) + "|" + nt
    }

    fun interleave(results: Map<Source, List<Track>>): List<SongGroup> {
        val groups = LinkedHashMap<String, MutableList<Track>>()
        val max = results.values.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) for (s in Source.entries) {
            val t = results[s]?.getOrNull(i) ?: continue
            val g = groups.getOrPut(key(t)) { mutableListOf() }
            if (g.none { it.source == t.source }) g.add(t)
        }
        return groups.map { (k, v) -> SongGroup(k, v) }
    }
}

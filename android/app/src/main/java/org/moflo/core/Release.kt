package org.moflo.core

import org.json.JSONException
import org.json.JSONObject

/**
 * Les versions publiées sur GitHub. De la réponse, on ne garde qu'un numéro bien
 * formé : les adresses ouvertes sont toujours construites ici, jamais reçues.
 */
object Release {
    const val SOURCE = "https://github.com/Bornholm/moflo"
    const val LATEST = "https://api.github.com/repos/Bornholm/moflo/releases/latest"
    private val FORM = Regex("(\\d{1,3})\\.(\\d{1,2})\\.(\\d{1,2})")

    private fun rank(version: String): Int? = FORM.matchEntire(version)?.destructured?.let { (a, b, c) -> a.toInt() * 10000 + b.toInt() * 100 + c.toInt() }

    fun newer(version: String, than: String): Boolean {
        return (rank(version) ?: return false) > (rank(than) ?: return false)
    }

    fun file(version: String) = "moflo_$version.apk"
    fun download(version: String) = "$SOURCE/releases/download/v$version/${file(version)}"

    /** Le numéro de la dernière version, si son APK est bien en ligne. */
    fun read(answer: String): String? = try {
        val o = JSONObject(answer)
        val version = o.getString("tag_name").removePrefix("v")
        val files = o.getJSONArray("assets")
        version.takeIf { rank(it) != null && (0 until files.length()).any { i -> files.getJSONObject(i).getString("name") == file(version) } }
    } catch (_: JSONException) { null }
}

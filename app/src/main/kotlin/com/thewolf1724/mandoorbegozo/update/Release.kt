// Mando Orbegozo — Autor: TheWolf1724
package com.thewolf1724.mandoorbegozo.update

import org.json.JSONObject

/** Versión publicada en GitHub. Sin APK verificable solo se puede avisar. */
data class AppRelease(
    val version: String,
    val notes: String,
    val apkUrl: String?,
    val apkSize: Long,
    val apkSha256: String?,
)

/** Lectura y comparación de publicaciones. Sin dependencias de Android para poder probarlo. */
object Releases {
    const val REPOSITORY = "TheWolf1724/Mando_Orbegozo"
    const val API = "https://api.github.com/repos/$REPOSITORY/releases/latest"
    const val PAGE = "https://github.com/$REPOSITORY/releases"
    const val DOWNLOAD_PREFIX = "$PAGE/download/"
    private const val NOTES_CHARS = 600

    /** true si [candidate] es mayor que [current]; un formato raro nunca cuenta como nuevo. */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = parseVersion(candidate) ?: return false
        val b = parseVersion(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun parseVersion(v: String): List<Int>? {
        val parts = v.trim().removePrefix("v").removePrefix("V").substringBefore('-').split('.')
        if (parts.size > 4) return null
        return parts.map { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return null }
    }

    /** Lee la respuesta de la API; nula si no es una publicación válida. */
    fun parse(json: String): AppRelease? {
        val o = JSONObject(json)
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val tag = o.optString("tag_name")
        if (parseVersion(tag) == null) return null
        var url: String? = null
        var size = 0L
        var sha: String? = null
        val assets = o.optJSONArray("assets")
        for (i in 0 until (assets?.length() ?: 0)) {
            val asset = assets?.optJSONObject(i) ?: continue
            val link = asset.optString("browser_download_url")
            // Solo APK del propio repositorio y con la huella que calcula GitHub.
            if (!asset.optString("name").endsWith(".apk") || !link.startsWith(DOWNLOAD_PREFIX)) continue
            val digest = asset.optString("digest").removePrefix("sha256:").lowercase()
            if (!Regex("[0-9a-f]{64}").matches(digest)) continue
            url = link
            size = asset.optLong("size")
            sha = digest
            break
        }
        val notes = o.optString("body").takeIf { it != "null" }.orEmpty()
            .replace("**", "").replace("`", "")
            .lines().map { it.trim().trimStart('#').trim() }.filter { it.isNotEmpty() }
            .joinToString("\n").take(NOTES_CHARS)
        return AppRelease(tag.trim().removePrefix("v").removePrefix("V"), notes, url, size, sha)
    }
}

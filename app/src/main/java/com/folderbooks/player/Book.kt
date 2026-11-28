package com.folderbooks.player

import org.json.JSONArray
import org.json.JSONObject

/** One audio file of a book. [uri] is a SAF document URI. */
data class Track(val uri: String, val title: String)

/**
 * A book = one folder with audio files.
 * [id] is the folder's document URI, which stays stable across rescans.
 */
data class Book(
    val id: String,
    val title: String,
    val tracks: List<Track>,
    val coverUri: String?,
) {
    fun toJson(): JSONObject {
        val arr = JSONArray()
        for (t in tracks) arr.put(JSONObject().put("uri", t.uri).put("title", t.title))
        val o = JSONObject().put("id", id).put("title", title).put("tracks", arr)
        if (coverUri != null) o.put("cover", coverUri)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): Book {
            val arr = o.getJSONArray("tracks")
            val tracks = ArrayList<Track>(arr.length())
            for (i in 0 until arr.length()) {
                val t = arr.getJSONObject(i)
                tracks += Track(t.getString("uri"), t.getString("title"))
            }
            val cover = o.optString("cover", "").ifEmpty { null }
            return Book(o.getString("id"), o.getString("title"), tracks, cover)
        }
    }
}

/** Sorts "2.mp3" before "10.mp3", case-insensitively. */
object NaturalOrder : Comparator<String> {
    private fun Char.isAsciiDigit() = this in '0'..'9'

    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isAsciiDigit() && cb.isAsciiDigit()) {
                val si = i
                while (i < a.length && a[i].isAsciiDigit()) i++
                val sj = j
                while (j < b.length && b[j].isAsciiDigit()) j++
                val na = a.substring(si, i).trimStart('0')
                val nb = b.substring(sj, j).trimStart('0')
                if (na.length != nb.length) return na.length - nb.length
                val c = na.compareTo(nb)
                if (c != 0) return c
            } else {
                val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (c != 0) return c
                i++
                j++
            }
        }
        return (a.length - i) - (b.length - j)
    }
}

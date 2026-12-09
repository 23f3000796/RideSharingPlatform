package com.example.ridesharingapp

import com.google.gson.Gson

/** Recent searches kept on this phone; quick places are the destinations searched most often. */
object History {
    data class Place(val name: String, val lat: Double, val lng: Double)
    data class Search(val from: Place, val to: Place)

    private val gson = Gson()

    private fun load(): List<Search> = LocalPrefs.string("searches")
        ?.let { runCatching { gson.fromJson(it, Array<Search>::class.java).toList() }.getOrNull() }
        .orEmpty()

    fun add(search: Search) = LocalPrefs.putString("searches", gson.toJson((listOf(search) + load()).take(20)))

    fun clearRecent() = LocalPrefs.putString("searches", null)

    fun recent(): List<Search> = load().distinctBy { it.from.name to it.to.name }.take(2)

    fun quickPlaces(): List<Place> = load().map { it.to }
        .groupBy { it.name }.values
        .sortedByDescending { it.size }
        .map { it.first() }
}

package com.travelmate.app.talk

import kotlinx.coroutines.flow.MutableStateFlow

/** One line the user said in this conversation, with its translation. */
data class MyLine(val id: Long, val english: String, val local: String, val lang: String, val timeMillis: Long)

/**
 * What YOU said during the current conversation. Kept in memory only (never written to disk) and
 * cleared whenever the app locks, so nothing you said lingers on the phone.
 */
object SessionChat {
    val mine = MutableStateFlow<List<MyLine>>(emptyList())
    private var next = 1L

    fun add(english: String, local: String, lang: String, now: Long = System.currentTimeMillis()): MyLine {
        val line = MyLine(next++, english, local, lang, now)
        mine.value = mine.value + line
        return line
    }

    fun clear() { mine.value = emptyList() }
}

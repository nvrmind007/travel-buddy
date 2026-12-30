package com.travelmate.app.update

/** Pure rules for "is there a newer version?" (unit tested). A release tag looks like `v0.24.0-36`: the version name, then the build number. */
object UpdateLogic {
    data class Version(val parts: List<Int>, val build: Int)

    private val TAG = Regex("""^[vV]?(\d+(?:\.\d+){0,3})(?:[-+.](\d+))?$""")
    private val TAG_NAME = Regex(""""tag_name"\s*:\s*"([^"]+)"""")
    private val HTML_URL = Regex(""""html_url"\s*:\s*"([^"]+)"""")

    /** Reads a release tag; null when it is not a version (the app then ignores it, never guesses). */
    fun parse(tag: String): Version? {
        val m = TAG.matchEntire(tag.trim()) ?: return null
        return Version(m.groupValues[1].split('.').map { it.toInt() }, m.groupValues[2].toIntOrNull() ?: 0)
    }

    private fun cmp(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    /** True only when [tag] is a clearly newer version than the one installed. */
    fun isNewer(tag: String, installedName: String, installedBuild: Int): Boolean {
        val t = parse(tag) ?: return false
        val cur = parse(installedName) ?: return false
        val c = cmp(t.parts, cur.parts)
        return if (c != 0) c > 0 else t.build > installedBuild
    }

    /** Takes the release tag and page link out of GitHub's "latest release" answer without a JSON library. */
    fun readRelease(json: String): Pair<String, String>? {
        val tag = TAG_NAME.find(json)?.groupValues?.get(1) ?: return null
        val url = HTML_URL.find(json)?.groupValues?.get(1)?.replace("\\/", "/") ?: return null
        return tag to url
    }

    /** The page is only ever opened when it is on this project's own releases page. */
    fun safeUrl(url: String, owner: String, repo: String) = url.startsWith("https://github.com/$owner/$repo/releases/")
}

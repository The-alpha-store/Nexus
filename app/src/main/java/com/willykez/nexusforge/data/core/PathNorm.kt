package com.willykez.nexusforge.data.core

/**
 * Cleans a path the model (or user) typed into a plain relative path. Models say "." for the project root,
 * write "./src/App.kt" or "/src/App.kt", or paste an absolute path; none of those should be an error.
 * ".." segments are deliberately kept so the engines can still reject them as an escape attempt.
 */
object PathNorm {
    /**
     * @param absoluteRoots absolute paths of the project root (e.g. /storage/emulated/0/Download/App); a path
     *        that starts with one of them is made relative to it.
     */
    fun clean(raw: String, vararg absoluteRoots: String): String {
        var p = raw.trim().replace('\\', '/')
        for (root in absoluteRoots) {
            val r = root.trim().replace('\\', '/').trimEnd('/')
            if (r.isEmpty()) continue
            if (p == r) { p = ""; break }
            if (p.startsWith("$r/")) { p = p.removePrefix("$r/"); break }
        }
        return p.split('/').filter { it.isNotEmpty() && it != "." }.joinToString("/")
    }
}

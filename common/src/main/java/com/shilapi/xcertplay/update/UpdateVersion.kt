package com.shilapi.xcertplay.update

internal object UpdateVersion {
    private val TRIPLE = Regex("(\\d+)\\.(\\d+)\\.(\\d+)")

    // "-xpeng.47" in a tag, "-xpeng.47.a0b76a23" in an installed build. It orders XPeng builds of one upstream version.
    private val XPENG_BUILD = Regex("-xpeng\\.(\\d{1,6})(?:\\.|$)")

    private fun xpengBuild(value: String): Int = XPENG_BUILD.find(value)?.groupValues?.get(1)?.toInt() ?: 0

    internal fun parse(value: String): Triple<Int, Int, Int>? {
        // tag_name comes from the GitHub API. A field wider than Int would throw in toInt().
        val match = TRIPLE.find(value) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues[2].toIntOrNull() ?: return null
        val patch = match.groupValues[3].toIntOrNull() ?: return null
        return Triple(major, minor, patch)
    }

    internal fun isNewer(remote: String, installed: String): Boolean {
        val target = parse(remote) ?: return false
        val current = parse(installed) ?: return true
        if (target.first != current.first) return target.first > current.first
        if (target.second != current.second) return target.second > current.second
        if (target.third != current.third) return target.third > current.third
        return xpengBuild(remote) > xpengBuild(installed)
    }
}

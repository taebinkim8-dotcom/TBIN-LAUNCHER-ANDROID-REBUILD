package com.tbin.launcher

import org.json.JSONArray
import org.json.JSONObject

/** Evaluates ordered Mojang allow/disallow rules for the Android Linux JVM target. */
object MojangLibraryRules {
    fun isAllowed(
        rules: JSONArray?,
        osName: String = "linux",
        osArch: String = System.getProperty("os.arch").orEmpty(),
        osVersion: String = System.getProperty("os.version").orEmpty(),
        features: Map<String, Boolean> = emptyMap()
    ): Boolean {
        if (rules == null) return true
        var allowed = false
        for (index in 0 until rules.length()) {
            val rule = rules.optJSONObject(index) ?: continue
            if (!matches(rule, osName, osArch, osVersion, features)) continue
            allowed = rule.optString("action") == "allow"
        }
        return allowed
    }

    private fun matches(rule: JSONObject, osName: String, osArch: String, osVersion: String, activeFeatures: Map<String, Boolean>): Boolean {
        val os = rule.optJSONObject("os")
        if (os != null) {
            val requiredName = os.optString("name")
            if (requiredName.isNotBlank() && requiredName != osName) return false
            val archPattern = os.optString("arch")
            if (archPattern.isNotBlank() && !regexMatches(archPattern, osArch)) return false
            val versionPattern = os.optString("version")
            if (versionPattern.isNotBlank() && !regexMatches(versionPattern, osVersion)) return false
        }
        val requiredFeatures = rule.optJSONObject("features")
        if (requiredFeatures != null) {
            val keys = requiredFeatures.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if ((activeFeatures[key] ?: false) != requiredFeatures.optBoolean(key, false)) return false
            }
        }
        return true
    }

    private fun regexMatches(pattern: String, value: String): Boolean =
        runCatching { Regex(pattern).containsMatchIn(value) }.getOrDefault(false)
}

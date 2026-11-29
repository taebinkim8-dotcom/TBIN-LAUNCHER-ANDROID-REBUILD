package com.tbin.launcher

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Produces a vanilla Minecraft launch specification from Mojang version metadata.
 *
 * This is deliberately a plan builder, not a process launcher. Android Java runtime,
 * native extraction, LWJGL/GLFW bridge, surface and input integration must be present
 * before the returned arguments can be executed.
 */
data class MinecraftLaunchPlan(
    val versionId: String,
    val mainClass: String,
    val classpath: List<File>,
    val jvmArguments: List<String>,
    val gameArguments: List<String>,
    val workingDirectory: File
) {
    val classpathString: String get() = classpath.joinToString(File.pathSeparator) { it.absolutePath }
}

class MinecraftLaunchPlanBuilder(
    private val gameRoot: File,
    private val launcherName: String = "TBIN Launcher",
    private val launcherVersion: String = "0.4.0"
) {
    fun build(
        versionId: String,
        playerName: String,
        playerUuid: String,
        metadata: JSONObject,
        accessToken: String = "0",
        userType: String = "legacy",
        width: Int = 1280,
        height: Int = 720
    ): MinecraftLaunchPlan {
        require(versionId.matches(Regex("^[A-Za-z0-9._-]{1,64}$")) && versionId != "." && versionId != ".." && !versionId.contains("..")) { "Invalid version ID" }
        require(playerName.matches(Regex("^[A-Za-z0-9_]{3,16}$"))) { "Invalid player name" }
        require(playerUuid.isNotBlank()) { "Player UUID is required" }
        require(width in 320..7680 && height in 240..4320) { "Invalid game resolution" }

        val versionDir = File(gameRoot, "versions/$versionId")
        val clientJar = File(versionDir, "$versionId.jar")
        require(clientJar.isFile) { "Client JAR is missing. Install this version first." }

        val classpath = mutableListOf<File>()
        val libraries = metadata.optJSONArray("libraries") ?: JSONArray()
        for (i in 0 until libraries.length()) {
            val library = libraries.getJSONObject(i)
            if (!MojangLibraryRules.isAllowed(library.optJSONArray("rules"))) continue
            val artifact = library.optJSONObject("downloads")?.optJSONObject("artifact") ?: continue
            val relativePath = artifact.optString("path")
            if (relativePath.isBlank() || relativePath.startsWith("/") ||
                relativePath.split("/").any { it == ".." }) continue
            val file = File(gameRoot, "libraries/$relativePath")
            if (file.isFile) classpath += file
        }
        classpath += clientJar

        val assetIndex = metadata.optJSONObject("assetIndex")
        val assetIndexName = assetIndex?.optString("id").orEmpty()
        val mainClass = metadata.optString("mainClass")
        require(mainClass.isNotBlank()) { "Version metadata has no mainClass" }

        val replacements = mapOf(
            "auth_player_name" to playerName,
            "version_name" to versionId,
            "game_directory" to gameRoot.absolutePath,
            "assets_root" to File(gameRoot, "assets").absolutePath,
            "assets_index_name" to assetIndexName,
            "auth_uuid" to playerUuid.replace("-", ""),
            "auth_access_token" to accessToken,
            "user_type" to userType,
            "version_type" to metadata.optString("type", "release"),
            "version" to versionId,
            "natives_directory" to File(gameRoot, "natives/$versionId").absolutePath,
            "launcher_name" to launcherName,
            "launcher_version" to launcherVersion,
            "classpath" to classpath.joinToString(File.pathSeparator) { it.absolutePath },
            "classpath_separator" to File.pathSeparator,
            "library_directory" to File(gameRoot, "libraries").absolutePath,
            "resolution_width" to width.toString(),
            "resolution_height" to height.toString()
        )

        val jvmArgs = mutableListOf<String>()
        val modernArguments = metadata.optJSONObject("arguments")
        val jvmArray = modernArguments?.optJSONArray("jvm")
        if (jvmArray != null) {
            jvmArgs += resolveArgumentArray(jvmArray, replacements)
        } else {
            // Older metadata stores JVM flags in minecraftArguments; do not guess them.
            jvmArgs += listOf("-Djava.library.path=${replacements["natives_directory"]}")
        }
        if (jvmArgs.none { it == "-cp" || it == "-classpath" }) {
            jvmArgs += listOf("-cp", replacements.getValue("classpath"))
        }

        val gameArgs = mutableListOf<String>()
        val gameArray = modernArguments?.optJSONArray("game")
        if (gameArray != null) {
            gameArgs += resolveArgumentArray(gameArray, replacements)
        } else {
            val legacy = metadata.optString("minecraftArguments")
            if (legacy.isNotBlank()) gameArgs += tokenizeLegacyArguments(legacy).map { substitute(it, replacements) }
        }

        return MinecraftLaunchPlan(
            versionId = versionId,
            mainClass = mainClass,
            classpath = classpath,
            jvmArguments = jvmArgs,
            gameArguments = gameArgs,
            workingDirectory = gameRoot
        )
    }

    private fun resolveArgumentArray(array: JSONArray, replacements: Map<String, String>): List<String> {
        val output = mutableListOf<String>()
        for (i in 0 until array.length()) {
            when (val value = array.get(i)) {
                is String -> output += substitute(value, replacements)
                is JSONObject -> {
                    if (!MojangLibraryRules.isAllowed(value.optJSONArray("rules"))) continue
                    when (val argumentValue = value.opt("value")) {
                        is String -> if (argumentValue.isNotEmpty()) output += substitute(argumentValue, replacements)
                        is JSONArray -> for (j in 0 until argumentValue.length()) {
                            val item = argumentValue.optString(j)
                            if (item.isNotEmpty()) output += substitute(item, replacements)
                        }
                    }
                }
            }
        }
        return output
    }

    private fun substitute(input: String, replacements: Map<String, String>): String {
        var result = input
        replacements.forEach { (key, value) -> result = result.replace("${'$'}{$key}", value) }
        return result
    }

    private fun tokenizeLegacyArguments(input: String): List<String> =
        Regex("""[^\s"]+|"[^"]*"""").findAll(input)
            .map { it.value.removeSurrounding("\"") }
            .toList()
}

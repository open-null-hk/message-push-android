package hk.nullmessage.push

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class UpdateChecker {
    private val client = OkHttpClient()

    fun findUpdate(currentVersion: String): AvailableUpdate? {
        val request = Request.Builder()
            .url("https://api.github.com/repos/open-null-hk/message-push-android/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "message-push-android/$currentVersion")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("GitHub API ${response.code}")
            val release = JSONObject(response.body?.string() ?: throw IllegalStateException("Empty GitHub response"))
            val version = release.getString("tag_name").removePrefix("v")
            if (!isNewer(version, currentVersion)) return null
            val assets = release.getJSONArray("assets")
            for (index in 0 until assets.length()) {
                val asset = assets.getJSONObject(index)
                if (asset.getString("name") == "app-release.apk") {
                    return AvailableUpdate(version, asset.getString("browser_download_url"))
                }
            }
            throw IllegalStateException("Release APK not found")
        }
    }

    private fun isNewer(candidate: String, current: String): Boolean {
        val candidateParts = candidate.split('.').map { it.toIntOrNull() ?: 0 }
        val currentParts = current.split('.').map { it.toIntOrNull() ?: 0 }
        for (index in 0 until maxOf(candidateParts.size, currentParts.size)) {
            val difference = (candidateParts.getOrElse(index) { 0 }) - (currentParts.getOrElse(index) { 0 })
            if (difference != 0) return difference > 0
        }
        return false
    }
}

data class AvailableUpdate(val version: String, val downloadUrl: String)

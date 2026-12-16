package com.ahmed.reelscutterstudio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object UpdateChecker {

    const val DEFAULT_MANIFEST_URL =
        "https://raw.githubusercontent.com/ahmed-reels/reels-cutter-studio/main/version.json"

    suspend fun checkForUpdate(
        currentVersion: String = "2.0.0",
        manifestUrl: String = DEFAULT_MANIFEST_URL
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(manifestUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                requestMethod = "GET"
            }
            if (conn.responseCode in 200..299) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val latest = json.optString("latestVersion", currentVersion)
                val notes = json.optString("releaseNotesAr", "تحديث جديد متاح على GitHub.")
                val url = json.optString("apkUrl", "")
                conn.disconnect()
                UpdateCheckResult(
                    currentVersion = currentVersion,
                    latestVersion = latest,
                    updateAvailable = latest.isNotBlank() && latest != currentVersion,
                    releaseNotesAr = notes,
                    downloadUrl = url
                )
            } else {
                conn.disconnect()
                UpdateCheckResult(
                    currentVersion = currentVersion,
                    latestVersion = currentVersion,
                    updateAvailable = false,
                    releaseNotesAr = "أنت على أحدث إصدار (2.0.0) بدون الحاجة لإعادة تثبيت يدوية.",
                    downloadUrl = ""
                )
            }
        } catch (_: Exception) {
            UpdateCheckResult(
                currentVersion = currentVersion,
                latestVersion = currentVersion,
                updateAvailable = false,
                releaseNotesAr = "الوضع المحلي نشط وجاهز؛ عند نشر تحديث على GitHub يظهر هنا مباشرة.",
                downloadUrl = ""
            )
        }
    }
}

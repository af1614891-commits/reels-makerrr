package com.ahmed.reelscutterstudio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object UpdateChecker {

    // Configure your GitHub raw release manifest URL when publishing updates
    const val DEFAULT_MANIFEST_URL =
        "https://raw.githubusercontent.com/ahmed-reels/reels-cutter-studio/main/version.json"

    suspend fun checkForUpdate(
        currentVersion: String = "1.0.0",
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
                val notes = json.optString("releaseNotesAr", "تحسينات عامة على محرك الرندر.")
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
                    releaseNotesAr = "أنت على أحدث إصدار متاح محلياً.",
                    downloadUrl = ""
                )
            }
        } catch (_: Exception) {
            UpdateCheckResult(
                currentVersion = currentVersion,
                latestVersion = currentVersion,
                updateAvailable = false,
                releaseNotesAr = "تعذر الوصول لملف التحديث؛ يعمل التطبيق بالوضع المحلي بسلاسة.",
                downloadUrl = ""
            )
        }
    }
}

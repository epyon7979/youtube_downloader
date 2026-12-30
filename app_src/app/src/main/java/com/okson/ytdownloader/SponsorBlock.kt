package com.okson.ytdownloader

import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/** 이용자들이 등록한 광고 구간 조회. 영상 ID 대신 해시 앞 4자리만 보낸다. */
object SponsorBlock {
    private const val TIMEOUT = 10_000

    fun fetch(videoId: String, categories: Set<AdCategory>): List<Cut> {
        if (categories.isEmpty()) return emptyList()
        val hash = MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray())
            .joinToString("") { "%02x".format(it) }.take(4)
        val keys = URLEncoder.encode(JSONArray(categories.map { it.key }).toString(), "UTF-8")
        val connection = URL("https://sponsor.ajay.app/api/skipSegments/$hash?categories=$keys").openConnection()
            as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT
            connection.readTimeout = TIMEOUT
            return when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_OK ->
                    parse(connection.inputStream.bufferedReader().use { it.readText() }, videoId, categories)
                HttpURLConnection.HTTP_NOT_FOUND -> emptyList()
                else -> throw IOException("SponsorBlock 응답 코드 $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(body: String, videoId: String, categories: Set<AdCategory>): List<Cut> {
        val videos = JSONArray(body)
        val video = (0 until videos.length()).map(videos::getJSONObject)
            .firstOrNull { it.getString("videoID") == videoId } ?: return emptyList()
        val segments = video.getJSONArray("segments")
        return (0 until segments.length()).map(segments::getJSONObject).mapNotNull { item ->
            val category = categories.firstOrNull { it.key == item.getString("category") }
            val range = item.getJSONArray("segment")
            val start = range.getDouble(0)
            val end = range.getDouble(1)
            if (category == null || item.optString("actionType", "skip") != "skip" || end <= start) null
            else Cut(start, end, category.label)
        }.sortedBy { it.start }
    }
}

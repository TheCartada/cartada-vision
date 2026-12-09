package com.decartada.mural

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class Oportunidade(
    val id: String,
    val title: String,
    val platform: String,
    val budget: String?,
    val proposals: Int?,
    val publishedAt: String,
    val url: String,
    val why: String?,
) {
    companion object {
        /** Devolve null quando o item não tem id (não dá para deduplicar sem ele). */
        fun fromJson(json: JSONObject): Oportunidade? {
            val id = json.optString("id").trim()
            if (id.isEmpty()) return null
            return Oportunidade(
                id = id,
                title = json.optString("title").ifBlank { "Sem título" },
                platform = json.optString("platform").ifBlank { "Plataforma não informada" },
                budget = if (json.isNull("budget")) null else json.optString("budget").trim().ifBlank { null },
                proposals = if (json.isNull("proposals")) null else json.optInt("proposals", -1).takeIf { it >= 0 },
                publishedAt = json.optString("published_at"),
                url = json.optString("url"),
                why = if (json.isNull("why")) null else json.optString("why").trim().ifBlank { null },
            )
        }
    }
}

data class FreelasFeed(val updatedAt: String, val items: List<Oportunidade>) {
    companion object {
        fun parse(raw: String): FreelasFeed {
            val json = JSONObject(raw)
            val updatedAt = if (json.isNull("updated_at")) "" else json.optString("updated_at")
            val array = json.optJSONArray("items")
            val items = if (array == null) {
                emptyList()
            } else {
                (0 until array.length())
                    .mapNotNull { array.optJSONObject(it)?.let(Oportunidade::fromJson) }
                    .distinctBy { it.id }
            }
            return FreelasFeed(updatedAt, items)
        }
    }
}

data class FreelasResult(val feed: FreelasFeed, val unchanged: Boolean)

class FreelasException(message: String) : Exception(message)

/**
 * Lê o freelas.json do Gist e guarda a última versão boa no SharedPreferences.
 * A URL vazia/placeholder nunca é chamada.
 */
class FreelasSource(context: Context) {

    private val prefs = context.getSharedPreferences("freelas", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun cached(): FreelasFeed? =
        prefs.getString(KEY_JSON, null)?.let { runCatching { FreelasFeed.parse(it) }.getOrNull() }

    suspend fun fetch(): FreelasResult = withContext(Dispatchers.IO) {
        if (!FreelasConfig.isConfigured()) throw FreelasException("URL do Gist não configurada")

        val request = Request.Builder()
            .url(FreelasConfig.GIST_RAW_URL.trim())
            .header("Accept", "application/json")
            .apply {
                prefs.getString(KEY_ETAG, null)?.let { header("If-None-Match", it) }
            }
            .build()

        client.newCall(request).execute().use { response ->
            if (response.code == 304) {
                // Nada mudou: reaproveita o que já está salvo.
                return@use FreelasResult(cached() ?: FreelasFeed("", emptyList()), unchanged = true)
            }
            if (!response.isSuccessful) throw FreelasException("Gist respondeu ${response.code}")
            val text = response.body?.string().orEmpty()
            if (text.isBlank()) throw FreelasException("Resposta vazia do Gist")

            // Parse antes de salvar: JSON inválido não apaga o cache bom.
            val feed = FreelasFeed.parse(text)
            prefs.edit()
                .putString(KEY_JSON, text)
                .putString(KEY_UPDATED, feed.updatedAt)
                .putString(KEY_ETAG, response.header("ETag"))
                .apply()
            FreelasResult(feed, unchanged = false)
        }
    }

    private companion object {
        const val KEY_JSON = "json"
        const val KEY_UPDATED = "updatedAt"
        const val KEY_ETAG = "etag"
    }
}

package com.decartada.mural

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Commit(
    val repo: String,
    val sha: String,
    val author: String,
    val message: String,
    val date: String,
    val url: String,
    val branch: String,
    val summary: String?,
) {
    val id: String get() = "$repo/$sha"
}

data class Page(val commits: List<Commit>, val next: String?)

data class Site(val id: Long, val name: String, val url: String)

class ApiException(message: String) : Exception(message)

/** Fala só com o seu Worker. Nenhuma chave do GitHub ou da Groq fica no celular. */
class Api(private val baseUrl: String, private val key: String) {

    suspend fun feed(cursor: String?): Page =
        page(request("GET", "/api/feed" + query("cursor", cursor)))

    suspend fun history(repo: String, cursor: String?): Page =
        page(request("GET", "/api/repos/$repo/commits" + query("page", cursor)))

    suspend fun repos(): List<String> {
        val array = request("GET", "/api/repos").getJSONArray("repos")
        return List(array.length()) { array.getString(it) }
    }

    suspend fun summary(repo: String, sha: String): String =
        request("POST", "/api/repos/$repo/commits/$sha/summary").getString("summary")

    suspend fun sites(): List<Site> = sites(request("GET", "/api/sites"))

    suspend fun addSite(name: String, url: String): List<Site> =
        sites(request("POST", "/api/sites", JSONObject().put("name", name).put("url", url)))

    suspend fun updateSite(id: Long, name: String, url: String): List<Site> =
        sites(request("PUT", "/api/sites/$id", JSONObject().put("name", name).put("url", url)))

    suspend fun deleteSite(id: Long): List<Site> = sites(request("DELETE", "/api/sites/$id"))

    suspend fun checkSiteUp(url: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 5_000
                instanceFollowRedirects = true
            }
            try {
                conn.responseCode in 200..399
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }

    private fun query(name: String, value: String?): String =
        if (value == null) "" else "?$name=" + java.net.URLEncoder.encode(value, "UTF-8")

    private fun page(json: JSONObject): Page {
        val commits = json.getJSONArray("commits").objects().map {
            Commit(
                repo = it.getString("repo"),
                sha = it.getString("sha"),
                author = it.getString("author"),
                message = it.getString("message"),
                date = it.getString("date"),
                url = it.getString("url"),
                branch = it.optString("branch"),
                // optString devolveria o texto "null"
                summary = if (it.isNull("summary")) null else it.getString("summary"),
            )
        }
        return Page(commits, if (json.isNull("next")) null else json.getString("next"))
    }

    private fun sites(json: JSONObject): List<Site> =
        json.getJSONArray("sites").objects().map {
            Site(it.getLong("id"), it.getString("name"), it.getString("url"))
        }

    private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }

    private suspend fun request(method: String, path: String, body: JSONObject? = null): JSONObject =
        withContext(Dispatchers.IO) {
            val connection = URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = method
                connection.connectTimeout = 15_000
                connection.readTimeout = 40_000
                connection.setRequestProperty("Authorization", "Bearer $key")

                val payload = body?.toString() ?: if (method == "POST") "{}" else null
                if (payload != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.use { it.write(payload.toByteArray()) }
                }

                val code = connection.responseCode
                val stream = if (code < 400) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()

                if (code >= 400) throw ApiException(json?.optString("error")?.ifBlank { null } ?: "Erro $code")
                json ?: throw ApiException("Resposta inválida do servidor. Confira o endereço.")
            } finally {
                connection.disconnect()
            }
        }
}

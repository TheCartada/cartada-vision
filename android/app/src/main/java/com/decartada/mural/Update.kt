package com.decartada.mural

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class ReleaseInfo(
    val tag: String,
    val pageUrl: String,
    val apkUrl: String?,
)

class UpdateException(message: String) : Exception(message)

/** Consulta a última release no GitHub, baixa o APK e abre o instalador. */
class UpdateChecker(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun currentVersion(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty().ifBlank { "0" }

    suspend fun latest(): ReleaseInfo? = withContext(Dispatchers.IO) {
        if (!UpdateConfig.isConfigured()) return@withContext null

        val request = Request.Builder()
            .url(UpdateConfig.latestReleaseUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "mural-decartada")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext null
            val json = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
                ?: return@withContext null
            val tag = json.optString("tag_name").trim()
            if (tag.isEmpty()) return@withContext null

            val assets = json.optJSONArray("assets")
            val apk = assets?.let { array ->
                (0 until array.length())
                    .mapNotNull { array.optJSONObject(it) }
                    .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
                    ?.optString("browser_download_url")
                    ?.takeIf { it.isNotBlank() }
            }
            ReleaseInfo(
                tag = tag,
                pageUrl = json.optString("html_url"),
                apkUrl = apk,
            )
        }
    }

    fun isNewer(tag: String, current: String): Boolean = compare(tag, current) > 0

    private fun compare(a: String, b: String): Int {
        fun parts(value: String): List<Int> =
            value.trim().trimStart('v', 'V').substringBefore('-').split('.')
                .map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val left = parts(a)
        val right = parts(b)
        for (i in 0 until maxOf(left.size, right.size)) {
            val diff = left.getOrElse(i) { 0 }.compareTo(right.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    suspend fun download(info: ReleaseInfo, onProgress: (Int) -> Unit): File {
        val url = info.apkUrl ?: throw UpdateException("A release não tem APK anexado")
        return withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "mural-decartada")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw UpdateException("Download falhou (${response.code})")
                val body = response.body ?: throw UpdateException("Resposta vazia do download")
                val target = File(
                    File(context.cacheDir, "updates").apply { mkdirs() },
                    "mural-${info.tag}.apk",
                )
                val total = body.contentLength()
                var read = 0L
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            read += count
                            if (total > 0) {
                                onProgress((read * 100 / total).toInt().coerceIn(0, 100))
                            }
                        }
                    }
                }
                target
            }
        }
    }

    fun install(file: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

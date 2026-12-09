package com.decartada.mural

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MuralViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("mural", Context.MODE_PRIVATE)

    var serverUrl by mutableStateOf(prefs.getString("url", "").orEmpty())
        private set
    var appKey by mutableStateOf(prefs.getString("key", "").orEmpty())
        private set
    val configured: Boolean get() = serverUrl.isNotBlank() && appKey.isNotBlank()

    var commits by mutableStateOf<List<Commit>>(emptyList())
        private set
    var repos by mutableStateOf<List<String>>(emptyList())
        private set
    var selectedRepo by mutableStateOf<String?>(null)
        private set
    var next by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var summarizing by mutableStateOf<Set<String>>(emptySet())
        private set
    var summaryErrors by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    var sites by mutableStateOf<List<Site>>(emptyList())
        private set
    var siteStatus by mutableStateOf<Map<Long, Boolean?>>(emptyMap())
        private set
    var sitesError by mutableStateOf<String?>(null)
        private set

    /** Commits mais novos que isto ganham o selo "Nova mudança". */
    val seenUntil: String = prefs.getString("seenUntil", "").orEmpty()

    private var loadJob: Job? = null
    private var lastRefresh = 0L

    private fun api() = Api(serverUrl, appKey)

    init {
        viewModelScope.launch { PushEvents.flow.collect { refresh() } }
    }

    fun saveConfig(url: String, key: String) {
        val address = url.trim()
        serverUrl = if ("://" in address) address else "https://$address"
        appKey = key.trim()
        prefs.edit().putString("url", serverUrl).putString("key", appKey).apply()
        commits = emptyList()
        repos = emptyList()
        selectedRepo = null
        refresh()
        loadSites()
    }

    fun refreshIfStale() {
        if (SystemClock.elapsedRealtime() - lastRefresh > 60_000 || lastRefresh == 0L) refresh()
    }

    fun refresh() {
        if (!configured) return
        lastRefresh = SystemClock.elapsedRealtime()
        load(cursor = null)
    }

    fun loadMore() {
        val cursor = next ?: return
        if (!loading) load(cursor)
    }

    fun selectRepo(repo: String?) {
        if (repo == selectedRepo) return
        selectedRepo = repo
        commits = emptyList()
        next = null
        load(cursor = null)
    }

    private fun load(cursor: String?) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            loading = true
            error = null
            try {
                val repo = selectedRepo
                val page = if (repo == null) api().feed(cursor) else api().history(repo, cursor)
                commits = (if (cursor == null) page.commits else commits + page.commits).distinctBy { it.id }
                next = page.next
                if (repo == null && cursor == null) rememberNewest(page.commits)
                if (repos.isEmpty()) repos = api().repos()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Sem conexão"
            } finally {
                if (isActive) loading = false
            }
        }
    }

    private fun rememberNewest(list: List<Commit>) {
        val newest = list.maxOfOrNull { it.date } ?: return
        prefs.edit().putString("seenUntil", newest).apply()
    }

    /** A IA só é chamada aqui, quando alguém toca num commit sem resumo. */
    fun summarize(commit: Commit) {
        val id = commit.id
        if (commit.summary != null || id in summarizing) return
        viewModelScope.launch {
            summarizing = summarizing + id
            summaryErrors = summaryErrors - id
            try {
                val text = api().summary(commit.repo, commit.sha)
                commits = commits.map { if (it.id == id) it.copy(summary = text) else it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                summaryErrors = summaryErrors + (id to (e.message ?: "Não deu para resumir"))
            } finally {
                summarizing = summarizing - id
            }
        }
    }

    // Dentro das chaves, as funções são as do Api (receptor do bloco).
    fun loadSites() {
        changeSites { sites() }
    }

    fun addSite(name: String, url: String) {
        changeSites { addSite(name, url) }
    }

    fun updateSite(id: Long, name: String, url: String) {
        changeSites { updateSite(id, name, url) }
    }

    fun deleteSite(id: Long) {
        changeSites { deleteSite(id) }
    }

    private fun changeSites(action: suspend Api.() -> List<Site>) {
        if (!configured) return
        viewModelScope.launch {
            sitesError = null
            try {
                val updated = api().action()
                sites = updated
                checkSitesHealth(updated)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sitesError = e.message ?: "Sem conexão"
            }
        }
    }

    private fun checkSitesHealth(list: List<Site>) {
        siteStatus = list.associate { it.id to null }
        list.forEach { site ->
            viewModelScope.launch {
                val up = api().checkSiteUp(site.url)
                siteStatus = siteStatus + (site.id to up)
            }
        }
    }
}

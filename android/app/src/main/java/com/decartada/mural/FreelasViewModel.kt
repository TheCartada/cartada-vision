package com.decartada.mural

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class FreelasViewModel(app: Application) : AndroidViewModel(app) {

    private val source = FreelasSource(app)

    var items by mutableStateOf<List<Oportunidade>>(emptyList())
        private set
    var updatedAt by mutableStateOf("")
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** true quando o aviso "mostrando última versão salva" deve aparecer. */
    var stale by mutableStateOf(false)
        private set

    val configured: Boolean get() = FreelasConfig.isConfigured()

    private var loadJob: Job? = null
    private var opened = false

    init {
        source.cached()?.let {
            items = it.items
            updatedAt = it.updatedAt
        }
        viewModelScope.launch { FreelasEvents.flow.collect { refresh() } }
    }

    /** Chamado ao abrir a aba: consulta sempre que o Gist estiver configurado. */
    fun refresh() {
        if (!configured) {
            loading = false
            error = null
            stale = false
            return
        }
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            loading = true
            error = null
            try {
                val result = source.fetch()
                apply(result)
                stale = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Sem conexão"
                stale = items.isNotEmpty()
            } finally {
                if (isActive) loading = false
            }
        }
    }

    private fun apply(result: FreelasResult) {
        val feed = result.feed
        val sameVersion = feed.updatedAt.isNotEmpty() && feed.updatedAt == updatedAt
        if (result.unchanged || (sameVersion && items.isNotEmpty())) return
        updatedAt = feed.updatedAt
        items = feed.items.distinctBy { it.id }
    }
}

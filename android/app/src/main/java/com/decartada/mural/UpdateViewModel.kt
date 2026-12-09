package com.decartada.mural

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class UpdateViewModel(app: Application) : AndroidViewModel(app) {

    private val checker = UpdateChecker(app)
    private val prefs = app.getSharedPreferences("update", Context.MODE_PRIVATE)

    val currentVersion: String = checker.currentVersion()

    /** Release nova disponível, ou null quando não há o que mostrar. */
    var release by mutableStateOf<ReleaseInfo?>(null)
        private set
    var downloading by mutableStateOf(false)
        private set
    var progress by mutableStateOf(0)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init {
        check()
    }

    fun check() {
        if (!UpdateConfig.isConfigured()) return
        viewModelScope.launch {
            val info = runCatching { checker.latest() }.getOrNull() ?: return@launch
            if (!checker.isNewer(info.tag, currentVersion)) return@launch
            if (prefs.getString("dismissed", null) == info.tag) return@launch
            release = info
        }
    }

    fun dismiss() {
        release?.let { prefs.edit().putString("dismissed", it.tag).apply() }
        release = null
    }

    fun download() {
        val info = release ?: return
        if (downloading) return
        viewModelScope.launch {
            downloading = true
            error = null
            progress = 0
            try {
                val file = checker.download(info) { progress = it }
                checker.install(file)
                release = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Não deu para baixar o APK"
            } finally {
                downloading = false
            }
        }
    }
}

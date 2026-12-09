package com.decartada.mural

/**
 * Endereço do Gist com o freelas.json da CARTADA.
 *
 * Para trocar o Gist, substitua por outra URL "raw"
 * (https://gist.githubusercontent.com/USUARIO/ID/raw/freelas.json).
 *
 * Se voltar o placeholder, a aba Oportunidades só mostra o aviso de
 * configuração e não faz nenhuma requisição.
 */
object FreelasConfig {

    const val GIST_RAW_URL =
        "https://gist.githubusercontent.com/JanGustavo/39cb81207a102d49100f85f208a19783/raw/freelas.json"

    /** Tópico FCM dos freelas (só é usado se o Firebase já estiver configurado). */
    const val TOPIC = "freelas"

    fun isConfigured(): Boolean {
        val url = GIST_RAW_URL.trim()
        return url.startsWith("https://") &&
            "SEU_USUARIO" !in url &&
            "SEU_GIST" !in url
    }
}

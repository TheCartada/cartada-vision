package com.decartada.mural

/**
 * Repositório de onde saem as releases com o APK.
 *
 * [REPO_OWNER] é a organização TheCartada. O repositório é privado: a API
 * pública de releases do GitHub só responde em repositório público, então a
 * checagem de atualização fica silenciosa até o repositório virar público
 * (ou até existir um endpoint próprio que entregue a última versão).
 */
object UpdateConfig {

    const val REPO_OWNER = "TheCartada"
    const val REPO_NAME = "mural-decartada"

    fun isConfigured(): Boolean =
        REPO_OWNER.isNotBlank() &&
            REPO_NAME.isNotBlank() &&
            "SEU_" !in REPO_OWNER &&
            "SEU_" !in REPO_NAME

    val latestReleaseUrl: String
        get() = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
}

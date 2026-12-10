package com.kronos.focus.domain.rules

/** Reconoce el menú de apagado del sistema (para cerrarlo durante la alarma y la rutina). Lógica pura y probada. */
object SystemPanelGuard {
    private val CLASS_HINTS = listOf("globalactions", "powermenu", "shutdown", "poweroff", "sidekey")
    private val TEXT_HINTS = listOf("apagar", "reiniciar", "power off", "restart", "shut down", "turn off")

    /** [className]: clase de la ventana; [text]: título o texto de la ventana. */
    fun isPowerMenu(className: String?, text: String): Boolean {
        val c = (className ?: "").lowercase()
        if (CLASS_HINTS.any { c.contains(it) }) return true
        val t = text.lowercase()
        // Solo por texto si la ventana es un diálogo: así no se confunde con otras cosas que digan "apagar".
        return c.contains("dialog") && TEXT_HINTS.any { t.contains(it) }
    }
}

/**
 * Reconoce la pantalla "Información de la aplicación" de Kronos Focus en Ajustes (la que tiene "Forzar detención").
 * Forzar la detención apagaría el bloqueo y cancelaría las alarmas programadas.
 * [texts]: todos los textos visibles de la ventana de Ajustes.
 */
object AppInfoGuard {
    private val FORCE_STOP = listOf("forzar detenc", "forzar parada", "force stop")

    fun isKronosForceStopScreen(texts: List<String>): Boolean {
        val lower = texts.map { it.lowercase() }
        return lower.any { it.contains("kronos focus") } && lower.any { t -> FORCE_STOP.any { t.contains(it) } }
    }
}

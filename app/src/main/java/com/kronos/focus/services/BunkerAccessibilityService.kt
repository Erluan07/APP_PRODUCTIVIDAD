package com.kronos.focus.services

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.kronos.focus.data.UsageLimitStore
import com.kronos.focus.domain.limits.LimitBlock
import com.kronos.focus.domain.rules.AppInfoGuard
import com.kronos.focus.domain.rules.SystemPanelGuard
import com.kronos.focus.domain.rules.UninstallGuard
import com.kronos.focus.domain.limits.UsageLimits
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import com.kronos.focus.data.BunkerStateStore
import com.kronos.focus.domain.rules.AppRulesConfig

/**
 * Bloqueo reactivo. Diseño de bajo consumo:
 *  - Solo recibe TYPE_WINDOW_STATE_CHANGED (configurado en XML), sin leer contenido de ventanas.
 *  - Early-exit si el búnker no está activo (una lectura de un Long volátil).
 *  - Launchers/IMEs se cachean y se refrescan solo cuando cambian los paquetes.
 *  - Sin polling ni timers: todo es dirigido por eventos.
 */
class BunkerAccessibilityService : AccessibilityService() {

    private lateinit var state: BunkerStateStore
    private lateinit var alarm: com.kronos.focus.data.AlarmStateStore
    private lateinit var windowManager: WindowManager
    private var overlay: TextView? = null

    @Volatile private var launchers: Set<String> = emptySet()
    @Volatile private var imes: Set<String> = emptySet()
    private var lastPackage: String? = null
    /** true mientras la última app "real" fue una app habilitada: permite sus pantallas auxiliares (adjuntar, cámara). */
    private var fromAllowedApp = false
    private lateinit var allowedApps: com.kronos.focus.data.AllowedAppsStore

    // ---- Límites de uso por app ----
    private lateinit var limits: UsageLimitStore
    private val handler = Handler(Looper.getMainLooper())
    private var trackedPkg: String? = null
    private var trackedSince = 0L                       // 0 = en pausa (pantalla apagada/bloqueada)
    private val contMs = HashMap<String, Long>()        // uso continuo por app
    private val lastLeft = HashMap<String, Long>()      // cuándo salió de cada app (para el reinicio del uso continuo)
    private val tick = Runnable { onUsageTick() }
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val now = System.currentTimeMillis()
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                hideOverlay()
                accountUsage(now); trackedPkg?.let { lastLeft[it] = now }; trackedSince = 0L; handler.removeCallbacks(tick)
            } else if (intent.action == Intent.ACTION_USER_PRESENT) {
                val p = trackedPkg
                if (p != null && limits.isLimited(p)) { resumeTracking(p, now); startTicking() }
            }
        }
    }

    override fun onServiceConnected() {
        state = BunkerStateStore.get(this)
        alarm = com.kronos.focus.data.AlarmStateStore.get(this)
        allowedApps = com.kronos.focus.data.AllowedAppsStore.get(this)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        limits = UsageLimitStore.get(this)
        runCatching {
            ContextCompat.registerReceiver(
                this, screenReceiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_USER_PRESENT) },
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        refreshInfrastructurePackages()
    }

    private fun labelOf(pkg: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    /** Suma al uso del día el tiempo transcurrido en la app vigilada (como mucho 30 s por tramo, por si faltaron ticks). */
    private fun accountUsage(now: Long) {
        val p = trackedPkg ?: return
        if (trackedSince == 0L) return
        if (limits.isLimited(p)) {
            val d = (now - trackedSince).coerceIn(0L, 30_000L)
            limits.addUsage(p, d, now)
            contMs[p] = (contMs[p] ?: 0L) + d
        }
        trackedSince = now
    }

    private fun resumeTracking(p: String, now: Long) {
        if (now - (lastLeft[p] ?: 0L) > com.kronos.focus.domain.rules.AppRulesConfig.USAGE_CONTINUOUS_RESET_GAP_SEC * 1000L) contMs[p] = 0L
        trackedSince = now
    }

    private fun startTicking() { handler.removeCallbacks(tick); handler.postDelayed(tick, 10_000L) }

    private fun stopTracking() {
        handler.removeCallbacks(tick)
        trackedSince = 0L
        limits.persistUsage()
    }

    private fun onUsageTick() {
        val p = trackedPkg ?: return
        val now = System.currentTimeMillis()
        if (!limits.isLimited(p) || trackedSince == 0L) return
        accountUsage(now)
        if (UsageLimits.continuousExceeded(contMs[p] ?: 0L)) {
            val until = now + com.kronos.focus.domain.rules.AppRulesConfig.USAGE_COOLDOWN_MIN * 60_000L
            limits.startCooldown(p, until)
            contMs[p] = 0L
            stopTracking()
            limitBlock(p, LimitBlock.Cooldown(until))
            return
        }
        val b = limits.blockOf(p, now)
        if (b != null) { stopTracking(); limitBlock(p, b); return }
        handler.postDelayed(tick, 10_000L)
    }

    /** Devuelve true si la app está bloqueada por su límite (ya se la sacó de pantalla). */
    private fun handleLimits(pkg: String): Boolean {
        if (!::limits.isInitialized) return false
        if (!limits.hasAny()) { if (trackedPkg != null) { stopTracking(); trackedPkg = null }; return false }
        // La barra de estado, el teclado y los diálogos del sistema no cuentan como salir de la app.
        if (pkg in AppRulesConfig.SYSTEM_ALLOWED || pkg in imes || pkg == "android") return false
        val now = System.currentTimeMillis()
        if (pkg != trackedPkg) {
            accountUsage(now)
            trackedPkg?.let { lastLeft[it] = now }
            trackedPkg = pkg
            trackedSince = 0L
            if (limits.isLimited(pkg)) resumeTracking(pkg, now) else handler.removeCallbacks(tick)
        }
        if (!limits.isLimited(pkg)) return false
        val b = limits.blockOf(pkg, now)
        if (b != null) { stopTracking(); limitBlock(pkg, b); return true }
        if (trackedSince == 0L) trackedSince = now
        startTicking()
        return false
    }

    private fun limitBlock(pkg: String, b: LimitBlock) {
        val name = labelOf(pkg)
        val body = when (b) {
            is LimitBlock.Cooldown -> "Llevas ${AppRulesConfig.USAGE_CONTINUOUS_MAX_MIN} min seguidos en $name.\nBloqueada hasta las " +
                java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(b.untilMs)) + "."
            LimitBlock.DailyExhausted -> "Llegaste al máximo de hoy en $name.\nVuelve mañana."
        }
        state.recordSeen(pkg, false)
        showOverlay("Límite de uso", "\n$body")
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        TestMode.checkExpiry(this)
        // Mientras suena la alarma (o hay Wake-Up Check) nada puede estar delante de la pantalla de alarma.
        if (alarm.uiRequired()) {
            hideOverlay()   // el aviso de "Modo dormir/búnker" jamás debe tapar la alarma ni la rutina
            // Con la alarma o la rutina activas no se puede apagar el teléfono: se cierran la barra de notificaciones y el menú de apagado.
            if (!TestMode.active(this) && (pkg == "com.android.systemui" || pkg.contains("globalactions"))) closeSystemPanels(event)
            startPanelTick()   // además de reaccionar al evento, la barra se cierra cada pocos cientos de ms: no depende de que el sistema avise
            if (pkg != AppRulesConfig.APP_PACKAGE && pkg !in AppRulesConfig.SYSTEM_ALLOWED && pkg !in imes) {
                runCatching {
                    startActivity(Intent(this, com.kronos.focus.ui.alarm.AlarmActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                }
            }
            lastPackage = pkg
            return
        }
        // Desinstalar Kronos Focus está bloqueado SIEMPRE (con o sin búnker): cierra el diálogo de confirmación al instante.
        if (pkg != AppRulesConfig.APP_PACKAGE &&
            UninstallGuard.shouldBlock(event.className?.toString(), event.text.joinToString(" "))
        ) {
            showOverlay("Kronos Focus", "\nNo se puede desinstalar.\nEsa decisión ya está tomada.")
            performGlobalAction(GLOBAL_ACTION_HOME)
            lastPackage = pkg
            return
        }
        // Forzar la detención de Kronos desde Ajustes apagaría el bloqueo y las alarmas: se cierra esa pantalla siempre (con o sin búnker).
        if (pkg != AppRulesConfig.APP_PACKAGE && isSettingsPackage(pkg)) scheduleAppInfoGuard()
        if (handleLimits(pkg)) { lastPackage = pkg; return }
        if (!state.isActive()) { hideOverlay(); lastPackage = pkg; return }

        // Con la pantalla apagada o en reposo (reloj/AOD de Samsung) no hay nada que bloquear: pulsar INICIO ahí encendía la pantalla en bucle.
        if (!getSystemService(android.os.PowerManager::class.java).isInteractive) { hideOverlay(); lastPackage = pkg; return }
        val strict = state.isSleepMode()
        val userApps = allowedApps.chosen()
        val isUserApp = !strict && AppRulesConfig.isUserApp(pkg, userApps)
        if (isUserApp) fromAllowedApp = true
        val helper = !strict && fromAllowedApp && AppRulesConfig.isAppHelper(pkg)
        if (helper || AppRulesConfig.isAllowed(pkg, launchers, imes, strict = strict, userApps = userApps)) {
            if (!helper && !isUserApp && pkg !in AppRulesConfig.SYSTEM_ALLOWED && pkg !in imes) fromAllowedApp = false
            if (pkg != lastPackage) state.recordSeen(pkg, true)
            hideOverlay()
        } else if (!isBlockable(pkg)) {
            // Ventana del sistema sin icono de app (borde Edge, avisos de gestos, teclado flotante…): no es una distracción
            // y bloquearla sacaba al usuario de Kronos (p. ej. al abrir la pantalla grande con las barras ocultas).
            lastPackage = pkg; return
        } else {
            // Los bloqueados se re-bloquean siempre (sin deduplicar) por si el HOME falló.
            state.recordSeen(pkg, false)
            fromAllowedApp = false
            block(pkg)
        }
        lastPackage = pkg
    }

    private val launchable = HashMap<String, Boolean>()

    /** Solo se bloquea lo que puedes abrir como app (tiene icono) o lo que está en las listas de bloqueo explícito. */
    private fun isBlockable(pkg: String): Boolean {
        if (pkg in AppRulesConfig.ALWAYS_BLOCKED_IN_BUNKER || AppRulesConfig.BLOCKED_PREFIXES.any { pkg.startsWith(it) } || pkg.contains(".settings")) return true
        return launchable.getOrPut(pkg) { packageManager.getLaunchIntentForPackage(pkg) != null }
    }

    private var lastPanelClose = 0L
    private var panelTickOn = false

    /** Mientras haya alarma/rutina, cierra la barra de notificaciones cada 350 ms (no hace nada si ya está cerrada). */
    private val panelTick = object : Runnable {
        override fun run() {
            if (::alarm.isInitialized && alarm.uiRequired() && !TestMode.active(this@BunkerAccessibilityService)) {
                if (android.os.Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
                handler.postDelayed(this, 350L)
            } else panelTickOn = false
        }
    }

    private fun startPanelTick() {
        if (panelTickOn) return
        panelTickOn = true
        handler.post(panelTick)
    }

    private fun closeSystemPanels(event: AccessibilityEvent) {
        // Cerrar la barra también genera un evento ("panel desaparecido"): se ignora para no entrar en bucle.
        if (android.os.Build.VERSION.SDK_INT >= 28 &&
            (event.contentChangeTypes and AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_DISAPPEARED) != 0) return
        val now = System.currentTimeMillis()
        state.recordPanel(event.className?.toString() ?: "?", event.text.joinToString(" "))   // para ver en Modo prueba qué avisa el sistema
        if (now - lastPanelClose < 400L) return
        lastPanelClose = now
        if (SystemPanelGuard.isPowerMenu(event.className?.toString(), event.text.joinToString(" "))) performGlobalAction(GLOBAL_ACTION_BACK)
        if (android.os.Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
    }

    // ---- Forzar detención de Kronos desde Ajustes ----
    private fun isSettingsPackage(pkg: String) =
        pkg in AppRulesConfig.ALWAYS_BLOCKED_IN_BUNKER || AppRulesConfig.BLOCKED_PREFIXES.any { pkg.startsWith(it) } || pkg.contains(".settings")

    /** Lee los textos visibles de la ventana activa (solo se llama con Ajustes al frente). */
    private fun visibleTexts(): Pair<String?, List<String>> {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return null to emptyList()
        val out = ArrayList<String>()
        val queue = ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>()
        queue.add(root)
        var seen = 0
        while (queue.isNotEmpty() && seen < 400) {
            val n = queue.removeFirst(); seen++
            n.text?.let { out.add(it.toString()) }
            n.contentDescription?.let { out.add(it.toString()) }
            for (i in 0 until n.childCount) runCatching { n.getChild(i) }.getOrNull()?.let { queue.add(it) }
        }
        return root.packageName?.toString() to out
    }

    /** Si Ajustes muestra la información de Kronos (con "Forzar detención"), la cierra. La pantalla carga despacio: se revisa 3 veces. */
    private fun guardAppInfo() {
        val (pkg, texts) = visibleTexts()
        if (pkg == null || !isSettingsPackage(pkg)) return
        if (AppInfoGuard.isKronosForceStopScreen(texts)) {
            showOverlay("Kronos Focus", "\nNo se puede forzar la detención de Kronos Focus.\nEsa decisión ya está tomada.")
            performGlobalAction(GLOBAL_ACTION_HOME)
        }
    }

    private fun scheduleAppInfoGuard() {
        guardAppInfo()
        handler.postDelayed({ guardAppInfo() }, 400L)
        handler.postDelayed({ guardAppInfo() }, 1_200L)
    }

    private var lastBlockMs = 0L

    private fun block(@Suppress("UNUSED_PARAMETER") blockedPackage: String) {
        val now = System.currentTimeMillis()
        if (now - lastBlockMs < 1_500L) return
        lastBlockMs = now
        showOverlay()
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun showOverlay(customTitle: String? = null, customBody: String? = null) {
        if (customTitle != null) hideOverlay() else if (overlay != null) return
        val sleeping = ::state.isInitialized && state.isSleepMode()
        val title = customTitle ?: if (sleeping) "Modo dormir" else "Modo búnker"
        val onBreak = !sleeping && ::state.isInitialized && state.pomodoroPhase()?.focus == false
        val body = customBody ?: if (onBreak) "\nDescanso: estira, camina, toma agua. Las apps siguen bloqueadas." else if (sleeping) "\nDescansa: en Modo dormir solo funcionan Teléfono y Spotify (WhatsApp también queda bloqueado) hasta tu alarma." else "\nEnfócate: esta app está bloqueada."
        val view = TextView(this).apply {
            text = android.text.SpannableStringBuilder(title + body).apply {
                setSpan(android.text.style.RelativeSizeSpan(1.7f), 0, title.length, 0)
                setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, title.length, 0)
            }
            textSize = 18f
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.25f)
            setPadding(72, 72, 72, 72)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#F5042F2E"))
            runCatching { typeface = android.graphics.Typeface.create(resources.getFont(com.kronos.focus.R.font.plus_jakarta_sans), android.graphics.Typeface.NORMAL) }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            // No requiere SYSTEM_ALERT_WINDOW cuando lo crea un AccessibilityService.
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_FULLSCREEN,
            PixelFormat.TRANSLUCENT,
        )
        windowManager.addView(view, params)
        overlay = view
        handler.removeCallbacks(autoHide)
        handler.postDelayed(autoHide, 4_000L)   // si no vuelve a haber eventos, no se queda tapando la pantalla
        // El overlay se retira solo al volver a una app permitida (ver onAccessibilityEvent).
    }

    private val autoHide = Runnable { hideOverlay() }

    private fun hideOverlay() {
        handler.removeCallbacks(autoHide)
        overlay?.let { runCatching { windowManager.removeView(it) } }
        overlay = null
    }

    private fun refreshInfrastructurePackages() {
        val pm = packageManager
        launchers = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_ALL
        ).mapNotNull { it.activityInfo?.packageName }.toSet()
        imes = (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
            .inputMethodList.map { it.packageName }.toSet()
    }

    override fun onInterrupt() = hideOverlay()

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        handler.removeCallbacks(panelTick)
        runCatching { unregisterReceiver(screenReceiver) }
        super.onDestroy()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        hideOverlay()
        if (::state.isInitialized && state.isActive()) { state.recordTamper(); AccessibilityGuard.tryEnable(this) }
        return super.onUnbind(intent)
    }
}

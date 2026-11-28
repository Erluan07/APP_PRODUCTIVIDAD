package com.kronos.focus.data

import android.content.Context
import android.content.SharedPreferences

enum class AlarmPhase { IDLE, RINGING, ROUTINE, RITUAL, CHECK_WAIT, CHECK_ACTIVE }

/** Estado de la alarma en almacenamiento device-protected (sobrevive a reinicios y Direct Boot). */
class AlarmStateStore private constructor(private val prefs: SharedPreferences) {

    var phase: AlarmPhase
        get() = runCatching { AlarmPhase.valueOf(prefs.getString("phase", "IDLE")!!) }.getOrDefault(AlarmPhase.IDLE)
        set(v) { prefs.edit().putString("phase", v.name).apply() }

    var checkAtMs: Long
        get() = prefs.getLong("check_at", 0L)
        set(v) { prefs.edit().putLong("check_at", v).apply() }

    var checkDeadlineMs: Long
        get() = prefs.getLong("check_deadline", 0L)
        set(v) { prefs.edit().putLong("check_deadline", v).apply() }

    /** Límite para completar el ritual de agenda (Misión 2). */
    var ritualDeadlineMs: Long
        get() = prefs.getLong("ritual_deadline", 0L)
        set(v) { prefs.edit().putLong("ritual_deadline", v).apply() }

    /** Límite para terminar la rutina de la mañana. */
    var routineDeadlineMs: Long
        get() = prefs.getLong("routine_deadline", 0L)
        set(v) { prefs.edit().putLong("routine_deadline", v).apply() }

    /** Aviso de la última alarma que no sonó por no completar la rutina nocturna (se borra al descartarlo). */
    var skipNote: String
        get() = prefs.getString("skip_note", "") ?: ""
        set(v) { prefs.edit().putString("skip_note", v).apply() }

    /** Cuándo empezó a sonar la alarma por última vez (el QR bailable tiene que ser posterior). */
    var ringStartMs: Long
        get() = prefs.getLong("ring_start", 0L)
        set(v) { prefs.edit().putLong("ring_start", v).apply() }

    /** Elegido al irte a dormir: la próxima alarma se apaga con el QR bailable en vez del normal. */
    var danceArmed: Boolean
        get() = prefs.getBoolean("dance_armed", false)
        set(v) { prefs.edit().putBoolean("dance_armed", v).apply() }

    /** La alarma que está sonando (y sus repeticiones por recaída) exige el QR bailable. */
    var danceRequired: Boolean
        get() = prefs.getBoolean("dance_required", false)
        set(v) { prefs.edit().putBoolean("dance_required", v).apply() }

    /** Hasta cuándo está silenciada la alarma (botón "voy a escanear"). */
    var muteUntilMs: Long
        get() = prefs.getLong("mute_until", 0L)
        set(v) { prefs.edit().putLong("mute_until", v).apply() }

    var muteUses: Int
        get() = prefs.getInt("mute_uses", 0)
        set(v) { prefs.edit().putInt("mute_uses", v).apply() }

    /** Texto para la pantalla de alarma (p. ej. "Adelantada 20 min: alarma de las 07:00"). */
    var ringNote: String
        get() = prefs.getString("ring_note", "") ?: ""
        set(v) { prefs.edit().putString("ring_note", v).apply() }

    /** Última ocurrencia (alarma + día) que ya sonó, para no repetirla. */
    var lastRingStamp: String?
        get() = prefs.getString("last_ring_stamp", null)
        set(v) { prefs.edit().putString("last_ring_stamp", v).apply() }

    /** Día (epoch-day) en el que ya sonó la alarma real. */
    var lastRingDay: Long
        get() = prefs.getLong("last_ring_day", -1L)
        set(v) { prefs.edit().putLong("last_ring_day", v).apply() }

    /** La pantalla de alarma debe estar al frente (suena o hay cuenta atrás del Wake-Up Check). */
    fun uiRequired(): Boolean = phase.let { it == AlarmPhase.RINGING || it == AlarmPhase.ROUTINE || it == AlarmPhase.RITUAL || it == AlarmPhase.CHECK_ACTIVE }

    companion object {
        @Volatile private var instance: AlarmStateStore? = null
        fun get(context: Context): AlarmStateStore = instance ?: synchronized(this) {
            instance ?: AlarmStateStore(
                context.applicationContext.createDeviceProtectedStorageContext()
                    .getSharedPreferences("alarm_state", Context.MODE_PRIVATE)
            ).also { instance = it }
        }
    }
}

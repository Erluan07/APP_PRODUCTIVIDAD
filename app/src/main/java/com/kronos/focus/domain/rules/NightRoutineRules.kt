package com.kronos.focus.domain.rules

import java.time.Instant
import java.time.ZoneId

/**
 * Reglas de la rutina nocturna (puras y probadas).
 *  - "Noche": de [AppRulesConfig.NIGHT_START_HOUR] a [AppRulesConfig.NIGHT_END_HOUR] (p. ej. 18:00 a 06:00). Solo ahí se exige la rutina
 *    para activar el Modo Dormir: una siesta de día no la pide.
 *  - Cada noche tiene su "ventana", que empieza a las [AppRulesConfig.NIGHT_START_HOUR] h y termina cuando suena la alarma de la mañana.
 *  - Alarma "de la mañana": la que suena entre [AppRulesConfig.NIGHT_ALARM_FROM_HOUR] y [AppRulesConfig.NIGHT_ALARM_TO_HOUR] h.
 *    Si hay rutina nocturna y no se completó en la ventana de esa noche, esa alarma NO suena.
 */
object NightRoutineRules {
    private fun at(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone)

    fun applies(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val h = at(nowMs, zone).hour
        return h >= AppRulesConfig.NIGHT_START_HOUR || h < AppRulesConfig.NIGHT_END_HOUR
    }

    /** Inicio (ms) de la ventana nocturna a la que pertenece [nowMs]: el último "NIGHT_START_HOUR:00" que ya pasó. */
    fun windowStartMs(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val dt = at(nowMs, zone)
        val today = dt.toLocalDate().atTime(AppRulesConfig.NIGHT_START_HOUR, 0).atZone(zone)
        val start = if (dt.isBefore(today)) today.minusDays(1) else today
        return start.toInstant().toEpochMilli()
    }

    fun isMorningAlarm(alarmMs: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val h = at(alarmMs, zone).hour
        return h >= AppRulesConfig.NIGHT_ALARM_FROM_HOUR && h < AppRulesConfig.NIGHT_ALARM_TO_HOUR
    }

    /** ¿Esta alarma se omite? [completedAtMs] = cuándo se completó la rutina por última vez (0 = nunca). */
    fun shouldSkipAlarm(hasSteps: Boolean, completedAtMs: Long, alarmMs: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        hasSteps && isMorningAlarm(alarmMs, zone) && completedAtMs < windowStartMs(alarmMs, zone)
}

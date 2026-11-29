package com.kronos.focus.data

import android.content.Context
import android.content.SharedPreferences
import com.kronos.focus.domain.rules.NightRoutineRules
import org.json.JSONArray

/**
 * Rutina nocturna: pasos con foto de evidencia (sin música). Hay que completarla antes de activar el Modo Dormir, y si no se completa
 * la alarma de la mañana no suena (ver [NightRoutineRules]). Solo se edita de día, fuera del horario nocturno.
 */
class NightRoutineStore private constructor(private val prefs: SharedPreferences) {

    fun steps(): List<String> = readList("steps")

    private fun readList(key: String): List<String> = runCatching {
        val arr = JSONArray(prefs.getString(key, "[]"))
        (0 until arr.length()).map { arr.getString(it) }
    }.getOrDefault(emptyList())

    private fun saveSteps(list: List<String>) { prefs.edit().putString("steps", JSONArray(list).toString()).apply() }

    /** Quitar o reordenar pasos solo de día (de noche sería una forma de saltarse la rutina). Añadir se puede siempre: solo la hace más exigente. */
    fun editable(now: Long = System.currentTimeMillis()): Boolean = !NightRoutineRules.applies(now)

    fun add(name: String): Boolean {
        val n = name.trim()
        if (n.isEmpty() || steps().any { it.equals(n, true) }) return false
        saveSteps(steps() + n)
        return true
    }

    fun remove(name: String) = saveSteps(steps().filterNot { it == name })

    fun move(name: String, delta: Int) {
        val l = steps().toMutableList()
        val i = l.indexOf(name); val j = i + delta
        if (i < 0 || j !in l.indices) return
        l.add(j, l.removeAt(i))
        saveSteps(l)
    }

    /** Si empezó otra noche, el avance de la anterior se descarta. */
    private fun ensureWindow(now: Long) {
        val w = NightRoutineRules.windowStartMs(now)
        if (prefs.getLong("win", -1L) != w) prefs.edit().putLong("win", w).putString("done", "[]").apply()
    }

    private fun doneList(now: Long): List<String> { ensureWindow(now); return readList("done") }

    fun isStepDone(step: String, now: Long = System.currentTimeMillis()) = step in doneList(now)

    /** Primer paso sin evidencia esta noche, o null si ya están todos. */
    fun current(now: Long = System.currentTimeMillis()): String? = steps().firstOrNull { it !in doneList(now) }

    fun completeStep(step: String, now: Long = System.currentTimeMillis()) {
        val done = doneList(now)
        if (step !in done) prefs.edit().putString("done", JSONArray(done + step).toString()).apply()
        if (steps().all { it in doneList(now) }) prefs.edit().putLong("completed_at", now).apply()
    }

    fun completedAt(): Long = prefs.getLong("completed_at", 0L)

    /** ¿Rutina completa en la ventana nocturna actual? */
    fun isDone(now: Long = System.currentTimeMillis()): Boolean =
        steps().isNotEmpty() && completedAt() >= NightRoutineRules.windowStartMs(now)

    /** ¿La alarma de [alarmMs] se omite por no haber completado la rutina nocturna? */
    fun shouldSkipAlarm(alarmMs: Long): Boolean = NightRoutineRules.shouldSkipAlarm(steps().isNotEmpty(), completedAt(), alarmMs)

    /** SOLO para salir del Modo prueba. */
    fun reset() { prefs.edit().putString("done", "[]").putLong("completed_at", 0L).putLong("win", -1L).apply() }

    companion object {
        @Volatile private var instance: NightRoutineStore? = null
        fun get(context: Context): NightRoutineStore = instance ?: synchronized(this) {
            instance ?: NightRoutineStore(
                context.applicationContext.createDeviceProtectedStorageContext()
                    .getSharedPreferences("night_routine", Context.MODE_PRIVATE)
            ).also { instance = it }
        }
    }
}

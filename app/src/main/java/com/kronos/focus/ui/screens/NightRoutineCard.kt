package com.kronos.focus.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kronos.focus.data.NightRoutineStore
import com.kronos.focus.ui.AppActions
import com.kronos.focus.ui.ProofActivity
import com.kronos.focus.ui.components.*

/** Rutina nocturna: añadir pasos siempre; quitar/reordenar solo de día; de noche muestra el avance y deja hacer el paso actual. Sin música. */
@Composable
fun NightRoutineCard(ctx: Context, now: Long, actions: AppActions) {
    val store = NightRoutineStore.get(ctx)
    var tick by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("") }
    val steps = remember(tick, now / 2000) { store.steps() }
    val editable = remember(tick, now / 2000) { store.editable(now) }
    val current = remember(tick, now / 2000) { store.current(now) }
    AppCard {
        SectionTitle(
            "Rutina nocturna",
            "Antes de dormir, con foto de cada paso (sin música). Sin completarla no se activa el Modo Dormir y tu alarma de la mañana no suena.",
        )
        if (steps.isEmpty()) MutedText("Aún no tienes pasos. Ej.: lavar los dientes, dejar la ropa lista, cargar el teléfono.")
        steps.forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val done = !editable && store.isStepDone(s, now)
                Text(
                    (if (done) "✓ " else "") + "${i + 1}. $s", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                    color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                if (editable) {
                    TextAction("↑", { store.move(s, -1); tick++ })
                    TextAction("↓", { store.move(s, 1); tick++ })
                    IconButton(onClick = { store.remove(s); tick++ }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Borrar $s", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        // Añadir pasos se puede siempre (solo hace la rutina más exigente). Quitarlos o reordenarlos, solo de día.
        OutlinedTextField(
            name, { name = it }, label = { Text("Nuevo paso") }, singleLine = true,
            shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth(),
        )
        SoftButton("Añadir paso", { if (store.add(name)) { name = ""; tick++ } }, Modifier.fillMaxWidth(), enabled = name.isNotBlank())
        MutedText(
            if (editable) "De día puedes añadir, quitar y reordenar pasos."
            else "De noche solo puedes añadir pasos. Quitarlos o reordenarlos se puede de ${com.kronos.focus.domain.rules.AppRulesConfig.NIGHT_END_HOUR}:00 a ${com.kronos.focus.domain.rules.AppRulesConfig.NIGHT_START_HOUR}:00.",
        )
        if (!editable && steps.isNotEmpty()) {
            if (current != null) CtaButton("Hacer: $current", { actions.openProof(current, ProofActivity.KIND_NIGHT) }, Modifier.fillMaxWidth())
            else StatusPill("Rutina completa: ya puedes dormir", Tone.OK)
        }
    }
}

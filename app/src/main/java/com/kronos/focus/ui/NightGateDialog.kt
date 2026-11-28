package com.kronos.focus.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Se muestra al pulsar "Me voy a dormir" con la rutina nocturna sin completar: sin ella no se activa el Modo Dormir. */
@Composable
fun NightGateDialog(
    steps: List<String>, isDone: (String) -> Boolean, current: String?,
    onDo: (String) -> Unit, onContinue: () -> Unit, onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Rutina nocturna") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                steps.forEachIndexed { i, s ->
                    Text(
                        (if (isDone(s)) "✓  " else if (s == current) "➜  " else "○  ") + "${i + 1}. $s",
                        style = if (s == current) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                        color = if (isDone(s)) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    if (current != null) "Haz cada paso y toma la foto de evidencia. Sin la rutina completa no se activa el Modo Dormir, y tu alarma de la mañana no sonará."
                    else "¡Rutina completa! Ya puedes activar el Modo Dormir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (current != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            if (current != null) Button(onClick = { onDo(current) }) { Text("Hacer: $current") }
            else Button(onClick = onContinue) { Text("Continuar a dormir") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cerrar") } },
    )
}

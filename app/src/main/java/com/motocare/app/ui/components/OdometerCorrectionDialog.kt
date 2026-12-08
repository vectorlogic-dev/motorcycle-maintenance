package com.motocare.app.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.motocare.app.domain.model.OdometerValidation.CorrectionRequired

@Composable
internal fun OdometerCorrectionDialog(conflict: CorrectionRequired, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val references = listOfNotNull(
        conflict.previousKm?.let { "Previous reading: ${"%,d".format(it)} km" },
        conflict.nextKm?.let { "Later reading: ${"%,d".format(it)} km" },
    ).joinToString("\n")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Confirm odometer correction") },
        text = { Text("This mileage conflicts with the recorded timeline.\n\n$references") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Save correction") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Review reading") } },
    )
}

@Composable
internal fun RecordSaveMessage(state: RecordSaveState, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    state.correction?.let { OdometerCorrectionDialog(it, onDismiss, onConfirm) }
    state.error?.let { message ->
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Save failed") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        )
    }
}

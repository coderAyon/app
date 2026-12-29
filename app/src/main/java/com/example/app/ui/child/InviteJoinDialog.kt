package com.example.app.ui.child

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.app.data.remote.FirebaseRepository
import com.example.app.domain.model.InvitePreview

/** Nobody joins a parent by only tapping a link: this names the parent and asks first. */
@Composable
fun InviteJoinDialog(
    inviteUrl: String,
    firebaseRepository: FirebaseRepository,
    quietIfInvalid: Boolean,
    onJoin: () -> Unit,
    onDismiss: () -> Unit
) {
    var preview by remember(inviteUrl) { mutableStateOf<InvitePreview?>(null) }
    var offline by remember(inviteUrl) { mutableStateOf(false) }

    LaunchedEffect(inviteUrl) {
        firebaseRepository.previewInvite(inviteUrl)
            .onSuccess { if (it.problem != null && quietIfInvalid) onDismiss() else preview = it }
            .onFailure { offline = true }
    }

    val found = preview
    // An old link left on the clipboard should not flash a question it takes back.
    if (quietIfInvalid && found == null && !offline) return
    val problem = found?.problem
    val name = found?.parentName.orEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    problem != null -> "Invite not valid"
                    name.isNotBlank() -> "Join $name?"
                    else -> "Join this parent?"
                }
            )
        },
        text = {
            Text(
                when {
                    problem != null -> problem
                    offline -> "Could not check this invite. Connect to the internet, then tap Join."
                    found == null -> "Checking the invite..."
                    else -> "They will be able to see app usage and set screen time and app limits on this phone."
                }
            )
        },
        confirmButton = {
            when {
                problem != null -> TextButton(onClick = onDismiss) { Text("OK") }
                found != null || offline -> TextButton(onClick = onJoin) { Text("Join") }
            }
        },
        dismissButton = {
            if (problem == null) TextButton(onClick = onDismiss) { Text("Not now") }
        }
    )
}

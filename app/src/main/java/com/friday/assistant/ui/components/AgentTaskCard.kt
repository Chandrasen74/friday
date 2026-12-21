package com.friday.assistant.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.friday.assistant.agent.AgentPresentation
import com.friday.assistant.agent.AgentRunStatus
import com.friday.assistant.agent.AgentStepUi
import com.friday.assistant.agent.StepStatus
import com.friday.assistant.ui.theme.TelemetryEmerald

/**
 * Compact card that summarises a running agent task: the goal, the overall
 * status, the latest progress/waiting/result message, and the list of planned
 * steps with their individual statuses.
 *
 * A run ended by a denied or unanswered confirmation passes
 * [stoppedByUser] = true and is shown as "Stopped" instead of a red "Failed".
 * [com.friday.assistant.agent.AgentPresentation] is the single label mapping
 * shared with the transcript.
 *
 * Screen-reader announcements: the run status, the progress/result message
 * and the step list carry a polite live region, so TalkBack announces
 * planning, step transitions, waiting, and the terminal result as they change
 * without moving focus.
 *
 * A cancel button is shown only while the task is running and [onCancel] is
 * provided.
 */
@Composable
fun AgentTaskCard(
    goal: String,
    status: AgentRunStatus,
    steps: List<AgentStepUi>,
    message: String = "",
    stoppedByUser: Boolean = false,
    onCancel: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Agent task",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = AgentPresentation.runStatusLabel(status, stoppedByUser),
                    style = MaterialTheme.typography.labelMedium,
                    color = runStatusColor(status, stoppedByUser),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = goal,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            if (message.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            if (steps.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Column(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    steps.forEach { step ->
                        AgentStepRow(step = step)
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
            if ((status == AgentRunStatus.RUNNING || status == AgentRunStatus.WAITING_FOR_USER) && onCancel != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onCancel) {
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentStepRow(step: AgentStepUi) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${step.index}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(20.dp)
            )
            Text(
                text = step.label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = AgentPresentation.stepStatusLabel(step.status),
                style = MaterialTheme.typography.labelSmall,
                color = stepStatusColor(step.status)
            )
        }
        val detail = step.detail
        if (detail.isNotBlank()) {
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, top = 2.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun runStatusColor(status: AgentRunStatus, stoppedByUser: Boolean): Color = when {
    stoppedByUser && status == AgentRunStatus.FAILED -> MaterialTheme.colorScheme.onSurfaceVariant
    status == AgentRunStatus.RUNNING || status == AgentRunStatus.WAITING_FOR_USER -> MaterialTheme.colorScheme.primary
    status == AgentRunStatus.DONE -> TelemetryEmerald
    status == AgentRunStatus.FAILED -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun stepStatusColor(status: StepStatus): Color = when (status) {
    StepStatus.RUNNING -> MaterialTheme.colorScheme.primary
    StepStatus.DONE -> TelemetryEmerald
    StepStatus.FAILED -> MaterialTheme.colorScheme.error
    StepStatus.CANCELLED, StepStatus.STOPPED -> MaterialTheme.colorScheme.onSurfaceVariant
    StepStatus.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
}
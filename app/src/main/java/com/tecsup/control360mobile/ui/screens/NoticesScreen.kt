package com.tecsup.control360mobile.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.Notice
import com.tecsup.control360mobile.domain.Role
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.NoticesViewModel

@Composable
internal fun NoticesScreen(
    viewModel: NoticesViewModel,
    role: Role,
    onOpen: (Notice) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val action by viewModel.action.collectAsStateWithLifecycle()
    ScreenColumn(modifier) {
        PageTitle("Notificaciones", "Eventos vinculados a tu cuenta de Control360.")
        action.error?.let { InfoLine(it, R.drawable.ic_warning, Coral) }
        ContentPanel(state.content, viewModel::refresh) { items, _ ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeading("Bandeja", "Actualizar", viewModel::refresh)
                if (items.isEmpty()) {
                    StatePanel("Estás al día", "Las actualizaciones aparecerán en esta bandeja.", R.drawable.ic_notifications)
                } else if (items.any { it.readAt == null }) {
                    OutlinedButton({ viewModel.markRead(null) }, enabled = !action.running) { Text("Marcar todo como leído") }
                }
                items.forEach { notice ->
                    Panel(color = if (notice.readAt == null) PanelHigh else Petrol) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            IconTile(
                                if (notice.productId != null) R.drawable.ic_inventory else R.drawable.ic_notifications,
                                if (notice.readAt == null) Emerald else Mist,
                                38.dp,
                            )
                            Text(notice.message, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        }
                        Text(formatDate(notice.created), color = Mist, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (notice.readAt == null) {
                                TextButton({ viewModel.markRead(notice.id) }, enabled = !action.running) { Text("Marcar leído") }
                            }
                            if (notice.orderId != null || notice.productId != null || notice.kind.startsWith("attendance_") ||
                                (role.canUseIncidents && notice.kind.startsWith("incident_"))
                            ) {
                                TextButton({ onOpen(notice) }) { Text("Ver registro") }
                            }
                        }
                    }
                }
                MoreButton(state.nextPage != null, state.loadingMore, state.moreError, viewModel::more)
            }
        }
    }
}

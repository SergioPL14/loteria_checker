package dev.sergi.loteria.ui.decimos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sergi.loteria.data.model.Decimo
import dev.sergi.loteria.data.source.ResultsAttribution
import dev.sergi.loteria.domain.formatEuro
import dev.sergi.loteria.domain.formatLotteryNumber
import dev.sergi.loteria.notifications.NotificationTexts
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val DRAW_TIMESTAMP_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
private val SPAIN_ZONE: ZoneId = ZoneId.of("Europe/Madrid")

internal fun formatDrawTimestamp(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(SPAIN_ZONE).format(DRAW_TIMESTAMP_FORMATTER)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DecimosScreen(
    viewModel: DecimosViewModel,
    onAdd: () -> Unit,
    onEdit: (Decimo) -> Unit,
    onSimulation: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<Decimo?>(null) }

    pendingDelete?.let { decimo ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Eliminar décimo") },
            text = {
                Text(
                    "¿Seguro que quieres eliminar el décimo " +
                        "${formatLotteryNumber(decimo.number)}?",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        viewModel.deleteDecimo(decimo.id)
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancelar")
                }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Mis décimos") },
                actions = {
                    TextButton(onClick = onSimulation) {
                        Text("Simulación")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = onAdd) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Añadir décimo")
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            DrawStatusCard(state = state, onRefresh = viewModel::refreshResults)

            TotalRow(label = "Total jugado", value = formatEuro(state.totalPlayedCents))
            TotalRow(
                label = "Total ganado",
                value = if (state.hasResults) formatEuro(state.totalWonCents) else "—",
            )

            if (state.hasResults) {
                ResultsAttributionText()
            }

            state.errorMessage?.let { message ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = message,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        TextButton(onClick = viewModel::clearError) {
                            Text("Cerrar")
                        }
                    }
                }
            }

            when {
                state.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                state.decimos.isEmpty() -> {
                    EmptyDecimosState(modifier = Modifier.fillMaxSize())
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = 100.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(state.decimos, key = { item -> item.decimo.id }) { item ->
                            DecimoRow(
                                item = item,
                                hasResults = state.hasResults,
                                onClick = { onEdit(item.decimo) },
                                onDelete = { pendingDelete = item.decimo },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawStatusCard(
    state: DecimosUiState,
    onRefresh: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp, end = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = statusLabel(state.drawStatus),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                TextButton(
                    onClick = onRefresh,
                    enabled = !state.isRefreshing,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                ) {
                    if (state.isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("Actualizar")
                }
            }
            Text(
                text = lastUpdateText(state.lastUpdateMillis),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            state.statusMessage?.let { message ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

private fun statusLabel(status: DrawStatus): String = when (status) {
    DrawStatus.Pending -> "Sorteo 22 dic 2026"
    DrawStatus.NotStarted -> "El sorteo aún no ha comenzado"
    DrawStatus.InGame -> "Sorteo en curso"
    DrawStatus.Finished -> "Sorteo finalizado"
    DrawStatus.Offline -> "Sin conexión"
    is DrawStatus.Error -> "Error al comprobar"
}

private fun lastUpdateText(millis: Long?): String =
    if (millis == null) {
        "Sin datos todavía"
    } else {
        "Última actualización: ${formatDrawTimestamp(millis)}"
    }

@Composable
private fun TotalRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun ResultsAttributionText() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Text(
            text = ResultsAttribution.SOURCE_LABEL,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = ResultsAttribution.NON_OFFICIAL_DISCLAIMER,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyDecimosState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Aún no has añadido ningún décimo",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Guarda tus números de la Lotería de Navidad para comprobar premios y " +
                "simular el sorteo. Pulsa «Añadir décimo» para empezar.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun DecimoRow(
    item: DecimoWithPrize,
    hasResults: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val decimo = item.decimo
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = formatLotteryNumber(decimo.number),
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = FontFamily.Monospace,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${formatEuro(decimo.amountPlayedCents)} jugados",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                decimo.comment?.let { comment ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = comment,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (hasResults) {
                    item.awards.forEach { award ->
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${NotificationTexts.categoryLabel(award.category)}: " +
                                formatEuro(award.scaledCents.cents),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Eliminar décimo ${formatLotteryNumber(decimo.number)}",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

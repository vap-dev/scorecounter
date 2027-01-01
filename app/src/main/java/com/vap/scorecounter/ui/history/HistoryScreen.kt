package com.vap.scorecounter.ui.history

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vap.scorecounter.data.HistoryCsvImportException
import com.vap.scorecounter.data.HistoryImportResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    onBack: () -> Unit,
    onOpenRecord: (Long) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<HistoryRecordUi?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val records = (uiState as? HistoryListUiState.Content)?.records.orEmpty()
    var importBusy by remember { mutableStateOf(false) }
    val openCsv = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            importBusy = true
            try {
                val csv = HistoryCsvFile.read(context, uri)
                val result = viewModel.importCsv(csv)
                Toast.makeText(context, importMessage(result), Toast.LENGTH_LONG).show()
            } catch (exception: HistoryCsvImportException) {
                Toast.makeText(
                    context,
                    exception.message ?: "Некорректный CSV",
                    Toast.LENGTH_LONG
                ).show()
            } catch (_: Exception) {
                Toast.makeText(
                    context,
                    "Не удалось импортировать CSV",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                importBusy = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("История") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            openCsv.launch(
                                arrayOf(
                                    "text/csv",
                                    "text/plain",
                                    "application/octet-stream",
                                    "*/*"
                                )
                            )
                        },
                        enabled = !importBusy
                    ) {
                        Text("Импорт")
                    }
                    if (records.isNotEmpty()) {
                        IconButton(onClick = {
                            val gameName = records.firstOrNull()?.gameName.orEmpty().ifBlank { "Игра" }
                            scope.launch {
                                val file = withContext(Dispatchers.IO) {
                                    runCatching {
                                        HistoryCsvExporter.write(context, records)
                                    }.getOrNull()
                                }
                                if (file == null) {
                                    Toast.makeText(
                                        context,
                                        "Не удалось сформировать CSV",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    HistoryCsvExporter.share(context, file, gameName)
                                }
                            }
                        }) {
                            Icon(Icons.Default.Share, contentDescription = "Переслать CSV")
                        }
                    }
                }
            )
        }
    ) { padding ->
        when (val state = uiState) {
            HistoryListUiState.Loading -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }

            HistoryListUiState.Empty -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "История пока пуста.\nЗаписи появляются при сбросе счётчиков и завершении игры.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            is HistoryListUiState.Content -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.records, key = { it.id }) { record ->
                    HistoryCard(
                        record = record,
                        onClick = { onOpenRecord(record.id) },
                        onDelete = { pendingDelete = record }
                    )
                }
            }
        }
    }

    pendingDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Удалить запись?") },
            text = { Text("Запись от ${formatHistoryDate(record.finishedAt)} будет удалена без возможности восстановления.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        viewModel.delete(record.id)
                    }
                ) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Отмена")
                }
            }
        )
    }
}

private fun importMessage(result: HistoryImportResult): String {
    if (result.importedRecords == 0) {
        return if (result.skippedRows > 0) {
            "Записи не импортированы: некорректных строк ${result.skippedRows}"
        } else {
            "В файле нет записей"
        }
    }
    val imported = "Импортировано записей: ${result.importedRecords}"
    return if (result.skippedRows > 0) {
        "$imported, пропущено строк: ${result.skippedRows}"
    } else {
        imported
    }
}

@Composable
private fun HistoryCard(
    record: HistoryRecordUi,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = formatHistoryDate(record.finishedAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = record.gameName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (record.players.isEmpty()) {
                    Text(
                        text = "Участники не сохранены",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = record.players.joinToString("  •  ") { "${it.name}: ${it.score}" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Удалить запись")
            }
        }
    }
}

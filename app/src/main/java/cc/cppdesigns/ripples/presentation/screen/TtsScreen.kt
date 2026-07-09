package cc.cppdesigns.ripples.presentation.screen

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import cc.cppdesigns.ripples.domain.model.ImportMode
import cc.cppdesigns.ripples.domain.model.ImportedModel
import cc.cppdesigns.ripples.domain.model.TtsSession
import cc.cppdesigns.ripples.presentation.MainViewModel
import cc.cppdesigns.ripples.presentation.components.KaraokeSubtitles
import cc.cppdesigns.ripples.presentation.components.SpeedSlider
import cc.cppdesigns.ripples.presentation.components.VoiceSelector
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TtsScreen(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingTreeUri by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<TtsSession?>(null) }
    val persistPermission = rememberPersistPermission()
    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> if (uri != null) pendingTreeUri = uri.toString() }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val hasQueue = state.segments.isNotEmpty()

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Column(modifier = Modifier.fillMaxHeight().padding(12.dp)) {
                    Text(
                        "Ripples",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 16.dp),
                    )
                    // ---- Settings ----
                    Text("設定", modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
                    ModelDropdown(
                        models = state.models,
                        selected = state.selectedModel,
                        onSelect = viewModel::selectModel,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.size(8.dp))
                    OutlinedButton(
                        onClick = { pickFolder.launch(null) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("匯入模型") }
                    Spacer(Modifier.size(8.dp))
                    VoiceSelector(
                        voices = state.voices,
                        selected = state.selectedVoice,
                        onSelect = viewModel::selectVoice,
                    )
                    Spacer(Modifier.size(8.dp))
                    SpeedSlider(speed = state.speed, onSpeedChange = viewModel::onSpeedChanged)

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    // ---- Sessions ----
                    OutlinedButton(
                        onClick = {
                            viewModel.newSession()
                            scope.launch { drawerState.close() }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Text("  新對話")
                    }
                    Spacer(Modifier.size(8.dp))
                    if (state.sessions.isEmpty()) {
                        Text("尚無紀錄。送出文字後會自動存成一則對話。", modifier = Modifier.padding(8.dp))
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            items(state.sessions, key = { it.id }) { session ->
                                NavigationDrawerItem(
                                    selected = session.id == state.currentSessionId,
                                    label = { Text(session.displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    onClick = {
                                        viewModel.loadSession(session.id)
                                        scope.launch { drawerState.close() }
                                    },
                                    badge = {
                                        Row {
                                            IconButton(onClick = { renameTarget = session }) {
                                                Icon(Icons.Filled.Edit, contentDescription = "重新命名")
                                            }
                                            IconButton(onClick = { viewModel.deleteSession(session.id) }) {
                                                Icon(Icons.Filled.DeleteOutline, contentDescription = "刪除")
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        },
    ) {
        Scaffold { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
            ) {
                // ---- Big content area: editor <-> karaoke ----
                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp)) {
                    if (hasQueue) {
                        KaraokeSubtitles(
                            segments = state.segments,
                            activeIndex = state.activeIndex,
                            segmentProgress = state.segmentProgress,
                            onLineTapped = viewModel::onSubtitleTapped,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        OutlinedTextField(
                            value = state.text,
                            onValueChange = viewModel::onTextChanged,
                            label = { Text("要朗讀的文字") },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                state.status?.let { status ->
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    )
                }

                // ---- Bottom transport controls (no stop) ----
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = viewModel::previousSentence, enabled = hasQueue) {
                        Icon(Icons.Filled.SkipPrevious, contentDescription = "上一句")
                    }
                    FilledIconButton(
                        onClick = viewModel::onPrimaryAction,
                        enabled = state.canPlay || hasQueue,
                        modifier = Modifier.size(72.dp),
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (state.isPlaying) "暫停" else "播放",
                            modifier = Modifier.size(36.dp),
                        )
                    }
                    IconButton(onClick = viewModel::nextSentence, enabled = hasQueue) {
                        Icon(Icons.Filled.SkipNext, contentDescription = "下一句")
                    }
                }
            }
        }
    }

    pendingTreeUri?.let { uri ->
        ImportModeDialog(
            onConfirm = { mode, deleteSource ->
                persistPermission(uri)
                viewModel.onImportPicked(uri, mode, deleteSource)
                pendingTreeUri = null
            },
            onDismiss = { pendingTreeUri = null },
        )
    }

    renameTarget?.let { session ->
        RenameSessionDialog(
            current = session.displayTitle,
            onConfirm = { name ->
                viewModel.renameSession(session.id, name)
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }
}

@Composable
private fun RenameSessionDialog(
    current: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("重新命名") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("標題（留空則用自動標題）") },
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }) { Text("確定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelDropdown(
    models: List<ImportedModel>,
    selected: ImportedModel?,
    onSelect: (ImportedModel) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val enabled = models.isNotEmpty()

    ExposedDropdownMenuBox(
        expanded = expanded && enabled,
        onExpandedChange = { if (enabled) expanded = !expanded },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = selected?.displayName ?: "尚未匯入模型",
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text("模型 (Model)") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = enabled)
                .fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            models.forEach { model ->
                val tag = if (model.mode == ImportMode.COPY_INTO_APP) "已複製" else "引用"
                DropdownMenuItem(
                    text = { Text("${model.displayName}  ·  $tag") },
                    onClick = {
                        onSelect(model)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun ImportModeDialog(
    onConfirm: (ImportMode, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by remember { mutableStateOf(ImportMode.COPY_INTO_APP) }
    var deleteSource by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("匯入方式") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ModeOption(
                    title = "複製到 App 資料夾",
                    subtitle = "載入最快、可長期離線保存",
                    selected = mode == ImportMode.COPY_INTO_APP,
                    onClick = { mode = ImportMode.COPY_INTO_APP },
                )
                ModeOption(
                    title = "直接引用來源路徑",
                    subtitle = "不長期佔用 App 空間（暫存於快取）",
                    selected = mode == ImportMode.REFERENCE_IN_PLACE,
                    onClick = { mode = ImportMode.REFERENCE_IN_PLACE },
                )
                if (mode == ImportMode.COPY_INTO_APP) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = deleteSource, onClick = { deleteSource = !deleteSource })
                            .padding(top = 4.dp),
                    ) {
                        Checkbox(checked = deleteSource, onCheckedChange = { deleteSource = it })
                        Text("複製後刪除原始檔案")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(mode, deleteSource) }) { Text("匯入") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ModeOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick),
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(4.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Returns a callback that persists SAF read access for a picked tree uri. */
@Composable
private fun rememberPersistPermission(): (String) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { uriString ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    Uri.parse(uriString),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
    }
}

package cc.cppdesigns.chat.presentation.screen

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cc.cppdesigns.chat.domain.model.ImportMode
import cc.cppdesigns.chat.domain.model.ImportedModel
import cc.cppdesigns.chat.domain.model.PlaybackPhase
import cc.cppdesigns.chat.presentation.MainViewModel
import cc.cppdesigns.chat.presentation.components.KaraokeSubtitles
import cc.cppdesigns.chat.presentation.components.SessionDrawer
import cc.cppdesigns.chat.presentation.components.SpeedSlider
import cc.cppdesigns.chat.presentation.components.VoiceSelector
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TtsScreen(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingTreeUri by remember { mutableStateOf<String?>(null) }

    val persistPermission = rememberPersistPermission()

    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) pendingTreeUri = uri.toString()
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            SessionDrawer(
                sessions = state.sessions,
                currentSessionId = state.currentSessionId,
                onNewSession = {
                    viewModel.newSession()
                    scope.launch { drawerState.close() }
                },
                onSelectSession = {
                    viewModel.loadSession(it)
                    scope.launch { drawerState.close() }
                },
                onDeleteSession = viewModel::deleteSession,
            )
        },
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("chat · Kokoro TTS (離線)") },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Filled.Menu, contentDescription = "開啟選單")
                        }
                    },
                )
            },
        ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ModelDropdown(
                    models = state.models,
                    selected = state.selectedModel,
                    onSelect = viewModel::selectModel,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { pickFolder.launch(null) }) { Text("匯入模型") }
            }

            VoiceSelector(
                voices = state.voices,
                selected = state.selectedVoice,
                onSelect = viewModel::selectVoice,
            )

            SpeedSlider(speed = state.speed, onSpeedChange = viewModel::onSpeedChanged)

            OutlinedTextField(
                value = state.text,
                onValueChange = viewModel::onTextChanged,
                label = { Text("要朗讀的文字") },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp),
            )

            Button(
                onClick = { if (state.isBusy) viewModel.stop() else viewModel.generateAndPlay() },
                enabled = state.isBusy || state.canPlay,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (state.isBusy) "停止" else "生成並播放")
            }

            state.status?.let { status ->
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.phase == PlaybackPhase.ERROR) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }

            HorizontalDivider()

            if (state.segments.isEmpty()) {
                Text(
                    text = "字幕會在生成後出現，並隨語音移動。點任一句可從該句開始播放。",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                )
            } else {
                KaraokeSubtitles(
                    segments = state.segments,
                    activeIndex = state.activeIndex,
                    segmentProgress = state.segmentProgress,
                    onLineTapped = viewModel::onSubtitleTapped,
                    modifier = Modifier.weight(1f),
                )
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
                    text = { Text("${model.displayName}  ·  $tag  ·  ${model.sizeBytes / 1_000_000}MB") },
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

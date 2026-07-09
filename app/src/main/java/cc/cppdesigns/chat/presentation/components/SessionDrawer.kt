package cc.cppdesigns.chat.presentation.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.cppdesigns.chat.domain.model.TtsSession

/** Gemini-style history drawer: "new chat" + saved sessions. */
@Composable
fun SessionDrawer(
    sessions: List<TtsSession>,
    currentSessionId: String?,
    onNewSession: () -> Unit,
    onSelectSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
) {
    ModalDrawerSheet {
        Column(modifier = Modifier.fillMaxHeight().padding(12.dp)) {
            Text(
                text = "對話紀錄",
                modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 12.dp),
            )
            OutlinedButton(onClick = onNewSession, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text("  新對話")
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            if (sessions.isEmpty()) {
                Text("尚無紀錄。送出文字後會自動存成一則對話。", modifier = Modifier.padding(8.dp))
            } else {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(sessions, key = { it.id }) { session ->
                        NavigationDrawerItem(
                            selected = session.id == currentSessionId,
                            label = {
                                Text(
                                    text = session.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            onClick = { onSelectSession(session.id) },
                            badge = {
                                IconButton(onClick = { onDeleteSession(session.id) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "刪除")
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

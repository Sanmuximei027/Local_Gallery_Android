package com.example.localgallery

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun PhotoTagEditor(
    assigned: List<String>, candidates: List<String>, label: TextStyle,
    onAdd: (String) -> Unit, onCancel: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val search = remember(assigned, candidates) { PhotoTagSearch(assigned, candidates) }
    val name = search.resolve(query)
    val matches = remember(search, query) { search.matches(query) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val ink = Color(0xFF1A1920).copy(alpha = 0.86f)
    val paper = Color(0xFFF8F3EA)
    val shape = RoundedCornerShape(50)
    val cancel = { keyboard?.hide(); onCancel() }
    fun submit(tag: String?) {
        if (tag == null) return
        keyboard?.hide()
        onAdd(tag)
    }
    BackHandler(onBack = cancel)
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }

    if (matches.isNotEmpty()) {
        key(query) {
            LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                items(matches, key = { it }) { tag ->
                    Box(Modifier.heightIn(min = 48.dp).clickable { submit(tag) }, contentAlignment = Alignment.Center) {
                        Text("＋ " + tag.replace('_', ' '), color = paper, style = label,
                            modifier = Modifier.widthIn(max = 230.dp).background(ink, shape)
                                .border(1.dp, paper.copy(alpha = 0.78f), shape)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    if (query.isNotBlank() && name == null) {
        Text(when {
            PhotoTagIndex.normalize(query) != null -> "这张图已有该标签"
            query.trim().length > 40 -> "最多 40 个字符"
            else -> "需含文字，可搭配数字、空格、下划线或短横线"
        }, color = paper, fontSize = 12.sp, modifier = Modifier.background(ink, shape)
            .padding(horizontal = 12.dp, vertical = 4.dp))
    }
    Row(Modifier.heightIn(min = 56.dp).widthIn(max = 312.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f, fill = false).clip(shape).background(ink)
            .border(2.dp, paper, shape).padding(start = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                textStyle = label.copy(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(paper),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit(name) }),
                modifier = Modifier.weight(1f, fill = false).widthIn(min = 80.dp).focusRequester(focus)
                    .semantics { contentDescription = "标签名称" }.padding(vertical = 12.dp),
                decorationBox = { input ->
                    Box {
                        if (query.isEmpty()) Text("输入标签", color = paper.copy(alpha = 0.65f), style = label)
                        input()
                    }
                }
            )
            IconButton(onClick = { submit(name) }, enabled = name != null) {
                Icon(Icons.Default.Check, "添加标签", tint = paper,
                    modifier = Modifier.size(34.dp).background(if (name != null) Color(0xFFE22327)
                        else Color.White.copy(alpha = 0.16f), shape).padding(6.dp))
            }
        }
        IconButton(onClick = cancel) {
            Icon(Icons.Default.Close, "取消输入", tint = paper,
                modifier = Modifier.size(36.dp).background(ink, shape).padding(7.dp))
        }
    }
}

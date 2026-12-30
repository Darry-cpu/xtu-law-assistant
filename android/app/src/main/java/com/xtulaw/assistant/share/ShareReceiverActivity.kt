package com.xtulaw.assistant.share

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.xtulaw.assistant.MainActivity
import com.xtulaw.assistant.XtuLawApp
import com.xtulaw.assistant.data.remote.ParsedCfpDraft
import com.xtulaw.assistant.domain.LawDisciplineClassifier
import com.xtulaw.assistant.ui.common.GlassCard
import com.xtulaw.assistant.ui.common.GlassCircleIconButton
import com.xtulaw.assistant.ui.common.LiquidSegmentedTabs
import com.xtulaw.assistant.ui.common.bounceClickable
import com.xtulaw.assistant.ui.theme.XtuLawTheme
import kotlinx.coroutines.launch

/**
 * 接收系统分享过来的征文链接、纯文本或征文截图，以极简卡片快速核对入库。
 */
class ShareReceiverActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val sharedSubject = intent?.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
        val combinedText = listOf(sharedSubject, sharedText).filter { it.isNotBlank() }.joinToString("\n")
        val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        val sharedImageUri: Uri? = streamUri
            ?: intent?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri

        val repo = (application as XtuLawApp).repository

        setContent {
            XtuLawTheme {
                val scope = rememberCoroutineScope()
                var loading by remember { mutableStateOf(true) }
                var saving by remember { mutableStateOf(false) }
                var draft by remember { mutableStateOf(ParsedCfpDraft()) }
                var statusMsg by remember { mutableStateOf("正在帮你提取征文标题、截稿日期与邮箱…") }

                LaunchedEffect(Unit) {
                    runCatching {
                        repo.ensureSeeded()
                        if (sharedImageUri != null) {
                            repo.parseCfpScreenshot(sharedImageUri)
                        } else {
                            repo.parseCfpInput(combinedText)
                        }
                    }.onSuccess { parsed ->
                        val safeCat = if (parsed.category in listOf("会议", "期刊", "比赛")) parsed.category else "会议"
                        draft = parsed.copy(category = safeCat)
                        statusMsg = parsed.parseMethodNote.ifBlank { "提取完成，确认无误后点保存即可" }
                    }.onFailure { err ->
                        statusMsg = err.message ?: "自动提取失败，可手动补填标题与截稿日"
                    }
                    loading = false
                }

                // 显式 Surface 注入深浅色文字颜色，彻底避免深色模式下顶栏标题变黑
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .imePadding()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = "快速录入法学征文",
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.align(Alignment.Center)
                            )
                            GlassCircleIconButton(
                                icon = Icons.Default.Close,
                                contentDescription = "关闭",
                                onClick = { finish() },
                                modifier = Modifier.align(Alignment.CenterEnd)
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 18.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(14.dp)
                                ) {
                                    if (loading) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(10.dp))
                                    }
                                    Text(statusMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }

                            GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    OutlinedTextField(
                                        value = draft.title,
                                        onValueChange = { draft = draft.copy(title = it) },
                                        label = { Text("征文名称") },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    LiquidSegmentedTabs(
                                        items = listOf("会议", "期刊", "比赛"),
                                        selected = if (draft.category in listOf("会议", "期刊", "比赛")) draft.category else "会议",
                                        labelOf = { it },
                                        onSelect = { draft = draft.copy(category = it) }
                                    )
                                    val selectedTags = LawDisciplineClassifier.parseTagList(draft.disciplineTags)
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "学科方向（点选可修改，最多 3 个）：${selectedTags.ifEmpty { listOf("法学综合") }.joinToString(" / ")}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState())
                                        ) {
                                            LawDisciplineClassifier.STANDARD_DISCIPLINES.forEach { tag ->
                                                val active = tag in selectedTags
                                                Box(
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(
                                                            if (active) MaterialTheme.colorScheme.primary
                                                            else MaterialTheme.colorScheme.surfaceVariant
                                                        )
                                                        .bounceClickable(pressedScale = 0.92f, haptic = true) {
                                                            val next = if (tag == "法学综合") {
                                                                listOf("法学综合")
                                                            } else {
                                                                val cur = selectedTags.filter { it != "法学综合" }.toMutableList()
                                                                if (tag in cur) cur.remove(tag)
                                                                else {
                                                                    if (cur.size >= 3) cur.removeAt(0)
                                                                    cur.add(tag)
                                                                }
                                                                cur.ifEmpty { listOf("法学综合") }
                                                            }
                                                            draft = draft.copy(disciplineTags = next.joinToString(","))
                                                        }
                                                        .padding(horizontal = 11.dp, vertical = 6.dp)
                                                ) {
                                                    Text(
                                                        text = tag,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = draft.deadline,
                                        onValueChange = { draft = draft.copy(deadline = it) },
                                        label = { Text("截稿日期（YYYY-MM-DD）") },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = draft.email,
                                        onValueChange = { draft = draft.copy(email = it) },
                                        label = { Text("投稿邮箱（选填）") },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = draft.organizer,
                                        onValueChange = { draft = draft.copy(organizer = it) },
                                        label = { Text("主办单位（选填）") },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = draft.requirements,
                                        onValueChange = { draft = draft.copy(requirements = it) },
                                        label = { Text("投稿说明（选填）") },
                                        minLines = 2,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    if (saving) return@Button
                                    saving = true
                                    scope.launch {
                                        try {
                                            repo.saveManualCfp(draft)
                                            Toast.makeText(this@ShareReceiverActivity, "已保存到我的征文", Toast.LENGTH_SHORT).show()
                                            startActivity(
                                                Intent(this@ShareReceiverActivity, MainActivity::class.java).apply {
                                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                                }
                                            )
                                            finish()
                                        } catch (e: Exception) {
                                            saving = false
                                            Toast.makeText(this@ShareReceiverActivity, "保存失败：${e.message}", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                enabled = !loading && !saving && draft.title.isNotBlank(),
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text(if (saving) "正在保存…" else "保存到我的征文", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}

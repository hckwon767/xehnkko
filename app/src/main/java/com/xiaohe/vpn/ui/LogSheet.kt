package com.xiaohe.vpn.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.xiaohe.vpn.EngineBridge
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val LOG_TAIL = 80

/** 에러로 칠할 로그 키워드(중국어/한국어/영어). 한자는 이스케이프로 써서 현지화 스크립트가 건드리지 않게 한다. */
private val ERROR_WORDS = listOf("\u5931\u8d25", "\u9519\u8bef", "\uc2e4\ud328", "\uc624\ub958", "fail", "error")

/** 숨김 로그 화면: 설정 맨 아래 버전 문구를 5초 이상 누르면 열린다. */
@Composable
fun XLogSheet(logs: List<String>, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    MinimalBottomSheet(
        title = "실행 로그 (${logs.size})",
        onDismiss = onDismiss,
        actions = {
            TextButton(
                onClick = {
                    val text = EngineBridge.logsText()
                    if (text.isNotBlank()) {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("xvpn log", text))
                    }
                },
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) {
                Icon(Icons.Filled.ContentCopy, null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("복사")
            }
            TextButton(
                onClick = { shareLogs(ctx) },
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) {
                Icon(Icons.Filled.Share, null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("공유")
            }
        },
    ) {
        val visible = remember(logs) { logs.takeLast(LOG_TAIL).reversed() }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp, max = 440.dp)
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(AppRadius.Control))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentPadding = PaddingValues(12.dp),
        ) {
            if (visible.isEmpty()) {
                item(key = "empty") {
                    Text(
                        "로그가 아직 없어요",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(visible) { line ->
                    val isError = ERROR_WORDS.any { line.contains(it, ignoreCase = true) }
                    Text(
                        line,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                        ),
                        color = if (isError) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 1.5.dp),
                    )
                }
            }
        }
    }
}

private fun shareLogs(ctx: Context) {
    val text = EngineBridge.logsText()
    if (text.isBlank()) {
        EngineBridge.note("[ui] 공유할 로그가 없습니다")
        return
    }
    try {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val dir = File(ctx.cacheDir, "logs").apply { mkdirs() }
        val f = File(dir, "xvpn-log-$stamp.txt").apply { writeText(text) }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "XVpn 로그")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "로그 공유"))
    } catch (t: Throwable) {
        EngineBridge.note("[ui] 로그 공유 실패: ${t.message}")
    }
}

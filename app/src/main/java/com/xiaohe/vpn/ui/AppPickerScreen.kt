package com.xiaohe.vpn.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap

/** 선택할 수 있는 앱 한 개. */
data class InstalledApp(val pkg: String, val label: String)

fun loadLaunchableApps(ctx: Context): List<InstalledApp> {
    val pm = ctx.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
    } else {
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(intent, 0)
    }
    val seen = HashSet<String>()
    val out = ArrayList<InstalledApp>(resolved.size)
    for (ri in resolved) {
        val pkg = ri.activityInfo?.packageName ?: continue
        if (pkg == ctx.packageName) continue
        if (!seen.add(pkg)) continue
        val label = try {
            ri.loadLabel(pm).toString()
        } catch (_: Throwable) {
            pkg
        }
        out.add(InstalledApp(pkg, label.ifBlank { pkg }))
    }
    return out.sortedBy { it.label.lowercase() }
}

fun parsePackageList(raw: String): Set<String> =
    raw.split(',', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

fun formatPackageList(pkgs: Collection<String>): String =
    pkgs.sorted().joinToString(",")

fun encodeSelectedApps(pkgs: Set<String>): String = formatPackageList(pkgs)

/**
 * 앱 선택 화면: 상단 바(뒤로 · 제목 · 저장) + 검색창 + 선택 개수/모두 선택/모두 해제 + 앱 목록 카드.
 * [lang] 은 예전 호출부와의 호환을 위해 남겨 둔 값이며 사용하지 않는다.
 */
@Composable
fun AppPickerScreen(
    initial: Set<String>,
    lang: String = "ko",
    onApply: (Set<String>) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val apps = remember { loadLaunchableApps(ctx) }
    var selected by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }

    val shown = remember(apps, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) apps
        else apps.filter { it.label.lowercase().contains(q) || it.pkg.lowercase().contains(q) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // 상단 바
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(start = 6.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
            }
            Text(
                "앱 선택",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            XButton("저장", onClick = { onApply(selected) })
        }

        // 검색창
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            singleLine = true,
            leadingIcon = {
                Icon(
                    Icons.Filled.Search,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.Clear, contentDescription = "지우기", modifier = Modifier.size(18.dp))
                    }
                }
            },
            placeholder = { Text("앱 이름 또는 패키지명 검색") },
            shape = RoundedCornerShape(AppRadius.Control),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
            ),
            textStyle = MaterialTheme.typography.bodyMedium,
        )

        // 선택 개수 / 모두 선택 / 모두 해제
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(AppRadius.Pill),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    "${selected.size} / ${apps.size} 선택됨",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { selected = selected + shown.map { it.pkg } }) {
                Text("모두 선택", style = MaterialTheme.typography.labelLarge)
            }
            TextButton(onClick = { selected = selected - shown.map { it.pkg }.toSet() }) {
                Text("모두 해제", style = MaterialTheme.typography.labelLarge)
            }
        }

        // 앱 목록
        Surface(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            shape = RoundedCornerShape(AppRadius.Card),
            color = MaterialTheme.colorScheme.surface,
        ) {
            when {
                apps.isEmpty() -> EmptyNote(
                    "앱 목록을 불러오지 못했어요.\n앱 목록 읽기 권한을 확인해 주세요.",
                    isError = true,
                )

                shown.isEmpty() -> EmptyNote("검색 결과가 없어요.", isError = false)

                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(shown, key = { _, app -> app.pkg }) { idx, app ->
                        val checked = app.pkg in selected
                        AppRow(
                            app = app,
                            checked = checked,
                            onToggle = {
                                selected = if (checked) selected - app.pkg else selected + app.pkg
                            },
                        )
                        if (idx < shown.lastIndex) XDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyNote(text: String, isError: Boolean) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AppRow(app: InstalledApp, checked: Boolean, onToggle: () -> Unit) {
    val ctx = LocalContext.current
    // 화면에 보이는 항목만 아이콘을 읽는다(LazyColumn). 실패하면 아이콘 없이 표시.
    val icon = remember(app.pkg) {
        runCatching { ctx.packageManager.getApplicationIcon(app.pkg).toBitmap(96, 96).asImageBitmap() }
            .getOrNull()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = null,
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)),
            )
        } else {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                app.label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (checked) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                app.pkg,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
    }
}

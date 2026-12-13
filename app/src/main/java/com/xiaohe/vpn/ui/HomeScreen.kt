package com.xiaohe.vpn.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.xiaohe.vpn.AppSettings
import com.xiaohe.vpn.EngineBridge
import com.xiaohe.vpn.PROTOCOLS
import com.xiaohe.vpn.VpnState
import com.xiaohe.vpn.countryDisplayName
import com.xiaohe.vpn.flagEmoji
import com.xiaohe.vpn.protoLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * XVpn 홈: 위(로고·설정) / 가운데(연결 버튼·상태·IP) / 아래(통계·프로토콜) 세 구역.
 * 가운데 구역이 남는 높이를 모두 차지하고 그 안에서 중앙에 놓이므로 화면 크기와 무관하게 고르게 분포된다.
 */
@Composable
fun HomeScreen(
    state: VpnState,
    settings: AppSettings,
    onToggle: () -> Unit,
    onProtoChange: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val ctx = LocalContext.current
    val dark = LocalXDark.current

    // 연결 전에는 내 공인 IP 를, 연결 중에는 1초마다 상태를 갱신한다.
    LaunchedEffect(state.isConnected) {
        if (!state.isConnected) {
            withContext(Dispatchers.IO) { EngineBridge.refreshLocalIp(ctx) }
        }
    }
    LaunchedEffect(state.isConnected, state.isBusy) {
        if (state.isConnected || state.isBusy) {
            while (true) {
                EngineBridge.refresh()
                delay(1_000)
            }
        } else {
            EngineBridge.refresh()
        }
    }

    var showSelector by remember { mutableStateOf(false) }

    val glowTarget = when {
        state.isConnected -> XColors.Online
        state.isBusy -> XColors.Busy
        else -> XColors.Violet
    }
    val glow by animateColorAsState(glowTarget, tween(600), label = "homeGlow")
    val glowAlpha = if (dark) 0.28f else 0.16f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        HomeTopBar(onOpenSettings)

        // 가운데 구역: 남는 높이를 전부 차지하고, 내용은 그 안에서 세로 중앙(약간 위)에 둔다.
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .drawBehind {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(glow.copy(alpha = glowAlpha), Color.Transparent),
                            center = Offset(size.width / 2f, size.height * 0.42f),
                            radius = size.width * 1.1f,
                        ),
                    )
                },
        ) {
            // 연결 버튼 크기는 남는 높이에 맞춰 170~280dp 사이에서 정한다.
            val orbSize = (maxHeight - 210.dp).coerceIn(170.dp, 280.dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ConnectOrb(state = state, onToggle = onToggle, orb = orbSize)
                Spacer(Modifier.height(8.dp))
                StatusText(state)
                Spacer(Modifier.height(18.dp))
                IpChip(state = state, onRetry = { EngineBridge.refreshSubExitInfo(ctx) })
            }
        }

        // 아래 구역
        StatsCard(state)
        Spacer(Modifier.height(14.dp))
        ProfileCard(
            proto = settings.proto,
            onOpenSelector = { showSelector = true },
        )
        Spacer(Modifier.height(22.dp))
    }

    if (showSelector) {
        ProtocolSheet(
            current = settings.proto,
            switching = state.isConnected || state.isBusy,
            onSelect = { proto ->
                showSelector = false
                onProtoChange(proto)
            },
            onDismiss = { showSelector = false },
        )
    }
}

@Composable
private fun HomeTopBar(onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        XLogoMark(Modifier.size(34.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            "XVpn",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onOpenSettings) {
            Icon(
                Icons.Outlined.Settings,
                contentDescription = "설정",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 큰 원형 연결 버튼. 연결 중엔 호가 돌고, 연결되면 물결이 퍼진다. */
@Composable
private fun ConnectOrb(state: VpnState, onToggle: () -> Unit, orb: Dp) {
    val connected = state.isConnected
    val busy = state.isBusy

    val infinite = rememberInfiniteTransition(label = "orb")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse",
    )
    val sweep by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep",
    )

    val c1 by animateColorAsState(
        when {
            connected -> XColors.OnlineDeep
            busy -> Color(0xFFD97706)
            else -> XColors.Violet
        },
        tween(500), label = "orbC1",
    )
    val c2 by animateColorAsState(
        when {
            connected -> XColors.Online
            busy -> XColors.Busy
            else -> XColors.Cyan
        },
        tween(500), label = "orbC2",
    )
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)

    Box(modifier = Modifier.size(orb), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val center = this.center
            val outer = size.minDimension / 2f
            val scale = orb.toPx() / 270.dp.toPx()
            val face = 78.dp.toPx() * scale
            val ring = face + 15.dp.toPx() * scale

            // 바깥 광채
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        c2.copy(alpha = if (connected) 0.40f else if (busy) 0.26f else 0.16f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = outer,
                ),
                radius = outer,
                center = center,
            )
            // 연결됨: 퍼지는 물결 두 겹
            if (connected) {
                for (k in 0..1) {
                    val p = (pulse + k * 0.5f) % 1f
                    drawCircle(
                        color = c2.copy(alpha = (1f - p) * 0.38f),
                        radius = ring + (outer - ring) * p,
                        center = center,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }
            // 트랙 + 진행 호
            drawCircle(color = track, radius = ring, center = center, style = Stroke(width = 5.dp.toPx()))
            if (busy) {
                drawArc(
                    color = c2,
                    startAngle = sweep,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(center.x - ring, center.y - ring),
                    size = Size(ring * 2, ring * 2),
                    style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round),
                )
            } else {
                drawCircle(
                    color = c2.copy(alpha = if (connected) 0.95f else 0.45f),
                    radius = ring,
                    center = center,
                    style = Stroke(width = 3.dp.toPx()),
                )
            }
            // 버튼 면
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(c1, c2),
                    start = Offset(center.x - face, center.y - face),
                    end = Offset(center.x + face, center.y + face),
                ),
                radius = face,
                center = center,
            )
        }
        Box(
            modifier = Modifier
                .size(orb * (156f / 270f))
                .clip(CircleShape)
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.PowerSettingsNew,
                contentDescription = if (connected || busy) "연결 해제" else "연결",
                tint = Color.White,
                modifier = Modifier.size(orb * (58f / 270f)),
            )
        }
    }
}

@Composable
private fun StatusText(state: VpnState) {
    val title = when {
        state.isConnected -> "연결됨"
        state.state == "stopping" -> "해제 중…"
        state.isBusy -> "연결 중…"
        else -> "연결 안 됨"
    }
    val titleColor = when {
        state.isConnected -> XColors.Online
        state.isBusy -> XColors.Busy
        else -> MaterialTheme.colorScheme.onBackground
    }
    val sub = when {
        state.isConnected -> formatUptime(state.uptimeMs)
        state.isBusy -> "잠시만 기다려 주세요"
        else -> "버튼을 눌러 연결하세요"
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold,
            color = titleColor,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            sub,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = if (state.isConnected) FontFamily.Monospace else FontFamily.Default,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun IpChip(state: VpnState, onRetry: () -> Unit) {
    val unresolved = state.isConnected && state.exitInfoState in setOf("pending", "failed")
    val cc = if (unresolved) "" else state.displayCountry.uppercase()
    val failed = state.isConnected && state.exitInfoState == "failed"
    val ip = state.displayIp
    val label = when {
        state.isConnected && state.exitInfoState == "pending" -> "확인 중…"
        failed -> "확인 실패 · 다시 시도"
        ip.isBlank() -> "확인 중…"
        else -> ip
    }
    val shape = RoundedCornerShape(AppRadius.Pill)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = if (failed) Modifier.clip(shape).clickable(onClick = onRetry) else Modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (cc.isBlank()) "🌐" else flagEmoji(cc), fontSize = 22.sp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    if (state.isConnected) "출구 IP" else "내 IP",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            if (cc.isNotBlank()) {
                Spacer(Modifier.width(12.dp))
                Text(
                    countryDisplayName(cc, Locale.KOREAN),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun StatsCard(state: VpnState) {
    val on = state.isConnected
    XCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatCell(
                modifier = Modifier.weight(1f),
                icon = { tint -> Icon(Icons.Filled.ArrowDownward, null, tint = tint, modifier = Modifier.size(16.dp)) },
                label = "다운로드",
                value = if (on) formatBps(state.downBps) else "—",
                sub = if (on) formatBytes(state.downTotal) else "",
            )
            StatCell(
                modifier = Modifier.weight(1f),
                icon = { tint -> Icon(Icons.Filled.ArrowUpward, null, tint = tint, modifier = Modifier.size(16.dp)) },
                label = "업로드",
                value = if (on) formatBps(state.upBps) else "—",
                sub = if (on) formatBytes(state.upTotal) else "",
            )
            StatCell(
                modifier = Modifier.weight(1f),
                icon = { tint -> Icon(Icons.Filled.Speed, null, tint = tint, modifier = Modifier.size(16.dp)) },
                label = "지연",
                value = if (on) formatLatency(state.latencyMs) else "—",
                sub = "",
            )
        }
    }
}

@Composable
private fun StatCell(
    modifier: Modifier,
    icon: @Composable (Color) -> Unit,
    label: String,
    value: String,
    sub: String,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            icon(MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(4.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
        if (sub.isNotBlank()) {
            Text(
                sub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ProfileCard(
    proto: String,
    onOpenSelector: () -> Unit,
) {
    XCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(AppRadius.Card))
                .clickable(onClick = onOpenSelector)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "프로토콜",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    protoLabel(proto),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProtocolSheet(
    current: String,
    switching: Boolean,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    MinimalBottomSheet(
        title = "프로토콜 선택" + if (switching) " (선택하면 다시 연결돼요)" else "",
        onDismiss = onDismiss,
    ) {
        PROTOCOLS.forEach { p ->
            XPickRow(
                title = p.label,
                selected = p.id == current,
                onClick = { if (p.ready) onSelect(p.id) },
            )
        }
    }
}

package com.xiaohe.vpn.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import com.xiaohe.vpn.AppSettings
import com.xiaohe.vpn.BuildConfig
import com.xiaohe.vpn.EngineBridge
import com.xiaohe.vpn.LocalNetwork
import com.xiaohe.vpn.SubSource
import com.xiaohe.vpn.SubSources
import com.xiaohe.vpn.VpnGateNode
import com.xiaohe.vpn.VpnState
import com.xiaohe.vpn.countryDisplayName
import com.xiaohe.vpn.flagEmoji
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.Locale

/**
 * XVpn 설정: 한 페이지에 섹션 카드로 모았다. 하위 메뉴 없음(앱 선택 화면만 예외).
 */
@Composable
fun SettingsScreen(
    state: VpnState,
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    onPickApps: () -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val busy = state.isConnected || state.isBusy

    var showLogs by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    val splitCount = remember(settings.splitApps) { parsePackageList(settings.splitApps).size }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
            }
            Text(
                "설정",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            // ───────── 연결 ─────────
            XSectionTitle("연결")
            XCard {
                XChoiceRow(
                    title = "접속 모드",
                    subtitle = if (settings.isProxyMode) "로컬 SOCKS5 포트만 열어요" else "기기 전체 트래픽을 VPN으로 보내요",
                    options = listOf("vpn" to "VPN", "proxy" to "프록시 전용"),
                    selected = settings.mode,
                    enabled = !busy,
                    onSelect = { onChange(settings.copy(mode = it)) },
                )
                XDivider()
                XSwitchRow(
                    title = "앱 시작 시 자동 연결",
                    checked = settings.autoConnect,
                    onChange = { onChange(settings.copy(autoConnect = it)) },
                )
            }

            // ───────── 라우팅 ─────────
            XSectionTitle("라우팅")
            XCard {
                XChoiceRow(
                    title = "경로 정책",
                    subtitle = if (settings.rulePolicy == "bypass-cn") "중국 IP 대역은 VPN을 거치지 않아요" else "모든 트래픽을 VPN으로 보내요",
                    options = listOf("global" to "전체", "bypass-cn" to "중국 직접 연결"),
                    selected = if (settings.rulePolicy == "bypass-cn") "bypass-cn" else "global",
                    onSelect = { policy ->
                        onChange(settings.copy(rulePolicy = policy))
                        EngineBridge.syncRules(ctx, policy, settings.ruleText)
                    },
                )
                XDivider()
                XChoiceRow(
                    title = "앱별 분리",
                    subtitle = when {
                        settings.isProxyMode -> "VPN 모드에서만 사용할 수 있어요"
                        settings.splitMode == "proxy" -> "선택한 앱만 VPN을 사용해요"
                        settings.splitMode == "direct" -> "선택한 앱은 VPN을 거치지 않아요"
                        else -> "모든 앱이 VPN을 사용해요"
                    },
                    options = listOf("off" to "끄기", "proxy" to "선택 앱만", "direct" to "선택 앱 제외"),
                    selected = settings.splitMode,
                    enabled = !settings.isProxyMode,
                    onSelect = { onChange(settings.copy(splitMode = it)) },
                )
                if (!settings.isProxyMode && settings.splitMode != "off") {
                    XDivider()
                    XValueRow(
                        title = "앱 선택",
                        value = if (splitCount == 0) "선택 안 함" else "${splitCount}개",
                        subtitle = if (splitCount == 0) "앱을 선택해야 적용돼요" else "",
                        onClick = onPickApps,
                    )
                }
            }

            // ───────── 네트워크 ─────────
            XSectionTitle("네트워크")
            XCard {
                XTextRow(
                    title = "DNS 서버",
                    subtitle = "쉼표로 여러 개를 입력할 수 있어요",
                    value = settings.dns,
                    placeholder = "1.1.1.1",
                    onCommit = { onChange(settings.copy(dns = it)) },
                )
                XDivider()
                XSwitchRow(
                    title = "DNS 누수 방지",
                    subtitle = "DNS 요청이 VPN 밖으로 새지 않게 막아요",
                    checked = settings.dnsGuard,
                    onChange = { onChange(settings.copy(dnsGuard = it)) },
                )
                XDivider()
                XSwitchRow(
                    title = "IPv6 사용",
                    checked = settings.ipv6,
                    onChange = { onChange(settings.copy(ipv6 = it)) },
                )
                XDivider()
                XTextRow(
                    title = "MTU",
                    subtitle = "연결이 불안정할 때만 바꾸세요 (1000–1500)",
                    value = settings.mtu.toString(),
                    keyboard = KeyboardType.Number,
                    onCommit = { v ->
                        val n = v.trim().toIntOrNull()
                        if (n != null && n in 1000..1500) onChange(settings.copy(mtu = n))
                    },
                )
            }

            // ───────── 로컬 프록시 ─────────
            XSectionTitle("로컬 프록시")
            XCard {
                if (!settings.isProxyMode) {
                    XSwitchRow(
                        title = "로컬 SOCKS5 프록시",
                        subtitle = "VPN을 쓰면서 다른 기기에 프록시로 공유해요 (인증 없음)",
                        checked = settings.localProxy,
                        onChange = { onChange(settings.copy(localProxy = it)) },
                    )
                    XDivider()
                }
                XTextRow(
                    title = "포트",
                    value = settings.proxyPort.toString(),
                    keyboard = KeyboardType.Number,
                    onCommit = { v ->
                        val n = v.trim().toIntOrNull()
                        if (n != null && n in 1..65535) onChange(settings.copy(proxyPort = n))
                    },
                )
                XDivider()
                XSwitchRow(
                    title = "같은 네트워크의 기기 허용",
                    subtitle = "공용 Wi-Fi에서는 켜지 마세요",
                    checked = settings.proxyLan,
                    onChange = { onChange(settings.copy(proxyLan = it)) },
                )
                if (settings.isProxyMode || settings.localProxy || settings.proxyLan) {
                    XDivider()
                    val listened = state.socks.ifBlank { settings.proxyListenAddr() }
                    val lanIp = LocalNetwork.ipv4(ctx)
                    val shown = if (listened.startsWith("0.0.0.0:")) {
                        lanIp.ifBlank { "0.0.0.0" } + listened.removePrefix("0.0.0.0")
                    } else {
                        listened
                    }
                    XValueRow(title = "프록시 주소", value = shown, onClick = {})
                }
            }

            // ───────── 안정성 · 화면 ─────────
            XSectionTitle("기타")
            XCard {
                XSwitchRow(
                    title = "연결 상태 감시",
                    subtitle = "끊기거나 멈추면 자동으로 다시 연결해요",
                    checked = settings.healthGuard,
                    onChange = { onChange(settings.copy(healthGuard = it)) },
                )
                XDivider()
                XChoiceRow(
                    title = "테마",
                    options = listOf("dark" to "다크", "light" to "라이트", "auto" to "시스템"),
                    selected = settings.theme.let { if (it == "light" || it == "auto") it else "dark" },
                    onSelect = { onChange(settings.copy(theme = it)) },
                )
            }

            Spacer(Modifier.height(26.dp))
            // 버전 문구를 5초 이상 누르고 있으면 숨겨진 로그 화면이 열린다.
            Text(
                "XVpn ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            val startedAt = System.currentTimeMillis()
                            val up = withTimeoutOrNull(5_000L) { waitForUpOrCancellation() }
                            // 시간 초과(손가락을 5초 유지)일 때만 연다. 스크롤 등으로 일찍 취소된 경우는 무시.
                            if (up == null && System.currentTimeMillis() - startedAt >= 4_900L) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                showLogs = true
                                waitForUpOrCancellation()
                            }
                        }
                    }
                    .padding(vertical = 14.dp),
            )
            Spacer(Modifier.height(28.dp))
        }
    }

    if (showLogs) {
        XLogSheet(logs = state.logs, onDismiss = { showLogs = false })
    }
}

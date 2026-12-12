package com.xiaohe.vpn.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaohe.vpn.AppLang
import com.xiaohe.vpn.AppSettings
import com.xiaohe.vpn.EngineBridge
import com.xiaohe.vpn.LANG_OPTIONS
import com.xiaohe.vpn.LocalNetwork
import com.xiaohe.vpn.NodeSpeedStore
import com.xiaohe.vpn.VpnGateNode
import com.xiaohe.vpn.VpnState
import com.xiaohe.vpn.countryDisplayName
import com.xiaohe.vpn.flagEmoji
import com.xiaohe.vpn.tr
import com.xiaohe.vpn.vpnGateNodeOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * 极简设置页：分层分组列表 + Accordion 折叠高级项 + Bottom Sheet 选择器。
 * 保留全部既有配置项与底层逻辑，清理长篇说明文案与重复入口。
 */
@Composable
fun SettingsScreen(
    state: VpnState,
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    onClearLogs: () -> Unit,
    onPickApps: () -> Unit,
    onOpenLanShare: () -> Unit,
    onOpenMode: () -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val lang = settings.lang
    val locale = if (AppLang.isEnglish(lang)) Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE

    // Psiphon 地区状态
    var regionPicker by remember { mutableStateOf(false) }
    var exitRegions by remember { mutableStateOf(emptyList<String>()) }
    var regionUpdating by remember { mutableStateOf(false) }
    var regionUpdateError by remember { mutableStateOf("") }
    var regionTouched by remember { mutableStateOf(false) }
    var regionProbing by remember { mutableStateOf(false) }
    var regionProbes by remember { mutableStateOf(mapOf<String, EngineBridge.PsiphonProbeUi>()) }
    var regionUpdateJob by remember { mutableStateOf<Job?>(null) }
    var regionProbeJob by remember { mutableStateOf<Job?>(null) }
    val regionScope = rememberCoroutineScope()

    fun updateRegions() {
        if (regionUpdating) return
        regionUpdating = true
        regionUpdateError = ""
        regionUpdateJob = regionScope.launch {
            try {
                val res = withContext(Dispatchers.IO) { EngineBridge.refreshPsiphonRegionsWithStatus(ctx) }
                exitRegions = res.regions
                regionUpdateError = if (res.ok) "" else res.error.ifBlank {
                    tr(lang, "지역 목록 업데이트실패일정을 확인해 보세요.", "Failed to update regions")
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
            } finally {
                regionUpdating = false
            }
        }
    }

    fun probeRegions() {
        if (regionProbing || exitRegions.isEmpty()) return
        regionProbing = true
        regionUpdateError = ""
        regionProbes = emptyMap()
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        EngineBridge.regionProbeListener = { region, ms, bps, ok, err ->
            main.post {
                regionProbes = regionProbes + (region to EngineBridge.PsiphonProbeUi(ms, bps, ok, err))
            }
        }
        regionProbeJob = regionScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    EngineBridge.probePsiphonRegions(ctx, exitRegions)
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
            } finally {
                EngineBridge.regionProbeListener = null
                regionProbing = false
            }
        }
    }

    LaunchedEffect(settings.psiphon, regionPicker) {
        if (!settings.psiphon) {
            exitRegions = emptyList()
            return@LaunchedEffect
        }
        exitRegions = withContext(Dispatchers.IO) { EngineBridge.psiphonRegions(ctx) }
        // 读回上次测出的地区延迟：重进页面/重启 App 后仍然显示并按它排序，
        // 不用为看结果再等一两分钟。没测过就是空表，不影响任何逻辑。
        if (regionProbes.isEmpty()) {
            val saved = withContext(Dispatchers.IO) { EngineBridge.loadRegionProbes(ctx) }
            if (saved.isNotEmpty()) regionProbes = saved
        }
        if (regionPicker && exitRegions.isEmpty() && !regionTouched) {
            regionTouched = true
            updateRegions()
        }
    }

    // OpenVPN 节点状态
    var nodePicker by remember { mutableStateOf(false) }
    var nodeVersion by remember { mutableStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var probing by remember { mutableStateOf(false) }
    var probeJob by remember { mutableStateOf<Job?>(null) }
    var refreshJob by remember { mutableStateOf<Job?>(null) }
    val ovpnScope = rememberCoroutineScope()
    val nodes = remember(settings.openvpn, nodeVersion) {
        if (settings.openvpn) EngineBridge.vpnGateNodes(ctx) else emptyList()
    }

    // 弹层与折叠状态
    var splitSheetOpen by remember { mutableStateOf(false) }
    var rulesSheetOpen by remember { mutableStateOf(false) }
    var clearLogsConfirm by remember { mutableStateOf(false) }
    var advancedExpanded by remember { mutableStateOf(false) }
    var routingExpanded by remember { mutableStateOf(false) }

    // 大陆路由表状态
    var cnInfo by remember { mutableStateOf<String?>(null) }
    var updatingCn by remember { mutableStateOf(false) }
    var cnActionMsg by remember { mutableStateOf("") }
    var cnActionErr by remember { mutableStateOf(false) }
    val cnScope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        cnInfo = withContext(Dispatchers.IO) { EngineBridge.cnRoutesText(ctx) }
    }

    val egressMode = when {
        settings.psiphon -> "psiphon"
        settings.openvpn -> "openvpn"
        else -> "direct"
    }

    val lanIp = LocalNetwork.ipv4(ctx)
    val listened = state.socks.ifBlank { settings.proxyListenAddr() }
    val shownAddr = if (listened.startsWith("0.0.0.0:")) {
        lanIp.ifBlank { "0.0.0.0" } + listened.removePrefix("0.0.0.0")
    } else {
        listened
    }
    val proxyActive = settings.isProxyMode || settings.localProxy || settings.proxyLan

    val splitAppsCount = remember(settings.splitApps) {
        parsePackageList(settings.splitApps).size
    }
    val splitMissingApps = settings.splitMode != "off" && splitAppsCount == 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        MinimalTopBar(
            title = tr(lang, "설정", "Settings"),
            backLabel = tr(lang, "뒤로", "Back"),
            onBack = onBack,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            // ---------------- 连接与路由 ----------------
            GroupHeader(tr(lang, "연결 및 수출", "Connection & Egress"))
            GroupedCard {
                NavSettingRow(
                    title = tr(lang, "전보 모형", "Tunnel mode"),
                    value = if (settings.isSubscription) tr(lang, "구독 모형", "Subscription")
                    else "WARP",
                    valueColor = MaterialTheme.colorScheme.primary,
                    onClick = onOpenMode,
                )
                RowDivider()
                SegmentedSettingRow(
                    title = tr(lang, "수용방식", "Mode"),
                    subtitle = if (settings.isProxyMode) {
                        tr(lang, "로컬 SOCKS5 포트만 열 수 있습니다", "Local SOCKS5 only")
                    } else {
                        tr(lang, "시스템 VPN가 트래픽을 처리합니다", "System VPN tunnel")
                    },
                    options = listOf(
                        "vpn" to tr(lang, "VPN 모델", "VPN"),
                        "proxy" to tr(lang, "에이전트", "Proxy"),
                    ),
                    selected = settings.mode,
                    onSelect = { onChange(settings.copy(mode = it)) },
                )
                RowDivider()
                SegmentedSettingRow(
                    title = tr(lang, "최종 수출", "Egress"),
                    subtitle = if (settings.isProxyMode) {
                        tr(lang, "VPN 모델만 사용할 수 있습니다", "VPN mode only")
                    } else {
                        ""
                    },
                    options = listOf(
                        "direct" to tr(lang, "직접 연결", "Direct"),
                        "psiphon" to "Psiphon",
                        "openvpn" to "OpenVPN",
                    ),
                    selected = egressMode,
                    enabled = !settings.isProxyMode,
                    onSelect = { chosen ->
                        when (chosen) {
                            "psiphon" -> onChange(settings.copy(psiphon = true, openvpn = false))
                            "openvpn" -> onChange(settings.copy(psiphon = false, openvpn = true))
                            else -> onChange(settings.copy(psiphon = false, openvpn = false))
                        }
                    },
                )
                AnimatedVisibility(
                    visible = !settings.isProxyMode && (settings.psiphon || settings.openvpn),
                    enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                    exit = shrinkVertically(tween(180)) + fadeOut(tween(140)),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        RowDivider()
                        if (settings.psiphon) {
                            val offered = settings.exitRegion.isEmpty() ||
                                exitRegions.isEmpty() ||
                                exitRegions.contains(settings.exitRegion)
                            NavSettingRow(
                                title = tr(lang, "수출 지역", "Exit region"),
                                subtitle = if (!offered) tr(lang, "현재 목록은 이 지역이 없습니다", "Not in current region list") else "",
                                value = if (settings.exitRegion.isEmpty()) {
                                    tr(lang, "자동화", "Auto")
                                } else {
                                    "${flagEmoji(settings.exitRegion)} ${countryDisplayName(settings.exitRegion, locale)}"
                                },
                                valueColor = if (!offered) MaterialTheme.colorScheme.error else null,
                                onClick = { regionPicker = true },
                            )
                        } else {
                            NavSettingRow(
                                title = tr(lang, "노트 및 지역", "Node & region"),
                                value = openvpnSummary(settings, nodes, lang, locale),
                                onClick = { nodePicker = true },
                            )
                        }
                    }
                }
            }

            // ---------------- 分流与共享 ----------------
            GroupHeader(tr(lang, "분배 및 공유", "Apps & Sharing"))
            GroupedCard {
                NavSettingRow(
                    title = tr(lang, "애플리케이션 에이전트", "Split tunneling"),
                    subtitle = when {
                        settings.isProxyMode -> tr(lang, "VPN 모델만 사용할 수 있습니다", "VPN mode only")
                        splitMissingApps -> tr(lang, "아직 선택되지 않은 응용 프로그램", "No apps selected")
                        else -> ""
                    },
                    value = when {
                        settings.isProxyMode -> tr(lang, "사용할 수 없습니다", "Unavailable")
                        settings.splitMode == "off" -> tr(lang, "폐쇄", "Off")
                        settings.splitMode == "proxy" -> tr(lang, "에이전트 ${splitAppsCount} 한 번 더", "Proxy $splitAppsCount")
                        else -> tr(lang, "직접 연결 ${splitAppsCount} 한 번 더", "Bypass $splitAppsCount")
                    },
                    valueColor = if (!settings.isProxyMode && splitMissingApps) MaterialTheme.colorScheme.error else null,
                    enabled = !settings.isProxyMode,
                    onClick = { splitSheetOpen = true },
                )
                RowDivider()
                NavSettingRow(
                    title = tr(lang, "로컬 에이전트와 로컬 네트워크 공유", "Local proxy & LAN share"),
                    value = if (proxyActive) shownAddr else tr(lang, "폐쇄", "Off"),
                    valueColor = if (state.socks.isNotBlank()) MaterialTheme.colorScheme.primary else null,
                    onClick = onOpenLanShare,
                )
            }

            // ---------------- 高级选项（默认折叠） ----------------
            GroupHeader(tr(lang, "고위", "Advanced"))
            AccordionCard(
                title = tr(lang, "네트워크와 연결 매개 변수", "Network & connection"),
                summary = "MTU ${settings.mtu}" + if (settings.ipv6) " · IPv6" else "",
                expanded = advancedExpanded,
                onToggle = { advancedExpanded = !advancedExpanded },
                icon = Icons.Outlined.Tune,
            ) {
                SwitchSettingRow(
                    title = "IPv6",
                    subtitle = tr(lang, "라이트: 0 트래픽", "Route IPv6 traffic"),
                    checked = settings.ipv6,
                    onChange = { onChange(settings.copy(ipv6 = it)) },
                )
                RowDivider()
                InputSettingRow(
                    title = "MTU",
                    subtitle = tr(lang, "범위 576  1500, 추천 1280", "576–1500, 1280 recommended"),
                    value = settings.mtu.toString(),
                    onChange = { v ->
                        v.toIntOrNull()?.let { onChange(settings.copy(mtu = it.coerceIn(576, 1500))) }
                    },
                )
                RowDivider()
                InputSettingRow(
                    title = tr(lang, "사용자 정의 DNS", "Custom DNS"),
                    subtitle = tr(lang, "코미드 분리, 비공개로 1.1.1.1", "Comma-separated, blank = 1.1.1.1"),
                    value = settings.dns,
                    onChange = { onChange(settings.copy(dns = it)) },
                )
                RowDivider()
                SwitchSettingRow(
                    title = tr(lang, "DNS 유출 방지", "DNS leak guard"),
                    subtitle = tr(lang, "DNS가 터널을 통과하고 내셔널 파서러를 제거하도록 강요", "Force DNS over tunnel"),
                    checked = settings.dnsGuard,
                    helpTitle = tr(lang, "DNS 유출 방지 원리", "About DNS leak guard"),
                    helpText = tr(
                        lang,
                        "오픈 후 자동으로 일반적인 국내 공중 파서기를 제거하고 DNS에 호스트 라우트를 추가하여 터널에 강요하고 IPv6를 열지 않은 경우 차단합니다.\n\n참고：WARP 직선 연결 때 검증 도구가 IP에 속해서 클라우드플레어 파서러를 미국으로 판정하고 CN로 수출하면 속도에 속해 있는 차이점을 표시합니다. 질의 자체는 통로가 없습니다.",
                        "Filters out domestic resolvers, pins DNS IPs inside the tunnel, and blocks IPv6 DNS bypasses.",
                    ),
                    helpCloseLabel = tr(lang, "아시다시피", "Got it"),
                    onChange = { onChange(settings.copy(dnsGuard = it)) },
                )
                RowDivider()
                InputSettingRow(
                    title = tr(lang, "2초의 연결", "Handshake timeout (s)"),
                    subtitle = tr(lang, "1~15초", "1–15 seconds"),
                    value = settings.timeoutSec.toString(),
                    onChange = { v ->
                        v.toIntOrNull()?.let { onChange(settings.copy(timeoutSec = it.coerceIn(1, 15))) }
                    },
                )
                RowDivider()
                SwitchSettingRow(
                    title = tr(lang, "건강 보호", "Health guard"),
                    subtitle = tr(lang, "오프라인 오프라인에서 자동으로 연결", "Auto-reconnect on stall"),
                    checked = settings.healthGuard,
                    onChange = { onChange(settings.copy(healthGuard = it)) },
                )
            }

            Spacer(Modifier.height(10.dp))
            AccordionCard(
                title = tr(lang, "분산 및 노선 규칙", "Routing rules"),
                summary = rulePolicyLabel(settings.rulePolicy, lang),
                expanded = routingExpanded,
                onToggle = { routingExpanded = !routingExpanded },
                icon = Icons.AutoMirrored.Outlined.AltRoute,
            ) {
                SegmentedSettingRow(
                    title = tr(lang, "규칙 전략", "Policy"),
                    subtitle = rulePolicySubtitle(settings.rulePolicy, settings.mode, settings.isSubscription, lang),
                    options = listOf(
                        "global" to tr(lang, "전역", "Global"),
                        "bypass-cn" to tr(lang, "대륙을 돌아다닐 때", "Bypass CN"),
                        "blacklist" to tr(lang, "블랙리스트", "Blacklist"),
                    ),
                    selected = settings.rulePolicy,
                    onSelect = {
                        onChange(settings.copy(rulePolicy = it))
                        EngineBridge.syncRules(ctx, it, settings.ruleText)
                    },
                )
                RowDivider()
                val ruleLines = settings.ruleText.lines().count { it.isNotBlank() && !it.trim().startsWith("#") }
                NavSettingRow(
                    title = tr(lang, "사용자 정의 규칙", "Custom rules"),
                    value = tr(lang, "${ruleLines} 제1항", "$ruleLines rules"),
                    onClick = { rulesSheetOpen = true },
                )
                RowDivider()
                ValueSettingRow(
                    title = tr(lang, "대륙 노선 표", "CN routes"),
                    value = cnInfo ?: tr(lang, "읽으면서...", "Loading…"),
                )
                RowDivider()
                NavSettingRow(
                    title = tr(lang, "로트 표를 업데이트", "Update CN routes"),
                    subtitle = cnActionMsg,
                    value = if (updatingCn) tr(lang, "갱신하고 있습니다.", "Updating…") else "",
                    valueColor = if (cnActionErr) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    enabled = !updatingCn,
                    onClick = {
                        updatingCn = true
                        cnActionMsg = ""
                        cnActionErr = false
                        cnScope.launch {
                            cnInfo = tr(lang, "갱신하고 있습니다.", "Updating…")
                            val r = withContext(Dispatchers.IO) { EngineBridge.refreshCNRoutes(ctx) }
                            EngineBridge.note("[ui] $r")
                            cnActionMsg = r
                            cnActionErr = r.contains("실패") || r.contains("오류")
                            cnInfo = withContext(Dispatchers.IO) { EngineBridge.cnRoutesText(ctx) }
                            EngineBridge.syncRules(ctx, settings.rulePolicy, settings.ruleText)
                            updatingCn = false
                        }
                    },
                )
            }

            // ---------------- 界面与维护 ----------------
            GroupHeader(tr(lang, "인터페이스 및 유지보수", "Appearance & Logs"))
            GroupedCard {
                SegmentedSettingRow(
                    title = tr(lang, "주제는", "Theme"),
                    options = listOf(
                        "light" to tr(lang, "가벼운 색상", "Light"),
                        "dark" to tr(lang, "심오한", "Dark"),
                        "auto" to tr(lang, "시스템 설정 따르기", "Auto"),
                    ),
                    selected = settings.theme,
                    onSelect = { onChange(settings.copy(theme = it)) },
                )
                RowDivider()
                SegmentedSettingRow(
                    title = tr(lang, "언어 / Language", "Language"),
                    options = LANG_OPTIONS.map { (id, label) ->
                        if (id == "system") id to tr(lang, label, "System") else id to label
                    },
                    selected = settings.lang,
                    onSelect = { onChange(settings.copy(lang = it)) },
                )
                RowDivider()
                SwitchSettingRow(
                    title = tr(lang, "로그 자동으로 롤", "Auto-scroll logs"),
                    subtitle = tr(lang, "일기 내용을 차단할 수 있는 경우", "Pause updates for reading"),
                    checked = settings.logAutoScroll,
                    onChange = { onChange(settings.copy(logAutoScroll = it)) },
                )
                RowDivider()
                NavSettingRow(
                    title = tr(lang, "공허한 일기", "Clear logs"),
                    valueColor = MaterialTheme.colorScheme.error,
                    showChevron = false,
                    onClick = { clearLogsConfirm = true },
                )
            }

            Spacer(Modifier.height(28.dp))
        }
    }

    // ---------------- Bottom Sheets & Dialogs ----------------

    if (splitSheetOpen) {
        MinimalBottomSheet(
            title = tr(lang, "애플리케이션 에이전트", "Split tunneling"),
            onDismiss = { splitSheetOpen = false },
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                GroupedCard {
                    SegmentedSettingRow(
                        title = tr(lang, "모형", "Mode"),
                        options = listOf(
                            "off" to tr(lang, "폐쇄", "Off"),
                            "proxy" to tr(lang, "대리인만 선택", "Proxy selected"),
                            "direct" to tr(lang, "선출된 직선", "Bypass selected"),
                        ),
                        selected = settings.splitMode,
                        onSelect = { onChange(settings.copy(splitMode = it)) },
                    )
                    RowDivider()
                    NavSettingRow(
                        title = tr(lang, "응용 프로그램을 선택", "Select apps"),
                        value = tr(lang, "선택 ${splitAppsCount} 한 번 더", "$splitAppsCount selected"),
                        valueColor = if (splitMissingApps) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.primary,
                        onClick = {
                            splitSheetOpen = false
                            onPickApps()
                        },
                    )
                }
            }
        }
    }

    if (rulesSheetOpen) {
        MinimalBottomSheet(
            title = tr(lang, "사용자 정의 규칙", "Custom rules"),
            onDismiss = { rulesSheetOpen = false },
            actions = {
                HelpTipButton(
                    title = tr(lang, "규칙 문법", "Rule syntax"),
                    message = tr(
                        lang,
                        "한 줄, 한 줄：direct, 도메인 이름 또는 프록시, IP/CIDR;#는 해석으로 시작된다.",
                        "One rule per line: direct,domain or proxy,IP/CIDR; # for comments. Subscription and Proxy enforce domains and IPs; VPN mode enforces IP/CIDR routes.",
                    ),
                    closeLabel = tr(lang, "아시다시피", "Got it"),
                )
            },
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                OutlinedTextField(
                    value = settings.ruleText,
                    onValueChange = {
                        onChange(settings.copy(ruleText = it))
                        EngineBridge.syncRules(ctx, settings.rulePolicy, it)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 300.dp),
                    placeholder = { Text("direct,example.com\nproxy,1.2.3.0/24") },
                    shape = RoundedCornerShape(AppRadius.Control),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                    ),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
            }
        }
    }

    if (clearLogsConfirm) {
        AlertDialog(
            onDismissRequest = { clearLogsConfirm = false },
            title = { Text(tr(lang, "공허한 일기", "Clear logs")) },
            text = { Text(tr(lang, "인터페이스 로그와 로컬 로그 파일을 삭제하는 것을 확인하세요?", "Delete all runtime and saved log files?")) },
            confirmButton = {
                TextButton(onClick = {
                    clearLogsConfirm = false
                    onClearLogs()
                }) {
                    Text(tr(lang, "텅 비어", "Clear"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { clearLogsConfirm = false }) {
                    Text(tr(lang, "취소", "Cancel"))
                }
            },
        )
    }

    if (regionPicker) {
        val liveState by EngineBridge.state.collectAsStateWithLifecycle()
        val liveUpdateNote = if (regionUpdating) {
            liveState.logs.lastOrNull {
                it.contains("[psiphon]") || it.contains("Psiphon 지역")
            }?.substringAfter("] ")?.trim().orEmpty()
        } else ""
        PsiphonRegionSheet(
            lang = lang,
            locale = locale,
            selectedRegion = settings.exitRegion,
            regions = exitRegions,
            updating = regionUpdating,
            probing = regionProbing,
            updateNote = liveUpdateNote,
            errorNote = regionUpdateError,
            probes = regionProbes,
            logs = liveState.logs,
            onProbe = { probeRegions() },
            onUpdate = { updateRegions() },
            onCancel = {
                EngineBridge.note("[ui] 멈췄다 Psiphon 지역업데이트/시험 지연")
                runCatching { EngineBridge.cancelLongTask(ctx) }
                regionUpdateJob?.cancel()
                regionProbeJob?.cancel()
                EngineBridge.regionProbeListener = null
                regionUpdating = false
                regionProbing = false
            },
            onSelect = { region ->
                onChange(settings.copy(exitRegion = region))
                regionPicker = false
            },
            onDismiss = { regionPicker = false },
        )
    }

    if (nodePicker) {
        val engineState by EngineBridge.state.collectAsStateWithLifecycle()
        val probeProgress = if (probing) {
            engineState.logs.lastOrNull { it.contains("악수 테스트 ") }
                ?: engineState.logs.lastOrNull { it.contains("[probe]") }
        } else null

        OpenVpnNodeSheet(
            lang = lang,
            locale = locale,
            nodes = nodes,
            selectedCountry = settings.openvpnCountry,
            selectedNodeId = settings.openvpnNodeId,
            refreshing = refreshing,
            probing = probing,
            refreshNote = if (refreshing) {
                engineState.logs.lastOrNull { it.contains("[vpngate]") }
                    ?.substringAfter("[vpngate] ")?.trim().orEmpty()
            } else "",
            progress = probeProgress?.let { line ->
                val n = line.substringAfter("악수 테스트 ", "").substringBefore("：", "")
                if (n.isEmpty()) line.substringAfter("[probe] ").take(42) else n
            } ?: "",
            onCancel = {
                EngineBridge.note("[ui] 노트 속도 측정 중지/ 업데이트")
                runCatching { EngineBridge.cancelLongTask(ctx) }
                probeJob?.cancel()
                refreshJob?.cancel()
                probing = false
                refreshing = false
                nodeVersion++
            },
            onProbe = {
                if (!probing && probeJob?.isActive != true) {
                    if (EngineBridge.state.value.isBusy) {
                        val msg = tr(lang, "연결되거나 끊어지는 상태에서 속도를 측정합니다.", "Busy connecting; wait before probing")
                        EngineBridge.note("[ui] $msg")
                        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                    } else if (EngineBridge.longTaskRunning(ctx)) {
                        // 引擎侧还有任务（弹窗关掉再打开时本地状态会丢，只有引擎知道
                        // 真实情况）。这时**不能**开新一轮，也不能清零已有进度。
                        val msg = tr(lang, "노드 업데이트가 진행되고 있거나 속도를 측정하는 작업이 진행되고 있습니다.", "A probe is already running")
                        EngineBridge.note("[ui] $msg")
                        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                    } else {
                        probing = true
                        probeJob = ovpnScope.launch {
                            try {
                                val cc = settings.openvpnCountry
                                val pinned = settings.openvpnNodeId
                                val scopeNodes = when {
                                    pinned.isNotEmpty() -> nodes.filter { it.id == pinned }
                                    cc.isNotEmpty() -> nodes.filter { it.cc == cc }
                                    else -> nodes
                                }.sortedWith(vpnGateNodeOrder)
                                val ids = scopeNodes.map { it.id }
                                if (ids.isEmpty()) {
                                    EngineBridge.note("[ui] 측정 가능한 노드가 없습니다. 먼저 노드의 목록을 업데이트하십시오.")
                                    return@launch
                                }
                                val scopeText = when {
                                    pinned.isNotEmpty() -> "현재 노트"
                                    cc.isNotEmpty() -> "지역 ${countryDisplayName(cc)}"
                                    else -> "모두들"
                                }
                                EngineBridge.note(
                                    "[ui] 손을 잡기 시작 + 속도를 측정：${ids.size} 1개의 노트${scopeText}VPN를 만들지 마세요."
                                )
                                val results = withContext(Dispatchers.IO) {
                                    EngineBridge.testOpenVpnNodes(ctx, ids)
                                }
                                // 空结果 = 引擎拒绝（已有任务在跑）或调用失败。
                                // 这时**不能**写「本轮 0/N 个已测」—— 那行会把上一轮
                                // 的进度清零，看起来像刚测的全失败了（真机日志里
                                // 这行连刷十几次）。
                                if (results.isEmpty()) {
                                    EngineBridge.note("[ui] 이 바퀴는 결과를 얻지 못했습니다실패1차 진전을 유지하기 위해")
                                    return@launch
                                }
                                var recorded = 0
                                results.forEach { r ->
                                    if (r.ok && r.bps > 0) {
                                        NodeSpeedStore.remember(ctx, r.id, r.bps)
                                        recorded++
                                    }
                                }
                                EngineBridge.note(
                                    "[ui] 이 바퀴 ${results.size}/${ids.size} 이미 검증됐습니다." +
                                        "${results.count { it.ok }} 손을 잡을 수 있는 사람" +
                                        (if (recorded > 0) "，${recorded} 그 중 하나는" else "")
                                )
                            } catch (_: kotlinx.coroutines.CancellationException) {
                            } catch (t: Throwable) {
                                EngineBridge.note("[ui] 손잡아 속도를 측정하는 특색：${t.javaClass.simpleName}: ${t.message}")
                            } finally {
                                probing = false
                                nodeVersion++
                            }
                        }
                    }
                }
            },
            onRefresh = {
                if (!refreshing && refreshJob?.isActive != true) {
                    if (EngineBridge.state.value.isBusy) {
                        val msg = tr(lang, "연결 중이거나 끊어지고 있습니다. 완료되면 다시刷新하십시오.", "Busy connecting; wait before refreshing")
                        EngineBridge.note("[ui] $msg")
                        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                    } else {
                        refreshing = true
                        refreshJob = ovpnScope.launch {
                            try {
                                val msg = withContext(Dispatchers.IO) {
                                    EngineBridge.refreshVPNGateNodes(ctx)
                                }
                                EngineBridge.note("[ui] $msg")
                            } catch (_: kotlinx.coroutines.CancellationException) {
                            } catch (t: Throwable) {
                                EngineBridge.note("[ui] 신축 노트 이상：${t.javaClass.simpleName}: ${t.message}")
                            } finally {
                                refreshing = false
                                nodeVersion++
                            }
                        }
                    }
                }
            },
            onPickAuto = {
                onChange(settings.copy(openvpnCountry = "", openvpnNodeId = "", openvpnNodeLabel = ""))
                nodePicker = false
            },
            onPickCountry = { cc ->
                onChange(settings.copy(openvpnCountry = cc, openvpnNodeId = "", openvpnNodeLabel = ""))
                nodePicker = false
            },
            onPickNode = { n, slot ->
                onChange(settings.copy(openvpnCountry = n.cc, openvpnNodeId = n.id, openvpnNodeLabel = slot))
                nodePicker = false
            },
            onDismiss = { nodePicker = false },
        )
    }
}

@Composable
private fun PsiphonRegionSheet(
    lang: String,
    locale: Locale,
    selectedRegion: String,
    regions: List<String>,
    updating: Boolean,
    probing: Boolean,
    updateNote: String,
    errorNote: String,
    probes: Map<String, EngineBridge.PsiphonProbeUi>,
    logs: List<String>,
    onProbe: () -> Unit,
    onUpdate: () -> Unit,
    onCancel: () -> Unit,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    // 测延迟完成后**默认按延迟排序**（用户 2026-11-28 要求）。
    //
    // 只在「测延迟结束后」排序，测的过程中保持传入顺序：边测边排会让行不停
    // 跳（刚跳到第一行，下一批又把它挤下去），用户根本点不准。
    // 没测过的排中间、失败的垫底 —— 与节点列表同一口径。
    val regionsSorted = remember(regions, probes, probing) {
        if (probing || probes.isEmpty()) {
            regions
        } else {
            regions.sortedWith(
                compareBy(
                    { cc: String ->
                        val p = probes[cc]
                        when {
                            p == null -> 1
                            p.ok -> 0
                            else -> 2
                        }
                    },
                    { cc: String -> probes[cc]?.ms ?: Long.MAX_VALUE },
                    { cc: String -> cc },
                )
            )
        }
    }
    MinimalBottomSheet(
        title = tr(lang, "수출 지역", "Exit region"),
        onDismiss = onDismiss,
        actions = {
            if (updating || probing) {
                TextButton(
                    onClick = onCancel,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Text(tr(lang, "중지", "Stop"), color = MaterialTheme.colorScheme.error)
                }
            }
            TextButton(
                onClick = onProbe,
                enabled = !probing && !updating && regions.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                // 只测延迟（用户 2026-11-28 要求）：地区列表用来选落地国家，
                // 要的是「连上之后一跳多久」，不是下载带宽。
                Text(
                    if (probing) tr(lang, "지연 측정", "Probing")
                    else tr(lang, "지연 측정", "Latency")
                )
            }
            TextButton(
                onClick = onUpdate,
                enabled = !updating && !probing,
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Text(if (updating) tr(lang, "업데이트", "Updating") else tr(lang, "업데이트", "Refresh"))
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            AnimatedVisibility(visible = probing || updating || errorNote.isNotEmpty() || regions.isEmpty()) {
                Row(
                    modifier = Modifier.padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (probing || updating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    val statusText = when {
                        probing -> {
                            val line = logs.lastOrNull {
                                (it.contains("지역 지연 측정 ") || it.contains("지역 속도 측정 ")) && it.contains("/")
                            }.orEmpty()
                            val prog = when {
                                line.contains("지역 지연 측정 ") ->
                                    line.substringAfter("지역 지연 측정 ").substringBefore("：").trim()
                                line.contains("지역 속도 측정 ") ->
                                    line.substringAfter("지역 속도 측정 ").substringBefore("：").trim()
                                else -> ""
                            }
                            tr(lang, "지연 측정", "Probing") + if (prog.isNotEmpty()) "：$prog" else "…"
                        }
                        updating -> tr(lang, "업데이트", "Refreshing") +
                            if (updateNote.isNotEmpty()) "：$updateNote" else "…"
                        errorNote.isNotEmpty() -> errorNote
                        else -> tr(lang, "아직 없는 지역 목록은 오른쪽 상단에 클릭하여 업데이트하십시오.", "Empty list, tap Refresh")
                    }
                    Text(
                        statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (!updating && !probing && (errorNote.isNotEmpty() || regions.isEmpty())) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                shape = RoundedCornerShape(AppRadius.Card),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    item(key = "auto") {
                        SheetRegionRow(
                            label = tr(lang, "자동 선택", "Auto"),
                            code = "",
                            selected = selectedRegion.isEmpty(),
                            onClick = { onSelect("") },
                        )
                    }
                    items(regionsSorted, key = { it }) { cc ->
                        RowDivider()
                        val probe = probes[cc]
                        val extra = when {
                            probe == null -> ""
                            // 只显示延迟：地区测速不再测下载速度。
                            probe.ok -> "${probe.ms}ms"
                            else -> tr(lang, "실패", "Failed")
                        }
                        SheetRegionRow(
                            label = "${flagEmoji(cc)} ${countryDisplayName(cc, locale)}",
                            code = cc,
                            extra = extra,
                            extraError = probe != null && !probe.ok,
                            selected = cc == selectedRegion,
                            onClick = { onSelect(cc) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenVpnNodeSheet(
    lang: String,
    locale: Locale,
    nodes: List<VpnGateNode>,
    selectedCountry: String,
    selectedNodeId: String,
    refreshing: Boolean,
    probing: Boolean,
    refreshNote: String,
    progress: String,
    onRefresh: () -> Unit,
    onProbe: () -> Unit,
    onCancel: () -> Unit,
    onPickAuto: () -> Unit,
    onPickCountry: (String) -> Unit,
    onPickNode: (VpnGateNode, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var expanded by remember { mutableStateOf(selectedCountry) }
    val groups = remember(nodes) {
        nodes.groupBy { it.cc }.entries.sortedBy { e ->
            e.value.filter { it.hasProbe && it.handshakeOk && it.probeBps > 0 }.minOfOrNull { it.handshakeMs }
                ?: (999_999 + e.value.minOf { it.displayLatencyMs.takeIf { l -> l > 0 } ?: 999_999 })
        }
    }

    MinimalBottomSheet(
        title = tr(lang, "OpenVPN 노트", "OpenVPN nodes"),
        onDismiss = onDismiss,
        actions = {
            if (probing || refreshing) {
                TextButton(
                    onClick = onCancel,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Text(tr(lang, "중지", "Stop"), color = MaterialTheme.colorScheme.error)
                }
            }
            TextButton(
                onClick = onProbe,
                enabled = !probing && !refreshing && nodes.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Text(if (probing) tr(lang, "속도 측정", "Probing") else tr(lang, "속도 측정", "Probe"))
            }
            TextButton(
                onClick = onRefresh,
                enabled = !refreshing && !probing,
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Text(if (refreshing) tr(lang, "리뉴얼", "Refreshing") else tr(lang, "새로 고침", "Refresh"))
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            AnimatedVisibility(visible = probing || refreshing || nodes.isEmpty()) {
                Row(
                    modifier = Modifier.padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (probing || refreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    val note = when {
                        probing -> tr(lang, "속도 측정", "Probing") +
                            if (progress.isNotEmpty()) "：$progress" else "…"
                        refreshing -> tr(lang, "리뉴얼", "Refreshing") +
                            if (refreshNote.isNotEmpty()) "：$refreshNote" else "…"
                        else -> tr(lang, "노트 목록은 빈 상태이며 오른쪽 상단에 누르면 업데이트를 할 수 있습니다.", "Empty list, tap Refresh")
                    }
                    Text(
                        note,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (nodes.isEmpty() && !probing && !refreshing) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp),
                shape = RoundedCornerShape(AppRadius.Card),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    item(key = "auto") {
                        SheetRegionRow(
                            label = tr(lang, "자동 선택", "Auto"),
                            code = "",
                            selected = selectedCountry.isEmpty() && selectedNodeId.isEmpty(),
                            onClick = onPickAuto,
                        )
                    }
                    groups.forEach { (cc, list) ->
                        val open = expanded == cc
                        item(key = "hdr_$cc") {
                            RowDivider()
                            val usable = list.count { it.hasProbe && it.handshakeOk && it.probeBps > 0 }
                            val probed = list.count { it.hasProbe }
                            val responded = list.count { it.latencyMs > 0 }
                            val arrowRot by animateFloatAsState(
                                targetValue = if (open) 180f else 0f,
                                animationSpec = tween(200),
                                label = "ovpnCountryArrow",
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { expanded = if (open) "" else cc }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${flagEmoji(cc)} ${countryDisplayName(cc, locale)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    "${list.size}" + when {
                                        probed > 0 -> " · $usable ${tr(lang, "사용할 수 있습니다.", "ok")}"
                                        responded > 0 -> " · $responded ${tr(lang, "응답", "ping")}"
                                        else -> ""
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (cc == selectedCountry && selectedNodeId.isEmpty()) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    Icons.Filled.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .graphicsLayer { rotationZ = arrowRot },
                                )
                            }
                        }
                        if (open) {
                            item(key = "auto_$cc") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                                ) {
                                    SheetRegionRow(
                                        label = tr(
                                            lang,
                                            "자동 선택 ${countryDisplayName(cc, locale)}",
                                            "Auto (${countryDisplayName(cc, locale)})",
                                        ),
                                        code = "",
                                        selected = cc == selectedCountry && selectedNodeId.isEmpty(),
                                        onClick = { onPickCountry(cc) },
                                    )
                                }
                            }
                            val sorted = list.sortedWith(vpnGateNodeOrder)
                            val slots = HashMap<String, Int>()
                            val numbered = sorted.map { n ->
                                val cls = classKeyOf(n.cls)
                                val next = (slots[cls] ?: 0) + 1
                                slots[cls] = next
                                n to ("$cc${classTagOf(cls)}" + next.toString().padStart(2, '0'))
                            }
                            items(numbered, key = { it.first.id }) { (n, slot) ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                                ) {
                                    OpenVpnNodeRow(
                                        slot = slot,
                                        n = n,
                                        lang = lang,
                                        selected = n.id == selectedNodeId,
                                        onClick = { onPickNode(n, slot) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetRegionRow(
    label: String,
    code: String,
    extra: String = "",
    extraError: Boolean = false,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (extra.isNotEmpty()) {
            Text(
                extra,
                style = MaterialTheme.typography.labelSmall,
                color = if (extraError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(8.dp))
        }
        if (code.isNotEmpty()) {
            Text(
                code,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) {
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun OpenVpnNodeRow(
    slot: String,
    n: VpnGateNode,
    lang: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val speedBps = if (n.probeBps > 0) n.probeBps else n.measuredBps
    val tail: String
    val tailColor: Color
    when {
        n.hasProbe && !n.handshakeOk -> {
            tail = tr(lang, "손을 잡으세요실패", "Handshake fail")
            tailColor = MaterialTheme.colorScheme.error
        }
        n.hasProbe && n.probeBps > 0 -> {
            tail = "${NodeSpeedStore.text(n.probeBps)} · ${n.handshakeMs}ms"
            tailColor = MaterialTheme.colorScheme.onSurface
        }
        n.hasProbe -> {
            tail = tr(lang, "속도 측정실패", "Speed fail")
            tailColor = MaterialTheme.colorScheme.error
        }
        speedBps > 0 -> {
            tail = "${NodeSpeedStore.text(speedBps)} · ${tr(lang, "미측정", "Untested")}"
            tailColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
        else -> {
            tail = tr(lang, "미측정", "Untested")
            tailColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            slot,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = when (n.cls) {
                "residential" -> Color(0xFF15803D)
                "datacenter" -> Color(0xFF92400E)
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Spacer(Modifier.width(8.dp))
        Text(
            tail,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            textAlign = TextAlign.End,
            color = tailColor,
        )
        if (selected) {
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

private fun openvpnSummary(
    s: AppSettings,
    nodes: List<VpnGateNode>,
    lang: String,
    locale: Locale,
): String {
    if (s.openvpnNodeId.isNotEmpty()) {
        val node = nodes.firstOrNull { it.id == s.openvpnNodeId }
        return if (node != null) slotOf(nodes, node) else s.openvpnNodeLabel.ifEmpty { s.openvpnNodeId }
    }
    if (s.openvpnCountry.isNotEmpty()) {
        return "${flagEmoji(s.openvpnCountry)} ${countryDisplayName(s.openvpnCountry, locale)}"
    }
    return if (nodes.isEmpty()) tr(lang, "맑은 곳", "Empty") else tr(lang, "자동화 (${nodes.size})", "Auto (${nodes.size})")
}

private fun rulePolicyLabel(policy: String, lang: String): String = when (policy) {
    "bypass-cn" -> tr(lang, "대륙을 돌아다닐 때", "Bypass CN")
    "blacklist" -> tr(lang, "블랙리스트", "Blacklist")
    else -> tr(lang, "전역", "Global")
}

private fun rulePolicySubtitle(policy: String, mode: String, subscription: Boolean, lang: String): String {
    val domainCapable = mode == "proxy" || subscription
    return when (policy) {
        "bypass-cn" -> if (domainCapable) tr(lang, "본토 도메인과 네트워크 연결", "CN domains & IPs direct")
        else tr(lang, "본토 네트워크 직선", "CN IPs direct")
        "blacklist" -> tr(lang, "단지 규칙이 일치하는 통로", "Matched rules only")
        else -> tr(lang, "모든 트래픽이 터널을 통과합니다.", "All traffic via tunnel")
    }
}

private fun slotOf(nodes: List<VpnGateNode>, node: VpnGateNode): String {
    val sameClass = nodes
        .filter { it.cc.equals(node.cc, ignoreCase = true) && it.cls == node.cls }
        .sortedWith(
            compareBy(
                { if (it.hasMeasuredLatency) 0 else 1 },
                { it.latencyMs.takeIf { l -> l > 0 } ?: it.pingMs },
            )
        )
    val idx = sameClass.indexOfFirst { it.id == node.id }
    val num = if (idx >= 0) (idx + 1).toString().padStart(2, '0') else "??"
    return node.cc + classTagOf(node.cls) + num
}

private fun classKeyOf(cls: String): String = when (cls) {
    "residential", "datacenter" -> cls
    else -> "unknown"
}

private fun classTagOf(cls: String): String = when (cls) {
    "residential" -> "넓은 집"
    "datacenter" -> "기계장치"
    else -> "분류되지 않은"
}

const val LOG_TAIL = 40

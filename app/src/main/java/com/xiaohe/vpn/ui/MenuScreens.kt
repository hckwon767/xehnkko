package com.xiaohe.vpn.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xiaohe.vpn.AppSettings
import com.xiaohe.vpn.BuildConfig
import com.xiaohe.vpn.EngineBridge
import com.xiaohe.vpn.LocalNetwork
import com.xiaohe.vpn.VpnState
import com.xiaohe.vpn.tr
import kotlinx.coroutines.delay

/**
 * 抽屉里的页面与外部链接。
 */
object AppLinks {
    const val APP_REPO = "https://github.com/example/xhwarp-android"
    const val APP_RELEASES = "$APP_REPO/releases"
    const val APP_ISSUES = "$APP_REPO/issues"
    const val APP_PRIVACY = "$APP_REPO/blob/main/PRIVACY.md"
    const val APP_LICENSE = "$APP_REPO/blob/main/LICENSE"

    const val CORE_AWG_REPO = "https://github.com/amnezia-vpn/amneziawg-go"
    const val CORE_GVISOR_REPO = "https://github.com/google/gvisor"
    const val CORE_QUICGO_REPO = "https://github.com/quic-go/quic-go"
    const val CORE_USQUE_REPO = "https://github.com/Diniboy1123/usque"

    const val PSIPHON_REPO = "https://github.com/Psiphon-Labs/psiphon-tunnel-core"
    const val PSIPHON_LICENSE = "$PSIPHON_REPO/blob/master/LICENSE"
}

/** 抽屉 / 菜单里的目的地。 */
enum class Page(val title: String, val titleEn: String, val icon: ImageVector) {
    Mode("모형", "Mode", Icons.Filled.SwapHoriz),
    Settings("설정", "Settings", Icons.Filled.Settings),
    LanShare("로컬 네트워크 공유", "LAN sharing", Icons.Filled.Share),
    About("이 문제에 대해", "About", Icons.Filled.Info),
    Privacy("개인 정보 보호 정책", "Privacy", Icons.Filled.Policy),
    License("허가 설명서", "Licenses", Icons.Filled.Description),
    Update("업데이트", "Updates", Icons.Filled.Refresh),
}

fun openUrl(ctx: Context, url: String) {
    try {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (t: Throwable) {
        EngineBridge.note("[ui] 링크를 열 수 없습니다 ${url}: ${t.message}")
    }
}

/** 极简抽屉菜单：功能入口与信息入口分组分隔，带选中态平滑配色。 */
@Composable
fun MenuDrawer(
    current: Page?,
    lang: String,
    onSelect: (Page) -> Unit,
) {
    val primaryPages = listOf(Page.Mode, Page.Settings)
    val secondaryPages = listOf(Page.About, Page.Privacy, Page.License, Page.Update)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Xehn",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(8.dp))
            StatusPill(
                text = "v${BuildConfig.VERSION_NAME}",
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(10.dp))

        primaryPages.forEach { page ->
            DrawerItem(page = page, active = page == current, lang = lang) { onSelect(page) }
        }

        RowDivider(indent = 8.dp)
        Spacer(Modifier.height(8.dp))

        secondaryPages.forEach { page ->
            DrawerItem(page = page, active = page == current, lang = lang) { onSelect(page) }
        }
    }
}

@Composable
private fun DrawerItem(
    page: Page,
    active: Boolean,
    lang: String,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surface,
        animationSpec = tween(180),
        label = "drawerItemBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(180),
        label = "drawerItemFg",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(AppRadius.Control))
            .background(bg)
            .bouncyClickable(pressedScale = 0.98f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            page.icon,
            contentDescription = null,
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            tr(lang, page.title, page.titleEn),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = contentColor,
        )
    }
}

/** 统一子页面骨架：顶栏 + 可滚动内容区。 */
@Composable
fun PageScaffold(
    title: String,
    onBack: () -> Unit,
    backLabel: String = "뒤로",
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        MinimalTopBar(
            title = title,
            backLabel = backLabel,
            onBack = onBack,
            actions = actions,
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            content()
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
fun AboutScreen(state: VpnState, lang: String = "zh", onBack: () -> Unit) {
    val ctx = LocalContext.current
    var diagExpanded by remember { mutableStateOf(false) }

    PageScaffold(
        title = tr(lang, "이 문제에 대해", "About"),
        backLabel = tr(lang, "뒤로", "Back"),
        onBack = onBack,
    ) {
        GroupHeader(tr(lang, "에피소드", "Version"))
        GroupedCard {
            ValueSettingRow(tr(lang, "응용 버전", "App"), "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            RowDivider()
            ValueSettingRow(tr(lang, "핵 버전", "Engine"), state.version.ifBlank { "—" })
            RowDivider()
            ValueSettingRow(tr(lang, "로그네임", "Package"), BuildConfig.APPLICATION_ID)
        }

        Spacer(Modifier.height(12.dp))
        AccordionCard(
            title = tr(lang, "운영 환경과 경로", "Runtime & paths"),
            summary = if (state.vpnUp) tr(lang, "VPN가 작동중", "VPN active") else tr(lang, "텅 비어 있는", "Idle"),
            expanded = diagExpanded,
            onToggle = { diagExpanded = !diagExpanded },
        ) {
            ValueSettingRow(
                tr(lang, "시스템 VPN", "System VPN"),
                if (state.vpnUp) tr(lang, "켜져 있습니다", "Active") else tr(lang, "비활성화", "Inactive"),
            )
            RowDivider()
            ValueSettingRow(
                tr(lang, "WARP 계정", "WARP account"),
                tr(lang, "자동으로 등록", "Auto-registered"),
            )
            RowDivider()
            PathRow(tr(lang, "데이터 카테고리", "Data dir"), ctx.filesDir.absolutePath + "/engine")
            RowDivider()
            PathRow(tr(lang, "일기 문서", "Log file"), EngineBridge.logPath(ctx))
        }

        GroupHeader(tr(lang, "프로젝트 및 구성 요소", "Project & components"))
        GroupedCard {
            NavSettingRow("amneziawg-go", subtitle = tr(lang, "WG / AWG 전송", "WG / AWG core")) {
                openUrl(ctx, AppLinks.CORE_AWG_REPO)
            }
            RowDivider()
            NavSettingRow("gVisor", subtitle = tr(lang, "사용자형 네트워크", "Userspace netstack")) {
                openUrl(ctx, AppLinks.CORE_GVISOR_REPO)
            }
            RowDivider()
            NavSettingRow("usque / quic-go", subtitle = tr(lang, "마스크 전송", "MASQUE transport")) {
                openUrl(ctx, AppLinks.CORE_USQUE_REPO)
            }
            RowDivider()
            NavSettingRow("psiphon-tunnel-core", subtitle = tr(lang, "Psiphon 출력", "Psiphon egress")) {
                openUrl(ctx, AppLinks.PSIPHON_REPO)
            }
            RowDivider()
            NavSettingRow(tr(lang, "앱 저장소", "App repository")) {
                openUrl(ctx, AppLinks.APP_REPO)
            }
            RowDivider()
            NavSettingRow(tr(lang, "질문 및 피드백", "Report issue")) {
                openUrl(ctx, AppLinks.APP_ISSUES)
            }
        }
    }
}

@Composable
private fun PathRow(label: String, path: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 11.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            path,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
fun PrivacyScreen(lang: String = "zh", onBack: () -> Unit) {
    val ctx = LocalContext.current
    PageScaffold(
        title = tr(lang, "개인 정보 보호 정책", "Privacy"),
        backLabel = tr(lang, "뒤로", "Back"),
        onBack = onBack,
    ) {
        Spacer(Modifier.height(8.dp))
        GroupedCard {
            Column(Modifier.padding(16.dp)) {
                Text(
                    tr(lang, "로컬 스토리지, 시뮬레이션", "Local only, zero telemetry"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    tr(
                        lang,
                        "사용자 데이터를 수집하거나 업로드하지 않습니다. 통계 분석, 광고가 없습니다.",
                        "No analytics, no ads, and no data collection. Credentials and logs stay in local app storage.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RowDivider()
            NavSettingRow(tr(lang, "전체적인 개인정보 보호정책을 확인하세요", "Full privacy policy")) {
                openUrl(ctx, AppLinks.APP_PRIVACY)
            }
        }
    }
}

@Composable
fun LicenseScreen(lang: String = "zh", onBack: () -> Unit) {
    val ctx = LocalContext.current
    var showComponents by remember { mutableStateOf(true) }

    PageScaffold(
        title = tr(lang, "허가 설명서", "Licenses"),
        backLabel = tr(lang, "뒤로", "Back"),
        onBack = onBack,
    ) {
        Spacer(Modifier.height(8.dp))
        GroupedCard {
            Column(Modifier.padding(16.dp)) {
                Text(
                    tr(lang, "GPL 3.0 오픈소스 컴포넌트", "Includes GPL-3.0 component"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    tr(
                        lang,
                        "프로세스 내부에 통합된 psiphon-tunnel-core (GPL-3.0), 그리고 배포는 자신의 오픈소스 프로토콜을 따르고 그에 맞는 소스 코드를 제공해야 합니다.",
                        "Embeds psiphon-tunnel-core (GPL-3.0). Redistribution must comply with GPL-3.0 terms.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RowDivider()
            NavSettingRow("Psiphon LICENSE (GPL-3.0)") {
                openUrl(ctx, AppLinks.PSIPHON_LICENSE)
            }
        }

        Spacer(Modifier.height(12.dp))
        AccordionCard(
            title = tr(lang, "제3자원 오픈소스 컴포넌트", "Third-party components"),
            summary = "5",
            expanded = showComponents,
            onToggle = { showComponents = !showComponents },
        ) {
            NavSettingRow("amneziawg-go", subtitle = "WG / AWG") { openUrl(ctx, AppLinks.CORE_AWG_REPO) }
            RowDivider()
            NavSettingRow("gVisor", subtitle = "Userspace netstack") { openUrl(ctx, AppLinks.CORE_GVISOR_REPO) }
            RowDivider()
            NavSettingRow("quic-go", subtitle = "QUIC / HTTP3") { openUrl(ctx, AppLinks.CORE_QUICGO_REPO) }
            RowDivider()
            NavSettingRow("usque", subtitle = "MASQUE CONNECT-IP") { openUrl(ctx, AppLinks.CORE_USQUE_REPO) }
            RowDivider()
            NavSettingRow(tr(lang, "이 응용 라이센스", "App license")) { openUrl(ctx, AppLinks.APP_LICENSE) }
        }
    }
}

@Composable
fun UpdateScreen(state: VpnState, lang: String = "zh", onBack: () -> Unit) {
    val ctx = LocalContext.current
    PageScaffold(
        title = tr(lang, "업데이트", "Updates"),
        backLabel = tr(lang, "뒤로", "Back"),
        onBack = onBack,
    ) {
        Spacer(Modifier.height(8.dp))
        GroupedCard {
            ValueSettingRow(tr(lang, "현재 버전", "Current version"), "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            RowDivider()
            ValueSettingRow(tr(lang, "엔진 버전", "Engine"), state.version.ifBlank { "—" })
        }

        Spacer(Modifier.height(12.dp))
        GroupedCard {
            NavSettingRow(tr(lang, "GitHub 발매를 확인하세요", "Check GitHub Releases")) {
                openUrl(ctx, AppLinks.APP_RELEASES)
            }
            RowDivider()
            NavSettingRow(tr(lang, "질문 및 피드백", "Report issue")) {
                openUrl(ctx, AppLinks.APP_ISSUES)
            }
        }
    }
}

/**
 * 局域网共享：精简卡片 + 一键复制地址 + 按需帮助提示。
 */
@Composable
fun LanShareScreen(
    settings: AppSettings,
    state: VpnState,
    onChange: (AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val lang = settings.lang
    val lanIp = LocalNetwork.ipv4(ctx)
    val port = if (settings.proxyPort in 1..65535) settings.proxyPort else 1080
    val host = if (settings.proxyLan) lanIp.ifBlank { "0.0.0.0" } else "127.0.0.1"
    val addr = "$host:$port"
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    PageScaffold(
        title = tr(lang, "로컬 네트워크 공유", "LAN sharing"),
        backLabel = tr(lang, "뒤로", "Back"),
        onBack = onBack,
        actions = {
            HelpTipButton(
                title = tr(lang, "로컬 네트워크 공유 설명", "LAN sharing tips"),
                message = tr(
                    lang,
                    "같은 Wi-Fi에 있는 기기는 아래의 SOCKS5 주소로 공유 가능한 네트워크를 작성합니다. SOCKS5는 인증되지 않습니다. 공공 Wi-Fi에서 로컬네트 접속을 해서는 안됩니다.",
                    "Devices on the same Wi-Fi can use the SOCKS5 address below. SOCKS5 has no auth; avoid enabling LAN access on public Wi-Fi.",
                ),
                closeLabel = tr(lang, "아시다시피", "Got it"),
            )
        },
    ) {
        Spacer(Modifier.height(8.dp))
        GroupedCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("socks5", addr))
                        copied = true
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        tr(lang, "공유 주소 (SOCKS5)", "SOCKS5 address"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        addr,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(
                    onClick = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("socks5", addr))
                        copied = true
                    },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                        contentDescription = tr(lang, "복제", "Copy"),
                        tint = if (copied) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            RowDivider()
            ValueSettingRow(
                tr(lang, "실제 청취", "Listening"),
                state.socks.ifBlank { tr(lang, "열리지 않았습니다.", "Off") },
            )
            RowDivider()
            ValueSettingRow(
                tr(lang, "로컬 도메인 네트워크 IP", "Phone LAN IP"),
                lanIp.ifBlank { "—" },
            )
        }

        GroupHeader(tr(lang, "구성", "Configuration"))
        GroupedCard {
            SwitchSettingRow(
                title = tr(lang, "로컬 에이전트", "Local proxy"),
                subtitle = tr(lang, "로컬 SOCKS5 포트를 오픈", "Enable local SOCKS5 listener"),
                checked = settings.mode == "proxy" || settings.localProxy || settings.proxyLan,
                enabled = settings.mode != "proxy",
                onChange = { on -> onChange(settings.copy(localProxy = on)) },
            )
            RowDivider()
            SwitchSettingRow(
                title = tr(lang, "로컬네트 접속을 허용", "Allow LAN access"),
                subtitle = tr(lang, "0 0 0 0 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00", "Listen on 0.0.0.0 (no auth)"),
                checked = settings.proxyLan,
                onChange = { on ->
                    onChange(settings.copy(proxyLan = on, localProxy = settings.localProxy || on))
                },
            )
            RowDivider()
            InputSettingRow(
                title = tr(lang, "에이전트 포트", "Proxy port"),
                subtitle = tr(lang, "개정 후 다시 시행해야 합니다.", "Reconnect to apply"),
                value = settings.proxyPort.toString(),
                onChange = { v ->
                    val n = v.filter { it.isDigit() }.take(5).toIntOrNull() ?: 0
                    onChange(settings.copy(proxyPort = n.coerceIn(0, 65535)))
                },
            )
        }
    }
}

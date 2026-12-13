package com.xiaohe.vpn

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaohe.vpn.ui.AppPickerScreen
import com.xiaohe.vpn.ui.HomeScreen
import com.xiaohe.vpn.ui.SettingsScreen
import com.xiaohe.vpn.ui.XVpnTheme
import com.xiaohe.vpn.ui.formatPackageList
import com.xiaohe.vpn.ui.parsePackageList
import kotlinx.coroutines.delay

/**
 * 유일한 Activity. 화면은 전부 Compose 이고 로직은 Go 엔진 + VpnService 안에 있다.
 * 여기서는 (1) 시스템 VPN 권한 요청, (2) 버튼 → Service Intent 변환, (3) 화면 전환만 한다.
 *
 * 화면은 홈(연결) / 설정 두 개뿐이다. 설정에서만 앱 선택 화면으로 들어갔다 돌아온다.
 */
class MainActivity : ComponentActivity() {

    /** prepare() 要求授权时，记住用户本来是想连接。 */
    private var pendingConnect = false

    /**
     * 系统 VPN 授权必须由 Activity 发起（VpnService.prepare 返回 Intent）。
     * 拒绝时不能静默失败：写进日志面板，否则界面上只会看到「点了没反应」。
     */
    private val requestVpnPermission = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            EngineBridge.note("[ui] 시스템 VPN 권한이 획득되었습니다")
            if (pendingConnect) {
                pendingConnect = false
                startVpnService(WarpVpnService.ACTION_CONNECT, latestSettings())
            }
        } else {
            pendingConnect = false
            EngineBridge.note("[ui] 당신은 시스템 VPN 권한을 거부했습니다. [ui] 그렇지 않으면 휴대폰의 다른 응용 프로그램이 통로가 될 수 없습니다.")
        }
    }

    private val requestNotifications = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            EngineBridge.note("[ui] 알림 권한 거부：전면 서비스 알림은 보이지 않을 수 있습니다.")
        }
    }

    /** 连接动作需要用「用户此刻看到的设置」，而不是重新读一遍磁盘。 */
    private var settingsSnapshot: AppSettings? = null

    private fun latestSettings(): AppSettings =
        settingsSnapshot ?: SettingsStore.load(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // targetSdk 35 上 edge-to-edge 是强制的；显式调用一次，让 24-34 上的
        // 行为与 35 一致（否则同一份布局在不同系统版本上顶部让位不一样）。
        // 界面自己用 statusBarsPadding/navigationBarsPadding 让开系统栏。
        enableEdgeToEdge()

        // 引擎要在 UI 出现前就建好，否则首帧拿不到 version / 日志。
        // engineOrCreate 里顺带装上「日志落盘 + 未捕获异常兜底」。
        EngineBridge.engineOrCreate(this)
        // 启动标记：不只是方便对照版本，更重要是判断「上次是不是被崩溃/系统杀掉的」
        // —— 闪退本身不留痕迹，这条日志是唯一能自己开口的证据。
        CrashGuard.markStart(this, "UI")

        // 首次启动就把本机 WARP 账号注册好（注册之后才缓存）。
        // 放后台线程，不挡首帧；只在本地没有账号时才真的联网。
        Thread {
            runCatching {
                EngineBridge.prepareAccountsOnFirstLaunch(this, SettingsStore.load(this).proto)
            }
        }.start()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }

        // 이 앱은 WARP + 기본 출구만 쓴다. 예전 설정값이 남아 있어도 항상 이 값으로 고정한다.
        val loaded = SettingsStore.load(this)
        val fixed = loaded.copy(connMode = "warp", psiphon = false, openvpn = false)
        if (fixed != loaded) SettingsStore.save(this, fixed)

        setContent {
            // "home" / "settings" / "picker"
            var screen by remember { mutableStateOf("home") }
            var settings by remember { mutableStateOf(fixed) }
            val state by EngineBridge.state.collectAsStateWithLifecycle()

            settingsSnapshot = settings

            // 뒤로 가기: 앱 선택 → 설정 → 홈 순서로 한 단계씩만 되돌아간다.
            BackHandler(enabled = screen != "home") {
                screen = if (screen == "picker") "settings" else "home"
            }

            // 앱 시작 후 자동 연결: 옵션이 켜져 있고 지금 유휴 상태일 때 한 번만.
            LaunchedEffect(settings.autoConnect) {
                if (settings.autoConnect &&
                    !EngineBridge.state.value.isConnected &&
                    !EngineBridge.state.value.isBusy
                ) {
                    delay(600)
                    toggle(settings)
                }
            }

            XVpnTheme(themeMode = settings.theme) {
                AnimatedContent(
                    targetState = screen,
                    transitionSpec = {
                        val forward = depth(targetState) >= depth(initialState)
                        if (forward) {
                            (slideInHorizontally(tween(260)) { it / 6 } + fadeIn(tween(220)))
                                .togetherWith(slideOutHorizontally(tween(240)) { -it / 8 } + fadeOut(tween(180)))
                        } else {
                            (slideInHorizontally(tween(260)) { -it / 6 } + fadeIn(tween(220)))
                                .togetherWith(slideOutHorizontally(tween(240)) { it / 6 } + fadeOut(tween(180)))
                        }
                    },
                    label = "xvpnScreen",
                ) { target ->
                    when (target) {
                        "settings" -> SettingsScreen(
                            state = state,
                            settings = settings,
                            onChange = { updated ->
                                settings = updated
                                SettingsStore.save(this@MainActivity, updated)
                            },
                            onPickApps = { screen = "picker" },
                            onBack = { screen = "home" },
                        )

                        "picker" -> AppPickerScreen(
                            initial = parsePackageList(settings.splitApps),
                            onApply = { pkgs ->
                                settings = settings.copy(splitApps = formatPackageList(pkgs))
                                SettingsStore.save(this@MainActivity, settings)
                                screen = "settings"
                            },
                            onBack = { screen = "settings" },
                        )

                        else -> HomeScreen(
                            state = state,
                            settings = settings,
                            onToggle = { toggle(settings) },
                            onProtoChange = { p ->
                                val next = settings.copy(proto = p)
                                settings = next
                                SettingsStore.save(this@MainActivity, next)
                                // 연결 중에 프로토콜을 바꾸면 서비스를 끄지 않고 핫스위치한다.
                                if (state.isConnected || state.isBusy) {
                                    startVpnService(WarpVpnService.ACTION_SWITCH_PROTO, next)
                                }
                            },
                            onOpenSettings = { screen = "settings" },
                        )
                    }
                }
            }
        }
    }

    private fun depth(key: String): Int = when (key) {
        "home" -> 0
        "settings" -> 1
        else -> 2
    }

    /**
     * 连接按钮：未连接 → 先要系统 VPN 授权再连；连接中/已连接 → 断开。
     * 连接中也能点（= 取消），这是电脑版那个「点了没反应」的修法。
     */
    private fun toggle(s: AppSettings) {
        val st = EngineBridge.state.value
        if (st.isConnected || st.isBusy) {
            startVpnService(WarpVpnService.ACTION_DISCONNECT, s)
            return
        }
        if (!LocalNetwork.online(this)) {
            EngineBridge.note("[ui] 현재 인터넷 연결이 없습니다")
            return
        }
        // 「仅代理」不建 tun，也就不需要系统 VPN 授权：直接起服务开本地端口。
        // 否则会出现「我只是想开个代理，系统却弹 VPN 授权」的怪事。
        if (!s.isProxyMode) {
            val prepare = VpnService.prepare(this)
            if (prepare != null) {
                // 第一次使用（或授权被撤销）：先要授权，拿到结果再回来连。
                pendingConnect = true
                settingsSnapshot = s
                requestVpnPermission.launch(prepare)
                return
            }
        }
        startVpnService(WarpVpnService.ACTION_CONNECT, s)
    }

    private fun startVpnService(action: String, settings: AppSettings) {
        val intent = Intent(this, WarpVpnService::class.java).apply {
            this.action = action
        }
        if (action == WarpVpnService.ACTION_CONNECT || action == WarpVpnService.ACTION_SWITCH_PROTO) {
            // 把「按下去那一刻的设置」显式带过去。服务读本地设置也能拿到同样的
            // 值，但显式传参才让「这次连接用的是哪套参数」在 intent 里可查，
            // 也避免了「改完设置没保存就点连接」这类竞态。
            intent.putExtra(WarpVpnService.EXTRA_PROTO, settings.proto)
            intent.putExtra(WarpVpnService.EXTRA_PSIPHON, settings.psiphon)
            intent.putExtra(WarpVpnService.EXTRA_OPENVPN, settings.openvpn)
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
}

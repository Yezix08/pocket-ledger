package com.pocket.ledger.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pocket.ledger.BuildConfig
import com.pocket.ledger.service.capture.SelfCheck
import com.pocket.ledger.ui.BackgroundStore
import com.pocket.ledger.ui.Permissions
import com.pocket.ledger.ui.components.GlassCard
import com.pocket.ledger.ui.components.ScreenTopBar
import com.pocket.ledger.ui.rememberPermissionSnapshot
import com.pocket.ledger.util.Dates
import com.pocket.ledger.util.Money
import com.pocket.ledger.ui.theme.Cyan
import com.pocket.ledger.ui.theme.Danger
import com.pocket.ledger.ui.theme.Ink
import com.pocket.ledger.ui.theme.Mint
import com.pocket.ledger.ui.theme.Mist
import com.pocket.ledger.ui.theme.Sakura
import com.pocket.ledger.ui.theme.TextDim
import com.pocket.ledger.ui.theme.TextMain
import com.pocket.ledger.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenBudget: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenChangelog: () -> Unit,
    onOpenBooks: () -> Unit,
    vm: SettingsViewModel = viewModel(),
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val lastCapture by vm.lastCapture.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val restoreResult by vm.restoreResult.collectAsStateWithLifecycle()
    val perms = rememberPermissionSnapshot()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSelfCheck by remember { mutableStateOf(false) }
    var showIgnored by remember { mutableStateOf(false) }
    var showHealth by remember { mutableStateOf(false) }
    var health by remember { mutableStateOf<com.pocket.ledger.ui.viewmodel.DataHealth?>(null) }
    var showReminderTime by remember { mutableStateOf(false) }
    var showCrop by remember { mutableStateOf(false) }
    var cropVideoPath by remember { mutableStateOf<String?>(null) }
    val appearanceAnchor = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val captureAnchor = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val dataAnchor = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val aboutAnchor = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    var pendingRestore by remember { mutableStateOf<android.net.Uri?>(null) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.consumeMessage()
        }
    }

    val billPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::importBill)
    }
    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingRestore = uri
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val path = withContext(Dispatchers.IO) { BackgroundStore.import(context, uri) }
                if (path != null) vm.setBackgroundPath(path)
            }
        }
    }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val path = withContext(Dispatchers.IO) { BackgroundStore.importVideo(context, uri) }
                if (path != null) {
                    vm.setVideo(path)
                    cropVideoPath = path
                    showCrop = true
                }
            }
        }
    }

    LaunchedEffect(Unit) { vm.refresh() }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenTopBar("设置", onBack = onBack)
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                listOf(
                    "外观" to appearanceAnchor,
                    "记账" to captureAnchor,
                    "数据" to dataAnchor,
                    "关于" to aboutAnchor,
                ).forEach { (label, anchor) ->
                    TextButton(onClick = {
                        scope.launch { anchor.bringIntoView() }
                    }) { Text(label, color = Cyan, fontSize = 11.sp) }
                }
            }
            Spacer(Modifier.height(2.dp))

            // ---------- 外观 ----------
            GlassCard(modifier = Modifier.bringIntoViewRequester(appearanceAnchor)) {
                Text("外观", color = TextDim, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("二次元壁纸", color = TextMain, style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (settings.backgroundPath != null) "已设置（存在应用私有目录）" else "默认深夜渐变",
                            color = TextDim,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Button(
                        onClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan.copy(alpha = 0.18f), contentColor = Cyan),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) { Text("选图", fontSize = 12.sp) }
                    if (settings.backgroundPath != null) {
                        TextButton(onClick = {
                            BackgroundStore.clear(context)
                            vm.setBackgroundPath(null)
                        }) { Text("移除", color = Danger, fontSize = 12.sp) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("压暗", color = TextDim, style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = settings.backgroundDim,
                        onValueChange = vm::setBackgroundDim,
                        valueRange = 0f..0.85f,
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = Cyan,
                            activeTrackColor = Cyan,
                            inactiveTrackColor = Color.White.copy(alpha = 0.12f),
                        ),
                    )
                    Text("${(settings.backgroundDim * 100).roundToInt()}%", color = TextDim, fontSize = 11.sp, modifier = Modifier.width(38.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("背景虚化", color = TextMain, style = MaterialTheme.typography.bodyMedium)
                        Text("打开后壁纸轻微模糊，卡片上的字更清楚", color = TextDim, fontSize = 11.sp)
                    }
                    Switch(
                        checked = settings.blurBackground,
                        onCheckedChange = vm::setBlur,
                        colors = SwitchDefaults.colors(checkedThumbColor = Cyan, checkedTrackColor = Cyan.copy(alpha = 0.35f)),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("简洁模式", color = TextMain, style = MaterialTheme.typography.bodyMedium)
                        Text("关壁纸/视频，纯色深底，字最清楚也最省电", color = TextDim, fontSize = 11.sp)
                    }
                    Switch(
                        checked = settings.simpleMode,
                        onCheckedChange = vm::setSimpleMode,
                        colors = SwitchDefaults.colors(checkedThumbColor = Mint, checkedTrackColor = Mint.copy(alpha = 0.35f)),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text("动态背景（视频）", color = TextMain, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (settings.videoPath != null) "已设置视频背景（可重新框选区域）"
                    else "从相册/文件选一段视频，静音循环；横屏视频会框出竖屏区域",
                    color = TextDim,
                    fontSize = 11.sp,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { videoPicker.launch(arrayOf("video/*")) }) {
                        Text(if (settings.videoPath == null) "选视频" else "换一个", color = Cyan, fontSize = 12.sp)
                    }
                    if (settings.videoPath != null) {
                        TextButton(onClick = {
                            cropVideoPath = settings.videoPath
                            showCrop = true
                        }) { Text("重新框选", color = Cyan, fontSize = 12.sp) }
                        TextButton(onClick = { vm.clearVideo() }) {
                            Text("移除", color = Danger, fontSize = 12.sp)
                        }
                    }
                }
                if (settings.videoPath != null) {
                    Text(
                        "建议：MP4 / H.264、1080p 内、10–15 秒、≤30MB。视频背景比静态壁纸更耗电，" +
                            "视频模式下「背景虚化」不生效（用压暗代替）。",
                        color = TextDim,
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                    )
                }
                TextButton(onClick = onOpenGuide) { Text("查看权限引导", color = Cyan, fontSize = 12.sp) }
            }

            // ---------- 自动记账 ----------
            GlassCard(modifier = Modifier.bringIntoViewRequester(captureAnchor)) {
                Text("自动记账", color = TextDim, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("总开关", color = TextMain, style = MaterialTheme.typography.titleMedium)
                        Text("关掉后不再自动抓取，但已记的账不受影响", color = TextDim, fontSize = 11.sp)
                    }
                    Switch(
                        checked = settings.autoCaptureEnabled,
                        onCheckedChange = vm::setAutoCapture,
                        colors = SwitchDefaults.colors(checkedThumbColor = Mint, checkedTrackColor = Mint.copy(alpha = 0.35f)),
                    )
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(vertical = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("抓到就直接入账", color = TextMain, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "默认开：识别到支出先记上，再从通知里改/撤销；关掉后金额>0 也进待确认",
                            color = TextDim,
                            fontSize = 11.sp,
                        )
                    }
                    Switch(
                        checked = settings.autoConfirm,
                        onCheckedChange = vm::setAutoConfirm,
                        colors = SwitchDefaults.colors(checkedThumbColor = Mint, checkedTrackColor = Mint.copy(alpha = 0.35f)),
                    )
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(vertical = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("记账实时卡片", color = TextMain, style = MaterialTheme.typography.titleMedium)
                        Text("每抓一笔弹一条短卡，8 秒自动消失；关了更安静", color = TextDim, fontSize = 11.sp)
                    }
                    Switch(
                        checked = settings.liveCaptureCard,
                        onCheckedChange = vm::setLiveCaptureCard,
                        colors = SwitchDefaults.colors(checkedThumbColor = Cyan, checkedTrackColor = Cyan.copy(alpha = 0.35f)),
                    )
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(vertical = 8.dp))
                PermissionRow(
                    title = "通知使用权",
                    desc = "读取微信/支付宝的支付通知（主通道）",
                    enabled = perms.notificationAccess,
                    onOpen = { Permissions.openNotificationAccess(context) },
                )
                PermissionRow(
                    title = "无障碍服务",
                    desc = "通知读不到时，从支付成功页面兜底",
                    enabled = perms.accessibility,
                    onOpen = { Permissions.openAccessibility(context) },
                )
                PermissionRow(
                    title = "应用通知权限",
                    desc = "有账要确认时给你发本地提醒",
                    enabled = perms.postNotifications,
                    onOpen = { Permissions.openAppNotificationSettings(context) },
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "vivo / iQOO 提示：从最近任务划掉应用时，系统可能把无障碍一起关掉。" +
                        "已开启守护，每 15 分钟自检一次，被关掉会通知你点一下重新开启" +
                        "（Android 不允许 App 自己重开无障碍）。",
                    color = TextDim,
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (lastCapture != null) "最近一次抓取：${lastCapture!!.summary}"
                    else "最近一次抓取：还没有自动抓取过",
                    color = TextDim,
                    fontSize = 11.sp,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { vm.refresh(); showSelfCheck = true }) {
                        Text("解析自检（不花钱验证）", color = Cyan, fontSize = 12.sp)
                    }
                    TextButton(onClick = { showIgnored = true }) {
                        Text("最近忽略的通知", color = TextDim, fontSize = 12.sp)
                    }
                }
            }

            // ---------- 后台存活 ----------
            GlassCard {
                Text("后台存活", color = TextDim, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LiveStatusLine("电池优化已豁免", com.pocket.ledger.service.Survival.isBatteryUnrestricted(context))
                LiveStatusLine("通知使用权", com.pocket.ledger.service.Survival.isNotificationListenerEnabled(context))
                LiveStatusLine("无障碍服务", perms.accessibility)
                LiveStatusLine("通知监听已连接", com.pocket.ledger.service.LedgerNotificationListener.connected)
                if (com.pocket.ledger.service.PermissionDoctor.looksRestricted(context)) {
                    Text(
                        "通知使用权已开，但监听服务没连上——多半是 Android 14 的“受限设置”。" +
                            "点「申请监听权限」会在系统详情页触发授权提示；没有提示就点「应用信息」，" +
                            "右上角 ⋮ → 允许受限制的设置，再回来点「重连通知监听」。",
                        color = Color(0xFFFF8A80),
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    TextButton(
                        onClick = {
                            com.pocket.ledger.service.PermissionDoctor.openNotificationListenerDetail(context)
                        },
                    ) {
                        Text("申请监听权限（触发系统授权）", color = Mint, fontSize = 12.sp)
                    }
                    TextButton(
                        onClick = {
                            val cmd = "adb shell cmd notification allow_listener " +
                                "com.pocket.ledger/com.pocket.ledger.service.LedgerNotificationListener"
                            val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                            cm?.setPrimaryClip(android.content.ClipData.newPlainText("adb", cmd))
                            android.widget.Toast.makeText(context, "ADB 命令已复制", android.widget.Toast.LENGTH_SHORT).show()
                        },
                    ) {
                        Text("复制 ADB 授权命令", color = Cyan, fontSize = 12.sp)
                    }
                }
                LiveStatusLine("常驻服务运行中", vm.keepAliveRunning())
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(onClick = { com.pocket.ledger.service.Survival.requestIgnoreBattery(context) }) {
                        Text("申请电池白名单", color = Cyan, fontSize = 11.sp)
                    }
                    TextButton(onClick = { com.pocket.ledger.service.Survival.openAutoStart(context) }) {
                        Text("自启动 / 后台管理", color = Cyan, fontSize = 11.sp)
                    }
                    TextButton(
                        onClick = {
                            com.pocket.ledger.service.LedgerNotificationListener.requestRebindNow(context)
                        },
                    ) {
                        Text("重连通知监听", color = Cyan, fontSize = 11.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(onClick = { com.pocket.ledger.service.PermissionDoctor.openAppDetails(context) }) {
                        Text("应用信息（⋮）", color = Cyan, fontSize = 11.sp)
                    }
                    TextButton(onClick = { com.pocket.ledger.service.PermissionDoctor.openNotificationAccess(context) }) {
                        Text("通知使用权", color = Cyan, fontSize = 11.sp)
                    }
                    TextButton(onClick = { com.pocket.ledger.service.PermissionDoctor.openAccessibility(context) }) {
                        Text("无障碍设置", color = Cyan, fontSize = 11.sp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("常驻后台（静音通知）", color = TextMain, style = MaterialTheme.typography.bodyMedium)
                        Text("挂一条静音通知提升进程优先级，被系统清理的概率更低", color = TextDim, fontSize = 10.sp)
                    }
                    Switch(
                        checked = settings.keepAlive,
                        onCheckedChange = vm::setKeepAlive,
                        colors = SwitchDefaults.colors(checkedThumbColor = Mint, checkedTrackColor = Mint.copy(alpha = 0.35f)),
                    )
                }
                Text(
                    "OPPO/ColorOS：允许自启动 + 电池优化选「不限制」；vivo/iQOO/OriginOS：允许自启动 + 后台高耗电。" +
                        "Android 不允许 App 自己开这些开关，只能跳过去让你点一下。",
                    color = TextDim,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                )
            }

            // ---------- 流体云自检 ----------
            val live = vm.liveStatus()
            GlassCard {
                Text("流体云 / 实时卡片", color = TextDim, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LiveStatusLine("Android 16（API 36）", live.android16)
                LiveStatusLine("系统允许提升为实时通知", live.canPromote)
                LiveStatusLine("应用通知权限", live.notificationsEnabled)
                LiveStatusLine("待确认通知渠道", live.channelEnabled)
                Spacer(Modifier.height(6.dp))
                Text(
                    if (live.ready) "看起来支持：点「发测试卡」，再点通知上的「点一下确认」看状态变化。"
                    else "系统没开放 promoted 通知：只会显示普通通知卡，这不影响记账。",
                    color = TextDim,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = vm::testLiveCard) {
                        Text("发测试卡", color = Cyan, fontSize = 12.sp)
                    }
                    TextButton(onClick = { Permissions.openAppNotificationSettings(context) }) {
                        Text("通知设置", color = TextDim, fontSize = 12.sp)
                    }
                }
            }

            // ---------- 记账提醒 ----------
            GlassCard {
                Text("记账提醒", color = TextDim, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("每天提醒记一笔", color = TextMain, style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (settings.reminderEnabled) {
                                "每天 ${"%02d:%02d".format(settings.reminderHour, settings.reminderMinute)} 提醒"
                            } else {
                                "关着；开了之后到点发一条本地通知"
                            },
                            color = TextDim,
                            fontSize = 11.sp,
                        )
                    }
                    Switch(
                        checked = settings.reminderEnabled,
                        onCheckedChange = { enabled ->
                            vm.setReminder(enabled, settings.reminderHour, settings.reminderMinute)
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = Cyan, checkedTrackColor = Cyan.copy(alpha = 0.35f)),
                    )
                }
                if (settings.reminderEnabled) {
                    TextButton(onClick = { showReminderTime = true }) {
                        Text("改时间", color = Cyan, fontSize = 12.sp)
                    }
                }
            }

            // ---------- 数据 ----------
            GlassCard(modifier = Modifier.bringIntoViewRequester(dataAnchor)) {
                Text("数据", color = TextDim, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    "账目全部保存在本机的 Room 数据库里（应用私有目录），没有网络权限，不会上传任何东西。",
                    color = TextDim,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(4.dp))
                Text("卸载应用会一起删掉数据，重要账目请用系统换机助手迁移。", color = Sakura.copy(alpha = 0.9f), fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = { vm.clearMerchantMemory() }) {
                    Text(
                        "清空商户学习记录（当前 ${settings.merchantMemory.size} 条）",
                        color = TextDim,
                        fontSize = 11.sp,
                    )
                }
                TextButton(onClick = { vm.exportDiagnostics() }) {
                    Text("导出诊断信息（发给大肥鱼排查）", color = Cyan, fontSize = 11.sp)
                }
                TextButton(onClick = {
                    scope.launch {
                        health = vm.healthCheck()
                        showHealth = true
                    }
                }) {
                    Text("数据体检（重复 / 0 元 / 缺商户）", color = Cyan, fontSize = 11.sp)
                }
            }

            // ---------- 导出 / 备份 / 导入 ----------
            GlassCard {
                Text("导出与备份", color = TextDim, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { vm.exportCsv() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("导出 CSV", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = { vm.backupDatabase() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("备份数据库", fontSize = 12.sp) }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { billPicker.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("导入账单（CSV / Excel / zip）", fontSize = 12.sp) }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { restorePicker.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("从备份恢复（.db）", fontSize = 12.sp) }
                Spacer(Modifier.height(6.dp))
                Text(
                    "导出会调起系统分享，可存到微信/文件管理；CSV 用 Excel 直接能开。备份是完整数据库文件。",
                    color = TextDim,
                    fontSize = 10.sp,
                )
            }

            // ---------- 预算与周期 ----------
            GlassCard {
                Text("预算与周期", color = TextDim, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenBudget() }
                        .padding(vertical = 10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("分类预算", color = TextMain, style = MaterialTheme.typography.titleMedium)
                        Text("给餐饮 / 娱乐等单独设每月上限", color = TextDim, fontSize = 11.sp)
                    }
                    Text("›", color = Cyan, fontSize = 20.sp)
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenRecurring() }
                        .padding(vertical = 10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("周期记账", color = TextMain, style = MaterialTheme.typography.titleMedium)
                        Text("房租、话费、会员费每月自动记一笔", color = TextDim, fontSize = 11.sp)
                    }
                    Text("›", color = Cyan, fontSize = 20.sp)
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenBooks() }
                        .padding(vertical = 10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("账本管理", color = TextMain, style = MaterialTheme.typography.titleMedium)
                        Text("日常 / 旅行 / 装修，分开记账互不干扰", color = TextDim, fontSize = 11.sp)
                    }
                    Text("›", color = Cyan, fontSize = 20.sp)
                }
            }

            // ---------- 关于 ----------
            GlassCard(modifier = Modifier.bringIntoViewRequester(aboutAnchor), onClick = onOpenChangelog) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("大肥鱼账本", color = TextMain, style = MaterialTheme.typography.titleMedium)
                        Text("版本 ${BuildConfig.VERSION_NAME}", color = TextDim, fontSize = 11.sp)
                    }
                    Text("更新记录 ›", color = Cyan, fontSize = 11.sp)
                }
                Spacer(Modifier.height(4.dp))
                Text("純本地 · 无网络权限 · 无广告", color = Cyan.copy(alpha = 0.8f), fontSize = 10.sp)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showSelfCheck) {
        SelfCheckDialog(onDismiss = { showSelfCheck = false })
    }

    pendingRestore?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            containerColor = Mist,
            title = { Text("从备份恢复？", color = TextMain) },
            text = {
                Text(
                    "会用备份覆盖当前全部数据（账本、流水、分类、预算）。\n" +
                        "恢复前会自动把当前数据备份一份，后悔了还能找回。",
                    color = TextDim,
                    fontSize = 12.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    vm.restoreDatabase(uri)
                }) { Text("确认恢复", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("取消") } },
        )
    }

    restoreResult?.let { result ->
        AlertDialog(
            onDismissRequest = { vm.consumeRestoreResult() },
            containerColor = Mist,
            title = { Text("恢复结果", color = TextMain) },
            text = { Text(result, color = TextDim, fontSize = 12.sp) },
            confirmButton = { TextButton(onClick = { vm.consumeRestoreResult() }) { Text("好") } },
        )
    }

    if (showIgnored) {
        val notices = vm.ignoredNotices()
        AlertDialog(
            onDismissRequest = { showIgnored = false },
            containerColor = Mist,
            title = { Text("最近忽略的通知", color = TextMain) },
            text = {
                if (notices.isEmpty()) {
                    Text("还没有被忽略的通知", color = TextDim, fontSize = 12.sp)
                } else {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        notices.forEach { notice ->
                            Text(
                                "• ${notice.reason}  ${formatMinute(notice.time)}",
                                color = Sakura,
                                fontSize = 11.sp,
                            )
                            Text(notice.text, color = TextDim, fontSize = 10.sp)
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.clearIgnored(); showIgnored = false }) { Text("清空") }
            },
            dismissButton = { TextButton(onClick = { showIgnored = false }) { Text("关闭") } },
        )
    }

    if (showReminderTime) {
        var hour by remember(settings.reminderHour) { androidx.compose.runtime.mutableIntStateOf(settings.reminderHour) }
        var minute by remember(settings.reminderMinute) { androidx.compose.runtime.mutableIntStateOf(settings.reminderMinute) }
        AlertDialog(
            onDismissRequest = { showReminderTime = false },
            containerColor = Mist,
            title = { Text("提醒时间", color = TextMain) },
            text = {
                Column {
                    Text("每天这个点提醒你记一笔", color = TextDim, fontSize = 11.sp)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${"%02d".format(hour)} : ${"%02d".format(minute)}", color = TextMain, fontSize = 28.sp)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { hour = (hour + 23) % 24 }) { Text("−时", color = Cyan) }
                        TextButton(onClick = { hour = (hour + 1) % 24 }) { Text("+时", color = Cyan) }
                        TextButton(onClick = { minute = (minute + 55) % 60 }) { Text("−分", color = Cyan) }
                        TextButton(onClick = { minute = (minute + 5) % 60 }) { Text("+分", color = Cyan) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.setReminder(true, hour, minute)
                    showReminderTime = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showReminderTime = false }) { Text("取消") } },
        )
    }

    if (showHealth) {
        val report = health
        AlertDialog(
            onDismissRequest = { showHealth = false },
            containerColor = Mist,
            title = { Text("数据体检", color = TextMain) },
            text = {
                if (report == null) {
                    Text("正在检查…", color = TextDim, fontSize = 12.sp)
                } else {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("共 ${report.total} 笔流水", color = TextMain, fontSize = 12.sp)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (report.ok) "没有发现 0 元或疑似重复的记录" else "发现以下问题（点开对应记录可修改/删除）",
                            color = if (report.ok) Mint else Sakura,
                            fontSize = 11.sp,
                        )
                        if (report.zeroAmount.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text("0 元记录 ${report.zeroAmount.size} 笔", color = Sakura, fontSize = 11.sp)
                            report.zeroAmount.take(5).forEach {
                                Text("· ${Dates.chineseDateTime(it.timestamp)} ${it.categoryName} ${Money.yuan(it.amount)}", color = TextDim, fontSize = 10.sp)
                            }
                        }
                        if (report.duplicates.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text("疑似重复 ${report.duplicates.size} 组", color = Sakura, fontSize = 11.sp)
                            report.duplicates.take(5).forEach { group ->
                                val first = group.first()
                                Text("· ${Dates.chineseDateTime(first.timestamp)} ${first.categoryName} ${Money.yuan(first.amount)} ×${group.size}", color = TextDim, fontSize = 10.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("缺商户的自动记录：${report.noMerchant} 笔（可在明细里逐条补）", color = TextDim, fontSize = 10.sp)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHealth = false }) { Text("好") } },
        )
    }

    if (showCrop) {
        val path = cropVideoPath ?: settings.videoPath
        if (path != null) {
            val config = androidx.compose.ui.platform.LocalConfiguration.current
            val aspect = config.screenWidthDp.toFloat() / config.screenHeightDp.toFloat()
            com.pocket.ledger.ui.VideoCropDialog(
                videoPath = path,
                screenAspect = aspect,
                initial = if (settings.videoPath != null) {
                    listOf(settings.videoCropL, settings.videoCropT, settings.videoCropW, settings.videoCropH)
                } else {
                    null
                },
                onDismiss = { showCrop = false },
                onConfirm = { l, top, w, h ->
                    vm.setVideoCrop(l, top, w, h)
                    showCrop = false
                },
            )
        }
    }
}

private fun formatMinute(time: Long): String =
    java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(time))

@Composable
private fun SelfCheckDialog(onDismiss: () -> Unit) {
    val results = remember { SelfCheck.run() }
    val passed = results.count { it.passed }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = com.pocket.ledger.ui.theme.Mist,
        title = {
            Text(
                "解析自检 ${passed}/${results.size} 通过",
                color = TextMain,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                results.forEach { result ->
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            if (result.passed) "✓" else "✗",
                            color = if (result.passed) Mint else Danger,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(result.title, color = TextMain, fontSize = 12.sp)
                            Text(result.detail, color = TextDim, fontSize = 10.sp)
                        }
                    }
                }
                Text(
                    "这只是在本机跑解析样例，证明识别逻辑正常；真实账单靠通知使用权/无障碍抓取。",
                    color = TextDim,
                    fontSize = 10.sp,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("好") } },
    )
}

@Composable
private fun PermissionRow(title: String, desc: String, enabled: Boolean, onOpen: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = TextMain, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.width(6.dp))
                Text(
                    if (enabled) "已开启" else "未开启",
                    color = if (enabled) Mint else Danger,
                    fontSize = 11.sp,
                )
            }
            Text(desc, color = TextDim, fontSize = 11.sp)
        }
        TextButton(onClick = onOpen) {
            Text(if (enabled) "查看" else "去开启", color = Cyan, fontSize = 12.sp)
        }
    }
}

@Composable
private fun LiveStatusLine(label: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 1.dp)) {
        Box(
            Modifier
                .size(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(if (ok) Mint else Danger.copy(alpha = 0.8f)),
        )
        Spacer(Modifier.width(6.dp))
        Text(label, color = if (ok) TextMain else TextDim, fontSize = 11.sp)
    }
}

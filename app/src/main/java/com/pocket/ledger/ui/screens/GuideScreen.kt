package com.pocket.ledger.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocket.ledger.ui.Permissions
import com.pocket.ledger.ui.components.GlassCard
import com.pocket.ledger.ui.components.ScreenTopBar
import com.pocket.ledger.ui.rememberPermissionSnapshot
import com.pocket.ledger.ui.theme.Cyan
import com.pocket.ledger.ui.theme.Danger
import com.pocket.ledger.ui.theme.Ink
import com.pocket.ledger.ui.theme.Mint
import com.pocket.ledger.ui.theme.Sakura
import com.pocket.ledger.ui.theme.TextDim
import com.pocket.ledger.ui.theme.TextMain

@Composable
fun GuideScreen(
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val perms = rememberPermissionSnapshot()

    Scaffold(containerColor = Color.Transparent) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenTopBar("自动记账怎么开", onBack = onBack)

            Text(
                "手动记账永远是完整的。自动记账只是帮你少打几个字——\n" +
                    "它从微信/支付宝的支付通知里读出金额和商户，你来核对。",
                color = TextDim,
                fontSize = 12.sp,
                lineHeight = 19.sp,
            )

            StepCard(
                index = "01",
                title = "开启通知使用权",
                desc = "系统设置 → 通知与状态栏 → 通知使用权 → 找到「大肥鱼账本」打开。\n" +
                    "这是主通道，微信/支付宝一付款就能读到。",
                done = perms.notificationAccess,
                actionLabel = "去开启",
                onAction = { Permissions.openNotificationAccess(context) },
            )
            StepCard(
                index = "02",
                title = "开启无障碍服务（可选但推荐）",
                desc = "设置 → 无障碍 → 已下载的应用 → 大肥鱼账本 → 打开。\n" +
                    "通知被系统拦截时，靠它从「支付成功」页面兜底。",
                done = perms.accessibility,
                actionLabel = "去开启",
                onAction = { Permissions.openAccessibility(context) },
            )
            StepCard(
                index = "03",
                title = "允许发通知",
                desc = "用来提醒「有一笔待确认的账单」，不开也不会丢账。",
                done = perms.postNotifications,
                actionLabel = "去开启",
                onAction = { Permissions.openAppNotificationSettings(context) },
            )

            GlassCard(fill = Color(0xFF3A1220).copy(alpha = 0.55f), borderColor = Sakura.copy(alpha = 0.35f)) {
                Text("系统后台小提示", color = Sakura, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "• ColorOS：应用详情 → 耗电管理 → 允许后台活动，最近任务里下拉锁定\n" +
                        "• OriginOS（iQOO/vivo）：设置 → 应用与权限 → 自启动 打开；电池 → 后台耗电管理 → 允许\n" +
                        "• vivo 有个特殊行为：从最近任务划掉时可能把无障碍一起关掉。App 已开守护，每 15 分钟自检，被关会提醒你点一下重新开启\n" +
                        "• 通知使用权偶尔会被系统重置，发现不记了就来这里看一眼状态",
                    color = TextDim,
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                )
            }

            Button(
                onClick = onDone,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Ink),
            ) {
                Text("开始使用", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            }
            TextButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                Text("先跳过，之后在设置里再开", color = TextDim, fontSize = 11.sp)
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun StepCard(
    index: String,
    title: String,
    desc: String,
    done: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(index, color = Cyan.copy(alpha = 0.5f), fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(0.dp))
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = TextMain, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.fillMaxWidth(0f))
                    if (done) Text("已开启", color = Mint, fontSize = 11.sp)
                }
                Spacer(Modifier.height(4.dp))
                Text(desc, color = TextDim, fontSize = 11.sp, lineHeight = 17.sp)
            }
        }
        if (!done) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onAction) { Text(actionLabel, color = Cyan, fontSize = 12.sp) }
            }
        }
    }
}

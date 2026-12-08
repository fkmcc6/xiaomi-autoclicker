package com.mi.autoclicker

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.mi.autoclicker.data.ClickerStateBus
import com.mi.autoclicker.data.ScriptRepository
import com.mi.autoclicker.model.ClickScript
import com.mi.autoclicker.model.GlobalSettings
import com.mi.autoclicker.model.ScriptMode
import com.mi.autoclicker.service.AutoClickerAccessibilityService
import com.mi.autoclicker.ui.MiAutoClickerTheme
import com.mi.autoclicker.util.XiaomiPermissionHelper
import kotlin.math.hypot
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScriptRepository.init(applicationContext)
        enableEdgeToEdge()
        setContent {
            MiAutoClickerTheme {
                MainAppScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var currentTab by remember { mutableIntStateOf(0) }
    var hasAccessibility by remember { mutableStateOf(XiaomiPermissionHelper.isAccessibilityEnabled(context)) }
    var hasOverlay by remember { mutableStateOf(XiaomiPermissionHelper.canDrawOverlays(context)) }
    var hasBatteryUnrestricted by remember {
        mutableStateOf(XiaomiPermissionHelper.isIgnoringBatteryOptimizations(context))
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAccessibility = XiaomiPermissionHelper.isAccessibilityEnabled(context)
                hasOverlay = XiaomiPermissionHelper.canDrawOverlays(context)
                hasBatteryUnrestricted = XiaomiPermissionHelper.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "小米自动连点器 Pro",
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp
                        )
                        Text(
                            text = XiaomiPermissionHelper.getDeviceSystemLabel(),
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(
                    selected = currentTab == 0,
                    onClick = { currentTab = 0 },
                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                    label = { Text("控制台") }
                )
                NavigationBarItem(
                    selected = currentTab == 1,
                    onClick = { currentTab = 1 },
                    icon = { Icon(Icons.Default.List, contentDescription = null) },
                    label = { Text("脚本库") }
                )
                NavigationBarItem(
                    selected = currentTab == 2,
                    onClick = { currentTab = 2 },
                    icon = { Icon(Icons.Default.Build, contentDescription = null) },
                    label = { Text("测试靶场") }
                )
                NavigationBarItem(
                    selected = currentTab == 3,
                    onClick = { currentTab = 3 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("防风控设置") }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentTab) {
                0 -> HomeDashboardTab(
                    hasAccessibility = hasAccessibility,
                    hasOverlay = hasOverlay,
                    hasBatteryUnrestricted = hasBatteryUnrestricted,
                    onRequestNotificationIfNeeded = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                )
                1 -> ScriptLibraryTab(onSwitchHome = { currentTab = 0 })
                2 -> BuiltInTestArenaTab()
                3 -> AntiDetectionSettingsTab()
            }
        }
    }
}

@Composable
private fun HomeDashboardTab(
    hasAccessibility: Boolean,
    hasOverlay: Boolean,
    hasBatteryUnrestricted: Boolean,
    onRequestNotificationIfNeeded: () -> Unit
) {
    val context = LocalContext.current
    val serviceConnected by ClickerStateBus.isServiceConnected.collectAsState()
    val overlayVisible by ClickerStateBus.isOverlayVisible.collectAsState()
    val statusBanner by ClickerStateBus.statusBanner.collectAsState()
    val executedCycles by ClickerStateBus.executedCycles.collectAsState()
    val executedActions by ClickerStateBus.executedActions.collectAsState()

    val readyToLaunch = (hasAccessibility || serviceConnected) && hasOverlay

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 核心启动卡片
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            ),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (overlayVisible) "🟢 悬浮窗已开启" else "⚪ 悬浮窗未开启",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "轮次 $executedCycles · 动作 $executedActions",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }

                Text(
                    text = "当前状态：$statusBanner",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = {
                            onRequestNotificationIfNeeded()
                            if (!hasOverlay) {
                                Toast.makeText(context, "请先授予悬浮窗权限", Toast.LENGTH_SHORT).show()
                                XiaomiPermissionHelper.openOverlayPermissionSettings(context)
                                return@Button
                            }
                            val svc = AutoClickerAccessibilityService.instance
                            if (svc == null) {
                                Toast.makeText(context, "请先在下方开启无障碍服务", Toast.LENGTH_SHORT).show()
                                XiaomiPermissionHelper.openAccessibilitySettings(context)
                                return@Button
                            }
                            if (overlayVisible) {
                                svc.hideFloatingPanel()
                            } else {
                                svc.showFloatingPanel()
                                Toast.makeText(context, "悬浮窗已启动，可切到任意应用或游戏使用", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (overlayVisible) Color(0xFFD32F2F) else MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (overlayVisible) "关闭悬浮窗控制台" else "启动悬浮窗控制台",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (!readyToLaunch) {
                    Text(
                        text = "提示：首次使用请先完成下方第 1、2 项核心授权。",
                        fontSize = 12.sp,
                        color = Color(0xFFFFCC80)
                    )
                }
            }
        }

        // 使用快速说明
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("操作指南", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    text = "• 手势录制：点击悬浮窗「● 录制」→ 在屏幕上正常点击、长按或曲线滑动（松手后会自动透传给底层应用）→ 点击顶部「✓ 完成」即可保存并循环回放。\n" +
                        "• 靶心连点：点击「+ 点击」或「+ 滑动」拖到目标位置，轻点靶心可单独改毫秒间隔与按压时长。\n" +
                        "• 物理急停：连点过快点不到暂停时，直接按一下手机侧边的【音量减键】即可瞬间停止。",
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Text(
            text = "小米 HyperOS / MIUI 权限与防杀后台向导",
            fontWeight = FontWeight.Bold,
            fontSize = 15.5.sp,
            modifier = Modifier.padding(top = 4.dp)
        )

        // 权限 1：无障碍服务 + Android 13/14+ 受限设置说明
        PermissionStepCard(
            stepTitle = "1. 开启无障碍服务（必选）",
            isGranted = hasAccessibility || serviceConnected,
            description = "用于免 Root 模拟手指点击与滑动轨迹。在【无障碍 → 已下载的应用】中找到「小米自动连点器 Pro」并开启。\n" +
                "⚠️ 小米澎湃OS / Android 13+ 提示：若开关呈灰色提示“受限制的设置”，请先点下方【解锁受限设置】进入应用详情页 → 点击右上角「⋮」→ 选择「允许受限制的设置」，再返回开启无障碍。",
            primaryActionLabel = if (hasAccessibility || serviceConnected) "重新检查" else "去开启无障碍",
            onPrimaryAction = { XiaomiPermissionHelper.openAccessibilitySettings(context) },
            secondaryActionLabel = "解锁受限设置",
            onSecondaryAction = { XiaomiPermissionHelper.openAppDetailsSettings(context) }
        )

        // 权限 2：悬浮窗
        PermissionStepCard(
            stepTitle = "2. 允许显示在其他应用上层（必选）",
            isGranted = hasOverlay,
            description = "用于在游戏或应用上方悬挂控制条、靶心与录制图层。",
            primaryActionLabel = if (hasOverlay) "已授权" else "去开启悬浮窗",
            onPrimaryAction = { XiaomiPermissionHelper.openOverlayPermissionSettings(context) }
        )

        // 权限 3：电池无限制
        PermissionStepCard(
            stepTitle = "3. 省电策略设为「无限制」（强烈推荐）",
            isGranted = hasBatteryUnrestricted,
            description = "防止小米系统切到后台几分钟后自动断开无障碍服务导致挂机中断。",
            primaryActionLabel = if (hasBatteryUnrestricted) "已设为无限制" else "一键申请无限制",
            onPrimaryAction = { XiaomiPermissionHelper.requestIgnoreBatteryOptimizations(context) }
        )

        // 权限 4：小米专属保活
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "4. 小米专属后台权限与任务锁定（长时间挂机推荐）",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp
                )
                Text(
                    text = "建议在小米权限页开启「后台弹出界面」与「锁屏显示」；呼出小米多任务后台，长按本应用卡片点击「🔒 锁定」图标，一键清理内存时不会被误杀。",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = { XiaomiPermissionHelper.openXiaomiSpecialPermissions(context) }
                    ) {
                        Text("小米后台弹出权限", fontSize = 12.5.sp)
                    }
                    OutlinedButton(
                        onClick = { XiaomiPermissionHelper.openXiaomiAutoStartSettings(context) }
                    ) {
                        Text("自启动设置", fontSize = 12.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionStepCard(
    stepTitle: String,
    isGranted: Boolean,
    description: String,
    primaryActionLabel: String,
    onPrimaryAction: () -> Unit,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stepTitle, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isGranted) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = if (isGranted) Color(0xFF00E676) else Color(0xFFFFAB40),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isGranted) "已就绪" else "待开启",
                        fontSize = 12.sp,
                        color = if (isGranted) Color(0xFF00E676) else Color(0xFFFFAB40),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Text(
                text = description,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onPrimaryAction,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(primaryActionLabel, fontSize = 12.5.sp)
                }
                if (secondaryActionLabel != null && onSecondaryAction != null) {
                    OutlinedButton(
                        onClick = onSecondaryAction,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(secondaryActionLabel, fontSize = 12.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScriptLibraryTab(onSwitchHome: () -> Unit) {
    val context = LocalContext.current
    val scripts by ScriptRepository.scripts.collectAsState()
    var editingScript by remember { mutableStateOf<ClickScript?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("已保存脚本 (${scripts.size})", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            OutlinedButton(onClick = { showImportDialog = true }) {
                Text("导入 JSON 脚本", fontSize = 12.5.sp)
            }
        }

        if (scripts.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "暂无保存的脚本\n启动悬浮窗后点击「● 录制」录制屏幕手势，或摆放靶点后点击「💾 保存」即可在此管理。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(scripts, key = { it.id }) { script ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(15.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(script.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    val modeTag = if (script.mode == ScriptMode.RECORDED_MACRO) {
                                        "手势轨迹录制"
                                    } else {
                                        "多点靶心方案"
                                    }
                                    val loopTag = if (script.loopCount == 0) "无限循环" else "循环 ${script.loopCount} 轮"
                                    Text(
                                        text = "$modeTag · 共 ${script.steps.size} 步 · $loopTag · ${script.playbackSpeed}x 倍速",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { editingScript = script }) {
                                    Icon(Icons.Default.Edit, contentDescription = "编辑")
                                }
                                IconButton(
                                    onClick = {
                                        val json = ScriptRepository.exportScriptJson(script)
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("MiAutoClickerScript", json))
                                        Toast.makeText(context, "脚本 JSON 已复制到剪贴板", Toast.LENGTH_SHORT).show()
                                    }
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = "导出")
                                }
                                IconButton(onClick = { ScriptRepository.deleteScript(script.id) }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "删除",
                                        tint = Color(0xFFFF5252)
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    val svc = AutoClickerAccessibilityService.instance
                                    if (svc == null) {
                                        Toast.makeText(context, "请先开启无障碍服务与悬浮窗权限", Toast.LENGTH_SHORT).show()
                                        onSwitchHome()
                                    } else {
                                        svc.loadAndPrepareScript(script)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("装载到悬浮窗使用")
                            }
                        }
                    }
                }
            }
        }
    }

    editingScript?.let { target ->
        EditScriptDialog(
            script = target,
            onDismiss = { editingScript = null },
            onSave = { updated ->
                ScriptRepository.saveScript(updated)
                editingScript = null
            }
        )
    }

    if (showImportDialog) {
        ImportScriptDialog(
            onDismiss = { showImportDialog = false },
            onImport = { raw ->
                ScriptRepository.importScriptJson(raw)
                    .onSuccess {
                        Toast.makeText(context, "成功导入：${it.name}", Toast.LENGTH_SHORT).show()
                        showImportDialog = false
                    }
                    .onFailure { err ->
                        Toast.makeText(context, "导入失败：${err.message}", Toast.LENGTH_LONG).show()
                    }
            }
        )
    }
}

@Composable
private fun EditScriptDialog(
    script: ClickScript,
    onDismiss: () -> Unit,
    onSave: (ClickScript) -> Unit
) {
    var name by remember { mutableStateOf(script.name) }
    var loopCountText by remember { mutableStateOf(script.loopCount.toString()) }
    var loopIntervalText by remember { mutableStateOf(script.loopIntervalMs.toString()) }
    var speed by remember { mutableFloatStateOf(script.playbackSpeed) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑脚本运行策略") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("脚本名称") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = loopCountText,
                    onValueChange = { loopCountText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("循环次数（填 0 代表无限循环）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(
                    value = loopIntervalText,
                    onValueChange = { loopIntervalText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("每轮循环间隔 (毫秒 ms)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                Text(
                    text = "回放倍速：${((speed * 10).roundToInt() / 10f)}x",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Slider(
                    value = speed,
                    onValueChange = { speed = (it * 10).roundToInt() / 10f },
                    valueRange = 0.5f..3.0f
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        script.copy(
                            name = name.trim().ifBlank { script.name },
                            loopCount = loopCountText.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            loopIntervalMs = loopIntervalText.toLongOrNull()?.coerceAtLeast(0L) ?: 200L,
                            playbackSpeed = speed
                        )
                    )
                }
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun ImportScriptDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var jsonText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入脚本 JSON") },
        text = {
            OutlinedTextField(
                value = jsonText,
                onValueChange = { jsonText = it },
                label = { Text("在此粘贴导出的 JSON 文本") },
                minLines = 5,
                maxLines = 10,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onImport(jsonText) }) { Text("确认导入") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun BuiltInTestArenaTab() {
    var tapCount by remember { mutableIntStateOf(0) }
    val recentTimestamps = remember { mutableStateListOf<Long>() }
    var currentCps by remember { mutableIntStateOf(0) }

    val trailPoints = remember { mutableStateListOf<Offset>() }
    var lastSwipeStats by remember { mutableStateOf("在下方画板滑动或测试录制回放轨迹") }
    var swipeStartTs by remember { mutableLongStateOf(0L) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("连点与手势回放测试靶场", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            OutlinedButton(
                onClick = {
                    tapCount = 0
                    recentTimestamps.clear()
                    currentCps = 0
                    trailPoints.clear()
                    lastSwipeStats = "已重置计数与轨迹"
                }
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("清零", fontSize = 12.5.sp)
            }
        }

        // 高频连点靶区
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(165.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(20.dp))
                .pointerInteropFilter { event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        val now = SystemClock.uptimeMillis()
                        tapCount++
                        recentTimestamps.add(now)
                        recentTimestamps.removeAll { now - it > 1000L }
                        currentCps = recentTimestamps.size
                    }
                    true
                },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$tapCount",
                    fontSize = 44.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "实时点击速率：$currentCps 次/秒 (CPS)",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "把悬浮靶心拖到此区域点击「▶ 开始」即可实测连点",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        Text(
            text = lastSwipeStats,
            fontSize = 12.5.sp,
            color = MaterialTheme.colorScheme.secondary
        )

        // 滑动轨迹感应画板
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF151820))
                .border(1.dp, Color(0xFF2E3545), RoundedCornerShape(20.dp))
                .pointerInteropFilter { event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            swipeStartTs = SystemClock.uptimeMillis()
                            trailPoints.clear()
                            trailPoints.add(Offset(event.x, event.y))
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            trailPoints.add(Offset(event.x, event.y))
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            trailPoints.add(Offset(event.x, event.y))
                            val dur = SystemClock.uptimeMillis() - swipeStartTs
                            val dist = if (trailPoints.size >= 2) {
                                hypot(
                                    trailPoints.last().x - trailPoints.first().x,
                                    trailPoints.last().y - trailPoints.first().y
                                ).roundToInt()
                            } else 0
                            lastSwipeStats = "最近手势：采样 ${trailPoints.size} 点 · 直线跨度 ${dist}px · 耗时 ${dur}ms"
                            true
                        }
                        else -> false
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (trailPoints.size == 1) {
                    drawCircle(
                        color = Color(0xFFFF6900),
                        radius = 16f,
                        center = trailPoints.first()
                    )
                } else if (trailPoints.size > 1) {
                    val path = Path().apply {
                        moveTo(trailPoints.first().x, trailPoints.first().y)
                        for (i in 1 until trailPoints.size) {
                            lineTo(trailPoints[i].x, trailPoints[i].y)
                        }
                    }
                    drawPath(
                        path = path,
                        color = Color(0xFF00E5FF),
                        style = Stroke(width = 9f, cap = StrokeCap.Round)
                    )
                    drawCircle(Color(0xFF00E676), radius = 12f, center = trailPoints.first())
                    drawCircle(Color(0xFFFF6900), radius = 12f, center = trailPoints.last())
                }
            }
            if (trailPoints.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "滑动与手势回放感应区",
                        color = Color(0xFF5C667A),
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun AntiDetectionSettingsTab() {
    val savedSettings by ScriptRepository.settings.collectAsState()

    var defaultInterval by remember(savedSettings) {
        mutableFloatStateOf(savedSettings.defaultClickIntervalMs.toFloat())
    }
    var defaultDuration by remember(savedSettings) {
        mutableFloatStateOf(savedSettings.defaultPressDurationMs.toFloat())
    }
    var defaultSwipeDur by remember(savedSettings) {
        mutableFloatStateOf(savedSettings.defaultSwipeDurationMs.toFloat())
    }
    var randomOffset by remember(savedSettings) {
        mutableFloatStateOf(savedSettings.randomOffsetPx.toFloat())
    }
    var randomJitter by remember(savedSettings) {
        mutableFloatStateOf(savedSettings.randomJitterMs.toFloat())
    }
    var volumeStop by remember(savedSettings) {
        mutableStateOf(savedSettings.volumeDownEmergencyStop)
    }
    var recordPassThrough by remember(savedSettings) {
        mutableStateOf(savedSettings.autoPassThroughOnRecord)
    }

    fun pushUpdate(
        interval: Long = defaultInterval.roundToInt().toLong(),
        duration: Long = defaultDuration.roundToInt().toLong(),
        swipeDur: Long = defaultSwipeDur.roundToInt().toLong(),
        offset: Int = randomOffset.roundToInt(),
        jitter: Long = randomJitter.roundToInt().toLong(),
        vol: Boolean = volumeStop,
        pass: Boolean = recordPassThrough
    ) {
        ScriptRepository.updateSettings(
            GlobalSettings(
                defaultClickIntervalMs = interval,
                defaultPressDurationMs = duration,
                defaultSwipeDurationMs = swipeDur,
                randomOffsetPx = offset,
                randomJitterMs = jitter,
                volumeDownEmergencyStop = vol,
                autoPassThroughOnRecord = pass
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("新增靶点默认参数", fontWeight = FontWeight.Bold, fontSize = 15.sp)

                Text("默认点击间隔：${defaultInterval.roundToInt()} ms", fontSize = 13.sp)
                Slider(
                    value = defaultInterval,
                    onValueChange = { defaultInterval = it },
                    onValueChangeFinished = { pushUpdate() },
                    valueRange = 20f..1000f
                )

                Text("默认按压时长：${defaultDuration.roundToInt()} ms", fontSize = 13.sp)
                Slider(
                    value = defaultDuration,
                    onValueChange = { defaultDuration = it },
                    onValueChangeFinished = { pushUpdate() },
                    valueRange = 15f..300f
                )

                Text("默认滑动耗时：${defaultSwipeDur.roundToInt()} ms", fontSize = 13.sp)
                Slider(
                    value = defaultSwipeDur,
                    onValueChange = { defaultSwipeDur = it },
                    onValueChangeFinished = { pushUpdate() },
                    valueRange = 80f..1500f
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("防检测随机化（模拟真人点击）", fontWeight = FontWeight.Bold, fontSize = 15.sp)

                Text("随机坐标微偏移半径：±${randomOffset.roundToInt()} px", fontSize = 13.sp)
                Slider(
                    value = randomOffset,
                    onValueChange = { randomOffset = it },
                    onValueChangeFinished = { pushUpdate() },
                    valueRange = 0f..25f
                )

                Text("随机间隔时间抖动：0 ~ ${randomJitter.roundToInt()} ms", fontSize = 13.sp)
                Slider(
                    value = randomJitter,
                    onValueChange = { randomJitter = it },
                    onValueChangeFinished = { pushUpdate() },
                    valueRange = 0f..250f
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("安全与录制控制", fontWeight = FontWeight.Bold, fontSize = 15.sp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("按【音量减键】紧急停止", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            "连点或录制中按下音量减键立即终止，日常空闲时不影响调音量",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = volumeStop,
                        onCheckedChange = {
                            volumeStop = it
                            pushUpdate(vol = it)
                        }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("录制时自动透传手势", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            "开启后，录制时每次松手都会立即把点击/滑动传递给底层 App，支持连续多步界面操作录制",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = recordPassThrough,
                        onCheckedChange = {
                            recordPassThrough = it
                            pushUpdate(pass = it)
                        }
                    )
                }
            }
        }
    }
}

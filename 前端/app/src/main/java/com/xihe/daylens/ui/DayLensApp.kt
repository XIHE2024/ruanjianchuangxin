package com.xihe.daylens.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xihe.daylens.DayLensViewModel

private val tabs = listOf("首页", "录入", "待办", "偏好")
private val icons = listOf(Icons.Default.Home, Icons.Default.Edit, Icons.AutoMirrored.Filled.List, Icons.Default.Settings)
internal const val SAMPLE_TEXT = "明天下午三点在图书馆开组会，上午九点去教学楼A302上课。"

internal val dayLensColors = lightColorScheme(
    primary = Color(0xFF00695C),
    primaryContainer = Color(0xFFDAF3EB),
    onPrimaryContainer = Color(0xFF005348),
    secondary = Color(0xFF40645C),
    secondaryContainer = Color(0xFFCEEEE4),
    onSecondaryContainer = Color(0xFF104E42),
    background = Color(0xFFF5F8F7),
    surface = Color.White,
    surfaceContainer = Color(0xFFF0F5F3),
    surfaceContainerHighest = Color(0xFFE8F1EE),
    onSurface = Color(0xFF162E2B),
    onSurfaceVariant = Color(0xFF50645F),
    outline = Color(0xFF718681),
    outlineVariant = Color(0xFFDAE4E1),
)

@Composable
fun DayLensApp(viewModel: DayLensViewModel) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var lastImport by rememberSaveable { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val message by viewModel.message.collectAsStateWithLifecycle()
    val sharedImportVersion by viewModel.sharedImportVersion.collectAsStateWithLifecycle()

    LaunchedEffect(sharedImportVersion) {
        if (sharedImportVersion > lastImport) {
            lastImport = sharedImportVersion
            selectedTab = 1
        }
    }
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            viewModel.dismissMessage()
        }
    }

    MaterialTheme(colorScheme = dayLensColors) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    tabs.forEachIndexed { index, label ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = { Icon(icons[index], contentDescription = null) },
                            label = { Text(label) },
                        )
                    }
                }
            },
        ) { padding ->
            val modifier = Modifier.padding(padding).consumeWindowInsets(padding).imePadding()
            when (selectedTab) {
                0 -> HomeScreen(modifier, onImport = { selectedTab = 1 }, onSample = { viewModel.importSharedText(SAMPLE_TEXT) })
                1 -> TaskEditorScreen(modifier, viewModel, onConfirmed = { selectedTab = 2 })
                2 -> TasksScreen(modifier, viewModel, onAdd = { selectedTab = 1 })
                else -> SettingsScreen(modifier, viewModel)
            }
        }
    }
}

@Composable
private fun HomeScreen(modifier: Modifier, onImport: () -> Unit, onSample: () -> Unit) {
    Page(modifier, "随行镜 DayLens", "Android 本地交互原型 · 数据仅保存在本机") {
        InfoCard("聊天待办", "输入一句话，自动整理出时间、事项和地点。核对表格后保存到本机。")
        Button(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("一句话记待办") }
        OutlinedButton(onClick = onSample, modifier = Modifier.fillMaxWidth()) { Text("载入虚构演示文本") }
        InfoCard("购物决策", "标签拍摄、OCR 识别和两商品比较需眼镜 SDK 与模型接口；当前未接入。")
        InfoCard("聚餐安排", "餐厅检索与预约状态需后端接口；当前可用一句话记录聚餐待办。")
    }
}

@Composable
private fun SettingsScreen(modifier: Modifier, viewModel: DayLensViewModel) {
    val preference by viewModel.preferenceText.collectAsStateWithLifecycle()
    Page(modifier, "偏好与授权", "本地原型配置 · 云端与设备权限尚未接入") {
        OutlinedTextField(
            value = preference,
            onValueChange = viewModel::setPreference,
            label = { Text("食物偏好（例如：少糖）") },
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = viewModel::savePreference, modifier = Modifier.fillMaxWidth()) {
            Text("保存本地偏好")
        }
        InfoCard("数据说明", "草稿确认后，事项与来源原文保存在本机 Room 数据库；可在待办页逐条删除。偏好保存在本机应用设置中。")
        InfoCard("待接入", "账号隔离、来源统一删除、保留期清理、云端增强授权和完整权限管理依赖团队接口协议。")
    }
}

@Composable
private fun Page(
    modifier: Modifier,
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium)
        }
        content()
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun InfoCard(title: String, description: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description)
        }
    }
}

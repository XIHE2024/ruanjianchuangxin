package com.xihe.daylens.ui

import android.net.Uri
import android.widget.ImageView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xihe.daylens.DayLensViewModel
import com.xihe.daylens.data.TaskEntity

private val tabs = listOf("首页", "导入与草稿", "今日待办", "偏好与授权")
private const val SAMPLE_TEXT = "周五晚上七点，四个人在人民广场附近聚餐，人均100元以内。"

@Composable
fun DayLensApp(viewModel: DayLensViewModel) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val message by viewModel.message.collectAsStateWithLifecycle()
    val sharedImportVersion by viewModel.sharedImportVersion.collectAsStateWithLifecycle()

    LaunchedEffect(sharedImportVersion) {
        if (sharedImportVersion > 0) selectedTab = 1
    }
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            viewModel.dismissMessage()
        }
    }

    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    NavigationBar {
                        tabs.forEachIndexed { index, label ->
                            NavigationBarItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = { Text(listOf("⌂", "✎", "☷", "⚙")[index]) },
                                label = { Text(label) },
                            )
                        }
                    }
                },
            ) { padding ->
                when (selectedTab) {
                    0 -> HomeScreen(Modifier.padding(padding), onImport = { selectedTab = 1 }, onSample = {
                        viewModel.setSourceText(SAMPLE_TEXT)
                        selectedTab = 1
                    })
                    1 -> ImportScreen(Modifier.padding(padding), viewModel, onConfirmed = { selectedTab = 2 })
                    2 -> TasksScreen(Modifier.padding(padding), viewModel)
                    else -> SettingsScreen(Modifier.padding(padding), viewModel)
                }
            }
        }
    }
}


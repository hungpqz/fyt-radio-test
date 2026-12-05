package com.fytcan.radiocheck.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.fytcan.radiocheck.BuildConfig
import com.fytcan.radiocheck.data.RadioRepository
import com.fytcan.radiocheck.update.Updater

private val TABS = listOf("Trạng thái", "Quét đài", "Checklist xe", "Kết luận", "Nhật ký")

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RadioRepository.init(this)
        setContent {
            MaterialTheme {
                val ctx = LocalContext.current
                var tab by rememberSaveable { mutableIntStateOf(0) }
                // Màn hình mở thì giữ kết nối; đóng thì thả (trừ khi đang quét).
                DisposableEffect(Unit) {
                    RadioRepository.acquire()
                    onDispose { RadioRepository.release() }
                }
                LaunchedEffect(Unit) { Updater.check(ctx) }
                Scaffold(topBar = {
                    TopAppBar(title = { Text("RadioCheck ${BuildConfig.VERSION_NAME}") })
                }) { pad ->
                    Column(Modifier.fillMaxSize().padding(pad)) {
                        UpdateBanner()
                        ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                            TABS.forEachIndexed { i, t ->
                                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                            }
                        }
                        Box(Modifier.fillMaxSize()) {
                            when (tab) {
                                0 -> StatusScreen(goScan = { tab = 1 })
                                1 -> ScanScreen(goVerdict = { tab = 3 })
                                2 -> ChecklistScreen(goVerdict = { tab = 3 })
                                3 -> VerdictScreen()
                                else -> LogScreen()
                            }
                        }
                    }
                }
            }
        }
    }
}

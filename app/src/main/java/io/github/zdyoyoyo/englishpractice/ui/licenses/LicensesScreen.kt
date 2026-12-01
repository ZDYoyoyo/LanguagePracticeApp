package io.github.zdyoyoyo.englishpractice.ui.licenses

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 一組第三方元件與它的授權 */
data class OssEntry(val name: String, val owner: String, val license: String, val url: String)

object OssLicenses {
    const val APACHE_2 = "Apache License 2.0"
    const val GOOGLE_TERMS = "Google 服務條款（專有軟體）"

    val entries = listOf(
        OssEntry("Android Jetpack（AndroidX）：Core、Activity、Compose UI、Material 3、Lifecycle、Navigation、Room、WorkManager、Credentials",
            "The Android Open Source Project", APACHE_2, "https://developer.android.com/jetpack/androidx"),
        OssEntry("Material Icons", "Google", APACHE_2, "https://fonts.google.com/icons"),
        OssEntry("Kotlin Standard Library", "JetBrains s.r.o.", APACHE_2, "https://kotlinlang.org"),
        OssEntry("kotlinx.coroutines", "JetBrains s.r.o.", APACHE_2, "https://github.com/Kotlin/kotlinx.coroutines"),
        OssEntry("kotlinx.serialization", "JetBrains s.r.o.", APACHE_2, "https://github.com/Kotlin/kotlinx.serialization"),
        OssEntry("Google Identity Services（Google 登入）、Google Play services Auth", "Google LLC", GOOGLE_TERMS,
            "https://developers.google.com/terms"),
        OssEntry("Google Mobile Ads SDK（AdMob）、User Messaging Platform", "Google LLC", GOOGLE_TERMS,
            "https://developers.google.com/admob/terms"),
    )
}

/** 設定 → 開源授權：列出用到的第三方元件，並附上 Apache License 2.0 全文 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val apacheText = remember {
        runCatching { context.assets.open("licenses/apache-2.0.txt").bufferedReader().use { it.readText() } }.getOrDefault("")
    }
    var showFull by rememberSaveable { mutableStateOf(false) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("開源授權") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } },
        )
    }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("本 App 使用了以下第三方元件，感謝這些專案的作者。", style = MaterialTheme.typography.bodyMedium)
            OssLicenses.entries.forEach { e ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(e.name, style = MaterialTheme.typography.titleSmall)
                        Text("© ${e.owner}", style = MaterialTheme.typography.bodySmall)
                        Text("授權：${e.license}", style = MaterialTheme.typography.bodySmall)
                        SelectionContainer { Text(e.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                    }
                }
            }
            Text(
                "字型使用手機系統內建字型；App 圖示與商店圖片由開發者自行製作。",
                style = MaterialTheme.typography.bodySmall,
            )
            if (apacheText.isNotBlank()) {
                OutlinedButton(onClick = { showFull = !showFull }) {
                    Text(if (showFull) "收起 Apache License 2.0 全文" else "顯示 Apache License 2.0 全文")
                }
                if (showFull) {
                    SelectionContainer {
                        Text(apacheText, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp)
                    }
                }
            }
        }
    }
}

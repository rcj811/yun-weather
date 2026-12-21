package tw.rcj811.yunweather.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import tw.rcj811.yunweather.BuildConfig
import tw.rcj811.yunweather.data.AppSettings
import tw.rcj811.yunweather.data.Updater
import java.io.File

class UpdateController(private val ctx: Context, private val scope: CoroutineScope) {
    enum class Phase { IDLE, ASK, DOWNLOADING, PERMISSION, READY, ERROR }

    var phase by mutableStateOf(Phase.IDLE)
    var info by mutableStateOf<Updater.Info?>(null)
    var progress by mutableFloatStateOf(0f)
    var error by mutableStateOf("")
    private var apk: File? = null
    var checking by mutableStateOf(false)
        private set

    /** auto = 開 App 時自動檢查（每 6 小時最多一次、不吵人）；手動則一定回報結果 */
    fun check(auto: Boolean) {
        val s = AppSettings(ctx)
        if (auto && System.currentTimeMillis() - s.getLong("updCheck") < 6 * 3600_000L) return
        if (checking) return
        checking = true
        scope.launch {
            val i = try { Updater.check() } catch (e: Exception) { null }
            checking = false
            s.putLong("updCheck", System.currentTimeMillis())
            when {
                i != null && Updater.isNewer(i) -> {
                    if (auto && s.getString("updSkip") == i.version) return@launch
                    info = i; phase = Phase.ASK
                }
                !auto && i == null -> Toast.makeText(ctx, "目前無法檢查更新，請稍後再試", Toast.LENGTH_SHORT).show()
                !auto -> Toast.makeText(ctx, "已經是最新版 v${BuildConfig.VERSION_NAME}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun later() {
        info?.let { AppSettings(ctx).putString("updSkip", it.version) }
        phase = Phase.IDLE
    }

    fun start() {
        val i = info ?: return
        phase = Phase.DOWNLOADING
        progress = 0f
        scope.launch {
            try {
                apk = Updater.download(ctx, i) { p -> progress = p }
                install()
            } catch (e: Exception) {
                error = e.message ?: "下載失敗"
                phase = Phase.ERROR
            }
        }
    }

    fun install() {
        val f = apk ?: return
        if (!Updater.canInstall(ctx)) {
            phase = Phase.PERMISSION
            return
        }
        phase = Phase.READY
        Updater.install(ctx, f)
    }

    fun openPermission() = Updater.openInstallPermission(ctx)
}

@Composable
fun UpdateDialogs(c: UpdateController) {
    val i = c.info
    when (c.phase) {
        UpdateController.Phase.ASK -> AlertDialog(
            onDismissRequest = { c.later() },
            title = { Text("有新版本 v${i?.version}") },
            text = { Text("目前是 v${BuildConfig.VERSION_NAME}。要現在下載並更新嗎？\n更新後城市與設定都會保留。") },
            confirmButton = { TextButton(onClick = { c.start() }) { Text("更新") } },
            dismissButton = { TextButton(onClick = { c.later() }) { Text("稍後") } },
        )
        UpdateController.Phase.DOWNLOADING -> AlertDialog(
            onDismissRequest = {},
            title = { Text("正在下載 v${i?.version}") },
            text = {
                Column {
                    LinearProgressIndicator(progress = { c.progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    Text("${(c.progress * 100).toInt()}%")
                }
            },
            confirmButton = {},
        )
        UpdateController.Phase.PERMISSION -> AlertDialog(
            onDismissRequest = { c.phase = UpdateController.Phase.IDLE },
            title = { Text("需要開啟一次權限") },
            text = { Text("第一次線上更新，需要允許「云天氣」安裝應用程式。\n\n按「去開啟」→ 打開「允許來自這個來源」→ 回到云天氣按「繼續安裝」。") },
            confirmButton = { TextButton(onClick = { c.install() }) { Text("繼續安裝") } },
            dismissButton = { TextButton(onClick = { c.openPermission() }) { Text("去開啟") } },
        )
        UpdateController.Phase.ERROR -> AlertDialog(
            onDismissRequest = { c.phase = UpdateController.Phase.IDLE },
            title = { Text("更新失敗") },
            text = { Text(c.error + "\n請確認網路後再試一次。") },
            confirmButton = { TextButton(onClick = { c.start() }) { Text("重試") } },
            dismissButton = { TextButton(onClick = { c.phase = UpdateController.Phase.IDLE }) { Text("關閉") } },
        )
        else -> {}
    }
}

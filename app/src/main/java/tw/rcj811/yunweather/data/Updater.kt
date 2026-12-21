package tw.rcj811.yunweather.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import tw.rcj811.yunweather.BuildConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 線上更新：到公開的 GitHub 專案 rcj811/yun-weather 查最新版，下載後交給系統安裝。
 * 版本號 v1.0.N 的 N 就是 versionCode。
 */
object Updater {
    const val REPO = "rcj811/yun-weather"

    data class Info(val version: String, val code: Int, val url: String, val sizeBytes: Long)

    suspend fun check(): Info? = withContext(Dispatchers.IO) {
        val conn = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "YunWeather-Android")
        try {
            if (conn.responseCode != 200) return@withContext null
            val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val tag = o.getString("tag_name").removePrefix("v")
            val code = tag.substringAfterLast('.').toIntOrNull() ?: return@withContext null
            val assets = o.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) {
                    return@withContext Info(tag, code, a.getString("browser_download_url"), a.optLong("size", 0))
                }
            }
            null
        } finally {
            conn.disconnect()
        }
    }

    fun isNewer(info: Info) = info.code > BuildConfig.VERSION_CODE

    suspend fun download(ctx: Context, info: Info, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "yun-weather-v${info.version}.apk")
        var url = URL(info.url)
        var conn: HttpURLConnection
        var hops = 0
        while (true) {   // GitHub answers with a redirect to its file server
            conn = url.openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.setRequestProperty("User-Agent", "YunWeather-Android")
            val c = conn.responseCode
            if (c in 300..399 && hops < 5) {
                url = URL(url, conn.getHeaderField("Location")); conn.disconnect(); hops++; continue
            }
            if (c != 200) throw RuntimeException("下載失敗（HTTP $c）")
            break
        }
        val total = conn.contentLengthLong.takeIf { it > 0 } ?: info.sizeBytes
        conn.inputStream.use { input ->
            out.outputStream().use { output ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                    done += n
                    if (total > 0) progress((done.toFloat() / total).coerceIn(0f, 1f))
                }
            }
        }
        conn.disconnect()
        out
    }

    /** 安裝前需要「允許安裝不明應用程式」；還沒允許時先打開設定頁，回傳 false */
    fun canInstall(ctx: Context) = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(ctx: Context) {
        val i = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }

    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk)
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }
}

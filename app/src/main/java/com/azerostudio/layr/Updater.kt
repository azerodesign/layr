package com.azerostudio.layr

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * In-app updater Layr: cek GitHub Releases
 * azerodesign/layr, download APK, verifikasi package+versi,
 * lalu serahkan ke installer sistem.
 *
 * Status sumber (2026-12-21): repo/release belum terpublish,
 * endpoint mengembalikan 404. Kode ini siap; updater hidup
 * begitu release pertama dipublish. UI menampilkan error
 * jujur selama belum ada release.
 */
object Updater {
    private const val LATEST_URL =
        "https://api.github.com/repos/azerodesign/layr/releases/latest"

    data class Release(val version: String, val notes: String, val apkUrl: String)

    fun currentVersion(ctx: Context): String = runCatching {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
    }.getOrDefault("?")

    private fun parseVer(v: String): List<Int> =
        v.trim().removePrefix("v").split(".")
            .map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }

    fun isNewer(remote: String, current: String): Boolean {
        val r = parseVer(remote); val c = parseVer(current)
        for (i in 0 until maxOf(r.size, c.size)) {
            val a = r.getOrElse(i) { 0 }; val b = c.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    /** Cek release terbaru. Callback di thread pemanggil? Tidak:
     *  onResult dipanggil dari background thread, UI post sendiri. */
    fun check(onResult: (Release?, String?) -> Unit) {
        Thread {
            try {
                val conn = URL(LATEST_URL).openConnection() as HttpURLConnection
                conn.connectTimeout = 10000; conn.readTimeout = 15000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "Layr-Updater")
                val code = conn.responseCode
                if (code == 404) {
                    onResult(null, "Belum ada release di GitHub (404). " +
                        "Updater siap, menunggu release pertama dipublish.")
                    return@Thread
                }
                if (code !in 200..299) {
                    onResult(null, "Server update menjawab HTTP $code")
                    return@Thread
                }
                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                val tag = json.optString("tag_name")
                val notes = json.optString("body")
                var apkUrl = ""
                val assets = json.optJSONArray("assets")
                if (assets != null) for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk")) {
                        apkUrl = a.optString("browser_download_url"); break
                    }
                }
                if (tag.isBlank() || apkUrl.isBlank()) {
                    onResult(null, "Release ditemukan tapi tidak ada APK-nya")
                } else onResult(Release(tag, notes, apkUrl), null)
            } catch (e: Exception) {
                onResult(null, "Gagal cek update: ${e.message ?: e.javaClass.simpleName}")
            }
        }.start()
    }

    /** Download APK ke cache dengan progress 0..100. */
    fun download(ctx: Context, url: String,
                 onProgress: (Int) -> Unit,
                 onDone: (File?, String?) -> Unit) {
        Thread {
            try {
                val dir = File(ctx.cacheDir, "update").apply { mkdirs() }
                val out = File(dir, "Layr-update.apk")
                var conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000; conn.readTimeout = 30000
                conn.setRequestProperty("User-Agent", "Layr-Updater")
                conn.instanceFollowRedirects = true
                if (conn.responseCode !in 200..299) {
                    onDone(null, "Download gagal HTTP ${conn.responseCode}")
                    return@Thread
                }
                val total = conn.contentLengthLong
                var done = 0L; var lastPct = -1
                conn.inputStream.use { input ->
                    out.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n); done += n
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt()
                                if (pct != lastPct) { lastPct = pct; onProgress(pct) }
                            }
                        }
                    }
                }
                // Verifikasi: package harus Layr, versionCode lebih tinggi
                val info = ctx.packageManager.getPackageArchiveInfo(out.absolutePath, 0)
                val cur = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
                when {
                    info == null -> onDone(null, "File download bukan APK valid")
                    info.packageName != "com.azerostudio.layr" ->
                        onDone(null, "Package APK salah: ${info.packageName}")
                    info.longVersionCode <= cur.longVersionCode ->
                        onDone(null, "Versi APK tidak lebih baru dari yang terpasang")
                    else -> onDone(out, null)
                }
            } catch (e: Exception) {
                onDone(null, "Download gagal: ${e.message ?: e.javaClass.simpleName}")
            }
        }.start()
    }

    /** Serahkan APK terverifikasi ke installer sistem. */
    fun install(ctx: Context, apk: File): String? {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            runCatching {
                ctx.startActivity(Intent(
                    android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return "Izinkan dulu \"Install aplikasi tidak dikenal\" untuk Layr, " +
                "lalu tekan Download & Install lagi."
        }
        val uri = Uri.parse("content://com.azerostudio.layr.updatefiles/Layr-update.apk")
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { ctx.startActivity(intent); null }
            .getOrElse { "Installer tidak bisa dibuka: ${it.message}" }
    }
}

/** Provider minimal pengganti FileProvider (build manual tanpa
 *  AndroidX): hanya menyajikan APK update dari cache. */
class UpdateFileProvider : ContentProvider() {
    override fun onCreate() = true
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val ctx = context ?: return null
        val f = File(File(ctx.cacheDir, "update"), "Layr-update.apk")
        if (!f.exists()) return null
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun getType(uri: Uri) = "application/vnd.android.package-archive"
    override fun query(uri: Uri, p: Array<out String>?, s: String?,
                       a: Array<out String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?,
                        a: Array<out String>?) = 0
}

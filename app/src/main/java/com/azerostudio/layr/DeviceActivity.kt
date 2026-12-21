package com.azerostudio.layr

import android.app.Activity
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

/**
 * Spek device + aplikasi latar. Semua data nyata dari sistem.
 *
 * JUJUR soal batas Android: aplikasi pihak ketiga TIDAK bisa melihat
 * daftar proses aplikasi lain (sejak Android 5.1 runningAppProcesses
 * cuma mengembalikan proses sendiri). Yang bisa dibuka adalah
 * Usage Access: statistik pemakaian (terakhir aktif + lama di depan),
 * bukan daftar proses live. Halaman ini menulis itu apa adanya dan
 * menyediakan tombol minta izinnya.
 */
class DeviceActivity : Activity() {
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val bg = Color.parseColor("#0E0A1F")
    private val surface = Color.parseColor("#171233")
    private val primary = Color.parseColor("#A78BFA")
    private val onSurface = Color.parseColor("#E9E5FF")
    private val muted = Color.parseColor("#8B84A8")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build()
    }

    override fun onResume() {
        super.onResume()
        build() // refresh setelah balik dari pengaturan izin
    }

    override fun onPause() {
        super.onPause()
        heartbeatHandler.removeCallbacksAndMessages(null)
    }

    // ---------- heartbeat live RAM/CPU ----------
    private val heartbeatHandler = Handler(Looper.getMainLooper())
    private var lastCpuTotal = -1L
    private var lastCpuIdle = -1L

    /** CPU% sistem dari /proc/stat (agregat, bukan per aplikasi). */
    private fun cpuPercent(): Int? = runCatching {
        val line = java.io.File("/proc/stat").bufferedReader().use { it.readLine() }
        val parts = line.trim().split(Regex("\\s+")).drop(1).map { it.toLong() }
        val idle = parts[3] + parts.getOrElse(4) { 0L }
        val total = parts.sum()
        val prevTotal = lastCpuTotal; val prevIdle = lastCpuIdle
        lastCpuTotal = total; lastCpuIdle = idle
        if (prevTotal < 0 || total <= prevTotal) return null
        val dTotal = total - prevTotal
        val dIdle = idle - prevIdle
        ((dTotal - dIdle) * 100 / dTotal).toInt().coerceIn(0, 100)
    }.getOrNull()

    /**
     * Grafik denyut: garis ungu berdenyut mengikuti pemakaian RAM
     * sistem live (sampel tiap ~900ms). Lonjakan digambar ala
     * monitor jantung: baseline datar lalu spike setinggi beban.
     */
    inner class HeartbeatView : View(this@DeviceActivity) {
        val samples = ArrayDeque<Float>() // fraksi RAM terpakai 0..1
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.parseColor("#A78BFA")
        }
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(6).toFloat()
            strokeCap = Paint.Cap.ROUND
            color = Color.argb(36, 167, 139, 250)
        }
        private val grid = Paint().apply {
            color = Color.argb(22, 167, 139, 250); strokeWidth = 1f
        }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DDD6FE")
        }
        var pulse = 0f

        fun push(frac: Float) {
            samples.addLast(frac.coerceIn(0f, 1f))
            while (samples.size > 42) samples.removeFirst()
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 0 || h <= 0) return
            var gx = 0f
            while (gx < w) { canvas.drawLine(gx, 0f, gx, h, grid); gx += dp(24) }
            var gy = 0f
            while (gy < h) { canvas.drawLine(0f, gy, w, gy, grid); gy += dp(24) }
            if (samples.size < 2) return
            val base = h * 0.72f
            val amp = h * 0.58f
            val step = w / 41f
            val path = Path()
            val list = samples.toList()
            val offset = 42 - list.size
            list.forEachIndexed { i, f ->
                val x = (offset + i) * step
                // spike jantung: titik beban tinggi menjulang, sisanya
                // baseline berdenyut kecil mengikuti beban
                val spike = if (i % 6 == 5) f else f * 0.22f
                val y = base - spike * amp
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, glow)
            canvas.drawPath(path, line)
            val lastF = list.last()
            val lx = (offset + list.size - 1) * step
            val ly = base - (if ((list.size - 1) % 6 == 5) lastF else lastF * 0.22f) * amp
            canvas.drawCircle(lx, ly, dp(3) + pulse * dp(2), dot)
        }
    }

    private fun sysProp(key: String): String? = runCatching {
        val c = Class.forName("android.os.SystemProperties")
        (c.getMethod("get", String::class.java).invoke(null, key) as String)
            .takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun gb(bytes: Long) = String.format(Locale.US, "%.1f GB", bytes / 1e9)

    private fun build() {
        val scroll = ScrollView(this).apply { setBackgroundColor(bg) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(40))
        }
        scroll.addView(root)
        root.addView(TextView(this).apply {
            text = "Spek device"
            textSize = 26f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
        })
        root.addView(TextView(this).apply {
            text = "Data nyata dari sistem · Layr v1.0.9"
            textSize = 13f; setTextColor(muted); setPadding(0, dp(4), 0, dp(8))
        })

        // ---------- perangkat ----------
        val am = getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val stat = StatFs(Environment.getDataDirectory().path)
        val batt = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batt?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batt?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val battPct = if (level >= 0) level * 100 / scale else -1
        val charging = (batt?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1) in
            intArrayOf(BatteryManager.BATTERY_STATUS_CHARGING,
                BatteryManager.BATTERY_STATUS_FULL)
        val tempC = (batt?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val dm = resources.displayMetrics
        val refresh = runCatching {
            @Suppress("DEPRECATION") windowManager.defaultDisplay.refreshRate
        }.getOrDefault(0f)
        val hyperOs = sysProp("ro.mi.os.version.name")
        val miui = sysProp("ro.miui.ui.version.name")
        val chipset = if (Build.VERSION.SDK_INT >= 31) {
            listOf(Build.SOC_MANUFACTURER, Build.SOC_MODEL)
                .filter { !it.isNullOrBlank() && it != "unknown" }
                .joinToString(" ").ifBlank { Build.HARDWARE }
        } else Build.HARDWARE
        val upH = SystemClock.elapsedRealtime() / 3_600_000
        val upM = (SystemClock.elapsedRealtime() / 60_000) % 60

        root.addView(category("Perangkat", R.drawable.ic_phone))
        root.addView(card {
            addView(row("Model", R.drawable.ic_phone, "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})"))
            addView(row("Sistem", R.drawable.ic_android, buildString {
                append("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                if (hyperOs != null) append(" · HyperOS $hyperOs")
                else if (miui != null) append(" · MIUI $miui")
            }))
            addView(row("Chipset", R.drawable.ic_cpu, chipset))
            addView(row("CPU", R.drawable.ic_cpu, "${Runtime.getRuntime().availableProcessors()} core · " +
                Build.SUPPORTED_ABIS.firstOrNull().orEmpty()))
            addView(row("RAM", R.drawable.ic_memory, "${gb(mem.availMem)} bebas dari ${gb(mem.totalMem)}" +
                if (mem.lowMemory) " · memori rendah!" else ""))
            addView(row("Storage", R.drawable.ic_storage, "${gb(stat.availableBytes)} bebas dari ${gb(stat.totalBytes)}"))
            addView(row("Baterai", R.drawable.ic_battery, if (battPct >= 0)
                "$battPct%${if (charging) " · mengisi" else ""} · ${tempC}°C" else "tidak terbaca"))
            addView(row("Layar", R.drawable.ic_display, "${dm.widthPixels}×${dm.heightPixels} · " +
                "${dm.densityDpi} dpi" +
                if (refresh > 0) " · ${refresh.toInt()} Hz" else ""))
            addView(row("Uptime", R.drawable.ic_clock, "${upH} jam ${upM} menit"))
        })

        // ---------- heartbeat live ----------
        root.addView(category("Heartbeat device", R.drawable.ic_memory))
        val heartbeat = HeartbeatView()
        val heartbeatLabel = TextView(this).apply {
            textSize = 13f; setTextColor(muted)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        root.addView(card {
            addView(LinearLayout(this@DeviceActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(Icons.view(this@DeviceActivity, R.drawable.ic_memory, 18))
                addView(TextView(this@DeviceActivity).apply {
                    text = "  Denyut RAM live"
                    textSize = 15f; setTextColor(onSurface)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                })
            })
            addView(heartbeat.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(110))
                    .apply { topMargin = dp(8) }
            })
            addView(heartbeatLabel)
        })
        heartbeatHandler.removeCallbacksAndMessages(null)
        val tick = object : Runnable {
            override fun run() {
                val m = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
                val used = m.totalMem - m.availMem
                val frac = if (m.totalMem > 0) used.toFloat() / m.totalMem else 0f
                heartbeat.push(frac)
                heartbeat.pulse = if (heartbeat.pulse > 0.5f) 0f else 1f
                val cpu = cpuPercent()
                heartbeatLabel.text = "RAM terpakai ${gb(used)} dari ${gb(m.totalMem)}" +
                    " (${(frac * 100).toInt()}%)" +
                    (if (cpu != null) " · CPU sistem $cpu%" else "") +
                    if (m.lowMemory) " · memori rendah!" else ""
                heartbeatHandler.postDelayed(this, 900)
            }
        }
        heartbeatHandler.post(tick)

        // ---------- aplikasi latar ----------
        root.addView(category("Aplikasi di latar belakang", R.drawable.ic_layers))
        val usageOk = hasUsageAccess()
        root.addView(card {
            addView(TextView(this@DeviceActivity).apply {
                text = "Android tidak mengizinkan aplikasi pihak ketiga membaca " +
                    "RAM/CPU per aplikasi lain (proses lain tidak terlihat sejak " +
                    "Android 5.1), jadi Layr tidak mengarang angka per aplikasi. " +
                    "Yang nyata: denyut RAM/CPU sistem live di atas, plus daftar " +
                    "aplikasi paling aktif dari Usage Access (terakhir aktif + " +
                    "lama di depan 24 jam), urut dari yang paling makan waktu. " +
                    "Bar = porsi aktivitas, bukan RAM per aplikasi."
                textSize = 13f; setTextColor(muted)
                setLineSpacing(0f, 1.25f)
            })
            if (!usageOk) {
                addView(Button(this@DeviceActivity).apply {
                    text = "Izinkan Usage Access"
                    isAllCaps = false; textSize = 15f
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        cornerRadius = dp(24).toFloat()
                        setColor(Color.parseColor("#7C3AED"))
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(14) }
                    setPadding(dp(16), dp(12), dp(16), dp(12))
                    setOnClickListener {
                        runCatching {
                            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                        }
                    }
                })
            }
        })

        if (usageOk) {
            val now = System.currentTimeMillis()
            val usm = getSystemService(UsageStatsManager::class.java)
            val stats = runCatching {
                usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY,
                    now - 24 * 3_600_000L, now)
            }.getOrDefault(emptyList())
                .filter { it.lastTimeUsed > 0 && it.packageName != packageName }
                .groupBy { it.packageName }
                .map { (pkg, list) ->
                    Triple(pkg,
                        list.maxOf { it.lastTimeUsed },
                        list.sumOf { it.totalTimeInForeground })
                }
                .sortedByDescending { it.third }
                .take(20)
            root.addView(card {
                if (stats.isEmpty()) {
                    addView(TextView(this@DeviceActivity).apply {
                        text = "Belum ada data pemakaian 24 jam terakhir."
                        textSize = 14f; setTextColor(muted)
                    })
                }
                val maxFg = stats.maxOfOrNull { it.third }?.coerceAtLeast(1L) ?: 1L
                for ((index, entry) in stats.withIndex()) {
                    val (pkg, last, fg) = entry
                    if (index > 0) addView(hairline())
                    val label = runCatching {
                        packageManager.getApplicationLabel(
                            packageManager.getApplicationInfo(pkg, 0)).toString()
                    }.getOrDefault(pkg)
                    val agoMin = (now - last) / 60_000
                    val ago = when {
                        agoMin < 1 -> "baru saja"
                        agoMin < 60 -> "$agoMin mnt lalu"
                        agoMin < 1440 -> "${agoMin / 60} jam lalu"
                        else -> "${agoMin / 1440} hari lalu"
                    }
                    val fgMin = fg / 60_000
                    val frac = (fg.toFloat() / maxFg).coerceIn(0.02f, 1f)
                    addView(LinearLayout(this@DeviceActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(7), 0, dp(7))
                        // ikon asli aplikasinya
                        addView(ImageView(this@DeviceActivity).apply {
                            runCatching {
                                setImageDrawable(
                                    packageManager.getApplicationIcon(pkg))
                            }.onFailure {
                                setImageResource(R.drawable.ic_apps)
                            }
                            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                                .apply { marginEnd = dp(12) }
                        })
                        addView(LinearLayout(this@DeviceActivity).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = LinearLayout.LayoutParams(0,
                                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                            addView(LinearLayout(this@DeviceActivity).apply {
                                orientation = LinearLayout.HORIZONTAL
                                gravity = Gravity.CENTER_VERTICAL
                                addView(TextView(this@DeviceActivity).apply {
                                    text = label; textSize = 15f
                                    setTextColor(onSurface)
                                    typeface = Typeface.create(
                                        "sans-serif-medium", Typeface.NORMAL)
                                    maxLines = 1
                                    ellipsize = android.text.TextUtils.TruncateAt.END
                                })
                                if (agoMin < 5) {
                                    // titik denyut: baru aktif
                                    addView(View(this@DeviceActivity).apply {
                                        background = GradientDrawable().apply {
                                            shape = GradientDrawable.OVAL
                                            setColor(Color.parseColor("#34D399"))
                                        }
                                        layoutParams = LinearLayout.LayoutParams(
                                            dp(8), dp(8)).apply {
                                            marginStart = dp(8)
                                        }
                                        animate().alpha(0.25f).setDuration(650)
                                            .withEndAction {
                                                animate().alpha(1f)
                                                    .setDuration(650).start()
                                            }.start()
                                    })
                                }
                            })
                            addView(TextView(this@DeviceActivity).apply {
                                text = "terakhir aktif $ago · di depan ${fgMin} mnt (24 jam)"
                                textSize = 12f; setTextColor(muted)
                            })
                            // bar porsi aktivitas (bukan RAM per aplikasi)
                            addView(LinearLayout(this@DeviceActivity).apply {
                                orientation = LinearLayout.HORIZONTAL
                                layoutParams = LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT, dp(5))
                                    .apply { topMargin = dp(6) }
                                background = GradientDrawable().apply {
                                    cornerRadius = dp(3).toFloat()
                                    setColor(Color.argb(30, 167, 139, 250))
                                }
                                addView(View(this@DeviceActivity).apply {
                                    background = GradientDrawable().apply {
                                        cornerRadius = dp(3).toFloat()
                                        setColor(primary)
                                    }
                                    layoutParams = LinearLayout.LayoutParams(
                                        0, LinearLayout.LayoutParams.MATCH_PARENT,
                                        frac)
                                })
                                addView(View(this@DeviceActivity).apply {
                                    layoutParams = LinearLayout.LayoutParams(
                                        0, LinearLayout.LayoutParams.MATCH_PARENT,
                                        1f - frac)
                                })
                            })
                        })
                    })
                }
            })
        }

        if (getSharedPreferences("layr", MODE_PRIVATE)
                .getBoolean("animations", true)) {
            for (i in 0 until root.childCount) {
                val child = root.getChildAt(i)
                child.alpha = 0f; child.translationY = dp(18).toFloat()
                child.animate().alpha(1f).translationY(0f)
                    .setStartDelay(i * 55L).setDuration(380)
                    .setInterpolator(android.view.animation.DecelerateInterpolator())
                    .start()
            }
        }
        setContentView(scroll)
    }

    private fun hasUsageAccess(): Boolean {
        val ops = getSystemService(AppOpsManager::class.java)
        val mode = runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(), packageName)
            } else {
                @Suppress("DEPRECATION")
                ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(), packageName)
            }
        }.getOrDefault(AppOpsManager.MODE_ERRORED)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun category(label: String, iconRes: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(22), 0, dp(8))
        addView(Icons.view(this@DeviceActivity, iconRes, 16))
        addView(TextView(this@DeviceActivity).apply {
            text = label.uppercase(Locale.ROOT)
            textSize = 11f
            letterSpacing = 0.14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(primary)
            setPadding(dp(8), 0, 0, 0)
        })
    }

    // Tanpa kotak/card pembungkus: isi langsung di background,
    // pemisah halus saja antar baris (permintaan pengguna).
    private fun card(block: LinearLayout.() -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(4), dp(2), dp(4), dp(2))
        block()
    }

    private fun hairline() = View(this).apply {
        setBackgroundColor(Color.argb(22, 255, 255, 255))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
    }

    private fun row(label: String, iconRes: Int, value: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        setPadding(0, dp(7), 0, dp(7))
        addView(Icons.tile(this@DeviceActivity, iconRes))
        addView(LinearLayout(this@DeviceActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@DeviceActivity).apply {
                text = label; textSize = 13f; setTextColor(muted)
            })
            addView(TextView(this@DeviceActivity).apply {
                text = value; textSize = 15f; setTextColor(onSurface)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
        })
    }
}

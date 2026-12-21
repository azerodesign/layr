package com.azerostudio.layr

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.PixelFormat
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Layr v1.0 — taskbar melayang. Nol dependency, Views bawaan.
 * Bubble snap tepi (ketuk buka panel, tahan lama collapse, seret pindah),
 * panel: favorit ter-pin + search + grid semua aplikasi.
 * Ketuk aplikasi = buka (launch biasa), tahan lama = pin/unpin.
 */
class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private var bubble: BubbleView? = null
    private var panel: LinearLayout? = null
    private lateinit var bubbleParams: WindowManager.LayoutParams
    private var panelOpen = false
    private var collapsed = false
    private var panelShownAt = 0L
    private var hidingPanel = false
    private var breathing: ValueAnimator? = null

    // Floating terakhir yang Layr tahu bounds-nya (buat border+toolbox).
    // Layr TIDAK bisa tahu kalau user geser/resize window manual —
    // toolbox bisa diseret user buat nyelaraskan lagi.
    private var floatPkg: String? = null
    private var floatBounds: Rect? = null
    private var floatLabel: String = ""
    private var cascadeCount = 0
    private var posPreset = 0
    private var frameView: FrameView? = null
    private var toolbox: LinearLayout? = null
    private lateinit var toolboxParams: WindowManager.LayoutParams
    private var frameParams: WindowManager.LayoutParams? = null
    private var frameAnim: ValueAnimator? = null
    private var trackRunnable: Runnable? = null
    private var closingPanel: LinearLayout? = null
    private var frameSource = "mati"   // aksesibilitas | tanpa-border | mati
    private var frameMiss = 0
    private var frameWaitStart = 0L

    /** Animasi dimatikan user (pengaturan Layr / skala animasi sistem 0). */
    private fun animOn(): Boolean {
        if (!prefs.getBoolean("animations", true)) return false
        val scale = runCatching {
            android.provider.Settings.Global.getFloat(
                contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        return scale > 0f
    }

    data class AppEntry(val label: String, val pkg: String, val icon: Bitmap)
    private var appsCache: List<AppEntry>? = null

    private val prefs get() = getSharedPreferences("layr", MODE_PRIVATE)

    // Tema: [bubble, stroke, panel, aksen]
    private val themes = listOf(
        listOf("#7C3AED", "#A78BFA", "#121022", "#A78BFA"),
        listOf("#0891B2", "#67E8F9", "#08222B", "#67E8F9"),
        listOf("#DB2777", "#F9A8D4", "#220A18", "#F9A8D4"),
        listOf("#059669", "#6EE7B7", "#06231B", "#6EE7B7"),
        listOf("#1F2937", "#9CA3AF", "#111827", "#E5E7EB")
    )
    private fun theme() = themes[prefs.getInt("theme", 0).coerceIn(0, themes.lastIndex)]
    private fun bubbleSize() = listOf(48, 56, 64)[prefs.getInt("bubbleSize", 1).coerceIn(0, 2)]

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs.edit().putBoolean("serviceOn", true).apply()
        startAsForeground()
        showBubble()
        loadAppsAsync {}   // preload: panel pertama nggak blokir UI
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW_PANEL -> { showBubble(); if (!panelOpen) showPanel() }
            ACTION_TOGGLE_PANEL -> { showBubble(); togglePanel() }
        }
        return START_STICKY
    }

    companion object {
        const val ACTION_SHOW_PANEL = "com.azerostudio.layr.SHOW_PANEL"
        const val ACTION_TOGGLE_PANEL = "com.azerostudio.layr.TOGGLE_PANEL"
        // WindowManager.WINDOWING_MODE_FREEFORM (hidden API, via refleksi)
        private const val WINDOWING_MODE_FREEFORM = 5
    }

    private fun startAsForeground() {
        val channelId = "layr"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(channelId, "Layr", NotificationManager.IMPORTANCE_LOW)
        )
        val notif = Notification.Builder(this, channelId)
            .setContentTitle("Layr aktif")
            .setContentText("Taskbar melayang jalan. Ketuk bubble buat buka.")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(
                PendingIntent.getService(
                    this, 0,
                    Intent(this, OverlayService::class.java).setAction(ACTION_TOGGLE_PANEL),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notif)
        }
    }

    private fun overlayParams(w: Int, h: Int, focusable: Boolean) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // ---------- daftar aplikasi ----------
    // ANR v1.0.1: loadApps() dulu sinkron di main thread saat panel dibuka
    // (queryIntentActivities + loadLabel + decode ikon SEMUA aplikasi).
    // Sekarang: background thread, ikon di-cache sebagai Bitmap 96px.
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile private var appsLoading = false

    private fun loadAppsAsync(onReady: (List<AppEntry>) -> Unit) {
        appsCache?.let { onReady(it); return }
        if (appsLoading) return
        appsLoading = true
        Thread {
            val list = runCatching { queryApps() }.getOrDefault(emptyList())
            appsCache = list
            appsLoading = false
            mainHandler.post { onReady(list) }
        }.start()
    }

    private fun queryApps(): List<AppEntry> {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .filter { it.activityInfo.packageName != packageName }
            .map {
                AppEntry(
                    it.loadLabel(pm).toString(),
                    it.activityInfo.packageName,
                    iconBitmap(it.loadIcon(pm))
                )
            }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    private fun iconBitmap(d: Drawable): Bitmap {
        if (d is BitmapDrawable && d.bitmap != null &&
            d.bitmap.width in 48..192) return d.bitmap
        val size = 96
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        d.setBounds(0, 0, size, size)
        d.draw(canvas)
        return bmp
    }

    private fun pinnedPkgs(): MutableList<String> =
        (prefs.getString("pinned", "") ?: "").split(",").filter { it.isNotEmpty() }.toMutableList()

    private fun savePinned(list: List<String>) =
        prefs.edit().putString("pinned", list.joinToString(",")).apply()

    private fun recentPkgs(): MutableList<String> =
        (prefs.getString("recent", "") ?: "").split(",").filter { it.isNotEmpty() }.toMutableList()

    private fun hiddenPkgs(): MutableSet<String> =
        (prefs.getString("hidden", "") ?: "").split(",").filter { it.isNotEmpty() }.toMutableSet()

    private var hiddenApiAllowed = false

    /**
     * Setara HiddenApiBypass.addHiddenApiExemptions("") yang dipakai
     * Taskbar farmerbb sebelum refleksi hidden API: minta VMRuntime
     * mengecualikan semua hidden API dari enforcement, diakses lewat
     * meta-refleksi (Class.forName / getDeclaredMethod) karena
     * dalvik.system.VMRuntime sendiri hidden. Sekali per proses.
     * Return status jujur buat diagnostik.
     */
    private fun allowHiddenApi(): String {
        if (hiddenApiAllowed) return "sudah"
        return try {
            val forName = Class::class.java.getDeclaredMethod("forName", String::class.java)
            val getDeclaredMethod = Class::class.java.getDeclaredMethod(
                "getDeclaredMethod", String::class.java, arrayOf<Class<*>>()::class.java)
            val vmRuntimeClass = forName.invoke(null, "dalvik.system.VMRuntime") as Class<*>
            val getRuntime = getDeclaredMethod.invoke(
                vmRuntimeClass, "getRuntime",
                arrayOf<Class<*>>()) as java.lang.reflect.Method
            val setExemptions = getDeclaredMethod.invoke(
                vmRuntimeClass, "setHiddenApiExemptions",
                arrayOf<Class<*>>(Array<String>::class.java)) as java.lang.reflect.Method
            val vmRuntime = getRuntime.invoke(null)
            // v1.0.3 GAGAL di HP pengguna: arrayOf(arrayOf("L")) di Kotlin
            // bertipe String[][] — Method.invoke menerimanya sebagai
            // SATU argumen String[] dari classloader yang beda, hasilnya
            // IllegalArgumentException "has type String[], got String[]".
            // Perbaikan ala HiddenApiBypass: array luar WAJIB Object[]
            // (arrayOf<Any>) dan array dalam dibuat via Array.newInstance
            // supaya tipenya persis String[] boot classloader.
            val exemptions = java.lang.reflect.Array.newInstance(String::class.java, 1)
            java.lang.reflect.Array.set(exemptions, 0, "L")
            setExemptions.invoke(vmRuntime, *arrayOf<Any>(exemptions))
            hiddenApiAllowed = true
            "ok"
        } catch (e: Exception) {
            "GAGAL ${e.javaClass.simpleName}: ${e.cause?.message ?: e.message}"
        }
    }

    private fun launchApp(pkg: String, overrideBounds: Rect? = null,
                          forceFullscreen: Boolean = false,
                          reuseWindow: Boolean = false) {
        val rec = recentPkgs().apply { remove(pkg); add(0, pkg) }.take(8)
        prefs.edit().putString("recent", rec.joinToString(",")).apply()
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent == null) {
            Toast.makeText(this, "Aplikasi tidak bisa dibuka", Toast.LENGTH_SHORT).show()
            return
        }
        // Floating window (freeform): windowing mode 5 via refleksi +
        // bounds eksplisit. setLaunchWindowingMode adalah hidden API:
        // refleksinya DIBLOKIR non-SDK restriction kalau targetSdk >= 28
        // (itu akar v1.0.1 full screen di HyperOS — gagal diam-diam).
        // Layr sengaja targetSdk 27 supaya refleksi lolos (jalur Taskbar).
        // MIUI/HyperOS freeform service bereaksi ke mode 5 ini.
        // Akar duplicate resize v1.0.8: relaunch dari toolbox ikut
        // memakai FLAG_ACTIVITY_MULTIPLE_TASK (dari pengaturan
        // "selalu window baru"), jadi tiap +/−/posisi/fullscreen
        // lahir task BARU dan window lama tetap melayang.
        // Perbaikan: aksi toolbox (reuseWindow) TIDAK PERNAH pakai
        // MULTIPLE_TASK; pakai REORDER_TO_FRONT supaya task yang
        // sama dibawa ke depan dan ActivityOptions bounds+mode
        // diterapkan ke window itu. Pengaturan alwaysNewWindow
        // hanya berlaku buat launch dari panel.
        val alwaysNew = prefs.getBoolean("alwaysNewWindow", true)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or when {
            reuseWindow -> Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            alwaysNew -> Intent.FLAG_ACTIVITY_MULTIPLE_TASK
            else -> 0
        })
        if (prefs.getBoolean("collapseOnSelect", true)) hidePanel()
        val isGame = runCatching {
            packageManager.getApplicationInfo(pkg, 0).category ==
                android.content.pm.ApplicationInfo.CATEGORY_GAME
        }.getOrDefault(false)
        if (forceFullscreen || !prefs.getBoolean("freeformEnabled", true) ||
            (isGame && prefs.getBoolean("gamesFullscreen", true))) {
            prefs.edit().putString("lastFreeformDiag",
                when {
                    forceFullscreen -> "fullscreen dari toolbox"
                    isGame -> "game -> fullscreen"
                    else -> "freeform dimatikan user"
                }).apply()
            hideFrameToolbox()
            runCatching { startActivity(intent) }
                .onFailure { Toast.makeText(this, "Gagal membuka aplikasi", Toast.LENGTH_SHORT).show() }
            if (forceFullscreen && reuseWindow) {
                // Fullscreen dari toolbox: window melayang lama tidak
                // boleh tertinggal sebagai duplikat di belakang.
                mainHandler.postDelayed({
                    val n = LayrAccessibilityService.floatingCount(pkg)
                    if (n > 0) LayrAccessibilityService.dismissWindow(pkg)
                    prefs.edit().putString("resizeDiag",
                        "fullscreen reuse: sisa floating=$n, disapu=${n > 0}").apply()
                }, 700)
            }
            return
        }
        val dm = resources.displayMetrics
        // Default Phone diperlebar+diperpendek (92% x 64%): bounds lama
        // 84% x 70% bikin WA sempit-kepanjangan (907x1607, label bawah
        // kepotong). Kunci ukuran tersimpan dibump win2_ biar ukuran
        // lama yang bandel tidak menimpa default baru.
        // v1.0.5: bounds dibatasi ke rentang yang realistis dihormati
        // HyperOS. Bounds kegedean (92%x64%+, apalagi ukuran tersimpan
        // sampai 78% tinggi) di-clamp+digeser sistem diam-diam, jadi
        // window aktual lebih kecil dari yang Layr kirim dan border
        // yang digambar di bounds kiriman jadi meleset jauh.
        // Bounds default jangan terlalu kecil: window kecil bikin
        // konten aplikasi terlihat zoom (density freeform HyperOS
        // tidak mengecil mengikuti window). Border sekarang
        // mengikuti bounds aktual aksesibilitas, jadi bounds
        // lebih besar aman, tidak ada border perkiraan meleset.
        val (wf, hf) = when (prefs.getInt("defaultWindowSize", 0)) {
            1 -> 0.92f to 0.72f
            2 -> 0.88f to 0.50f
            3 -> 0.80f to 0.52f
            else -> 0.88f to 0.62f
        }
        var w = (dm.widthPixels * wf).toInt()
        var h = (dm.heightPixels * hf).toInt()
        if (overrideBounds != null) {
            w = overrideBounds.width(); h = overrideBounds.height()
        } else if (prefs.getBoolean("saveWindowSizes", true)) {
            prefs.getString("win5_$pkg", null)?.split("x")?.let { parts ->
                parts.getOrNull(0)?.toIntOrNull()?.let {
                    w = it.coerceIn(dp(300), (dm.widthPixels * 0.92f).toInt())
                }
                parts.getOrNull(1)?.toIntOrNull()?.let {
                    h = it.coerceIn(dp(380), (dm.heightPixels * 0.72f).toInt())
                }
            }
        }
        if (prefs.getBoolean("saveWindowSizes", true)) {
            prefs.edit().putString("win5_$pkg", "${w}x$h").apply()
        }
        // Multi floating: cascade offset bertumpuk rapi, tiap launch
        // geser 26dp, muter tiap 4 window. alwaysNewWindow +
        // FLAG_ACTIVITY_MULTIPLE_TASK (di atas) bikin task terpisah.
        val cascade = if (overrideBounds == null) (cascadeCount % 4) * dp(18) else 0
        if (overrideBounds == null) cascadeCount++
        val left = (overrideBounds?.left
            ?: ((dm.widthPixels - w) / 2 + cascade))
            .coerceIn(0, (dm.widthPixels - w).coerceAtLeast(0))
        // Jangkar atas ~11% layar: di situlah HyperOS cenderung
        // menaruh freeform window; (H-h)/4 bikin border ketinggian.
        val top = (overrideBounds?.top
            ?: ((dm.heightPixels * 0.11f).toInt() + cascade))
            .coerceIn(dp(24), (dm.heightPixels - h).coerceAtLeast(dp(24)))
        // Jalur Taskbar farmerbb yang terbukti: allowReflection() dulu
        // (HiddenApiBypass.addHiddenApiExemptions) BARU refleksi
        // setLaunchWindowingMode. Tanpa bypass, hidden-API enforcement
        // Android modern menyembunyikan method-nya -> getMethod lempar
        // NoSuchMethodException (itu yang terjadi di v1.0.2, targetSdk 27
        // saja tidak cukup). Di sini bypass diimplementasikan sendiri
        // lewat meta-refleksi ke VMRuntime.setHiddenApiExemptions.
        val bypass = allowHiddenApi()
        val options = ActivityOptions.makeBasic()
        options.launchBounds = Rect(left, top, left + w, top + h)
        val attempts = mutableListOf<String>()
        var modeSet = false
        // Kandidat 1: method setLaunchWindowingMode (jalur Taskbar)
        try {
            ActivityOptions::class.java
                .getMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType)
                .invoke(options, WINDOWING_MODE_FREEFORM)
            val got = runCatching {
                ActivityOptions::class.java.getMethod("getLaunchWindowingMode")
                    .invoke(options) as Int
            }.getOrNull()
            attempts += "method ok mode=$got"
            modeSet = got == WINDOWING_MODE_FREEFORM
        } catch (e: Exception) {
            attempts += "method GAGAL ${e.javaClass.simpleName}"
        }
        // Kandidat 2: field mLaunchWindowingMode langsung
        if (!modeSet) {
            try {
                val f = ActivityOptions::class.java.getDeclaredField("mLaunchWindowingMode")
                f.isAccessible = true
                f.setInt(options, WINDOWING_MODE_FREEFORM)
                attempts += "field ok mode=${f.getInt(options)}"
                modeSet = f.getInt(options) == WINDOWING_MODE_FREEFORM
            } catch (e: Exception) {
                attempts += "field GAGAL ${e.javaClass.simpleName}"
            }
        }
        val bundle = options.toBundle()
        // Kandidat 3: kunci bundle windowingMode langsung
        if (!modeSet) {
            bundle.putInt("android.activity.windowingMode", WINDOWING_MODE_FREEFORM)
            attempts += "bundle-key diset"
        }
        val diag = "bypass=$bypass | ${attempts.joinToString(" | ")} | bounds=${w}x$h@$left,$top"
        android.util.Log.i("Layr", "freeform launch $pkg $diag")
        if (!modeSet && attempts.none { it.startsWith("bundle") }) {
            Toast.makeText(this,
                "Floating ditolak sistem, buka full screen", Toast.LENGTH_SHORT).show()
        }
        prefs.edit().putString("lastFreeformDiag", diag).apply()
        val launched = runCatching { startActivity(intent, bundle) }
            .recoverCatching { startActivity(intent) }
        launched.onFailure {
            Toast.makeText(this, "Gagal membuka aplikasi", Toast.LENGTH_SHORT).show()
        }
        if (launched.isSuccess && modeSet) {
            floatPkg = pkg
            floatBounds = Rect(left, top, left + w, top + h)
            floatLabel = runCatching {
                packageManager.getApplicationLabel(
                    packageManager.getApplicationInfo(pkg, 0)).toString()
            }.getOrDefault(pkg)
            if (prefs.getBoolean("floatToolbox", true)) {
                // Tunggu window-nya muncul dulu, baru frame+toolbox di atasnya
                mainHandler.postDelayed({ showFrameToolbox() }, 450)
            }
            if (reuseWindow) {
                // Verifikasi satu aplikasi = satu window. Kalau
                // HyperOS tetap membuat task baru meski tanpa
                // MULTIPLE_TASK, sapu window lama (dismiss yang
                // bounds-nya bukan target resize), sisakan satu.
                val target = Rect(left, top, left + w, top + h)
                mainHandler.postDelayed({
                    val before = LayrAccessibilityService.floatingCount(pkg)
                    var swept = 0
                    if (before > 1) {
                        swept = LayrAccessibilityService.dismissExtras(pkg, target)
                    }
                    mainHandler.postDelayed({
                        val after = LayrAccessibilityService.floatingCount(pkg)
                        prefs.edit().putString("resizeDiag",
                            "resize reuse: window $before -> $after, disapu=$swept")
                            .apply()
                        // Border+toolbox mengikuti window yang tersisa
                        LayrAccessibilityService.boundsFor(pkg)?.let {
                            floatBounds = Rect(it); applyFrameBounds(it)
                        }
                    }, 500)
                }, 700)
            }
        }
    }

    // ---------- border + toolbox floating ----------
    // JUJUR soal batas: Layr menggambar border di bounds terakhir yang
    // dia kirim saat launch. Kalau user geser/resize window manual,
    // Layr tidak dikasih tahu posisi barunya — border bisa meleset.
    // Makanya toolbox bisa diseret user, ada tombol ✕ buat sembunyi,
    // dan border memudar sendiri setelah beberapa detik.
    inner class FrameView : View(this@OverlayService) {
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = resources.displayMetrics.density * 1.5f
        }
        private val corner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(3).toFloat()
            strokeCap = Paint.Cap.ROUND
        }
        override fun onDraw(canvas: Canvas) {
            val accent = Color.parseColor(theme()[3])
            stroke.color = Color.argb(170, Color.red(accent), Color.green(accent), Color.blue(accent))
            corner.color = accent
            val pad = dp(3).toFloat()
            val rect = RectF(pad, pad, width - pad, height - pad)
            val r = dp(20).toFloat()
            canvas.drawRoundRect(rect, r, r, stroke)
            val len = dp(20).toFloat()
            canvas.drawArc(RectF(rect.left, rect.top, rect.left + 2 * r, rect.top + 2 * r),
                180f, 90f, false, corner)
            canvas.drawLine(rect.left, rect.top + r, rect.left, rect.top + r + len, corner)
            canvas.drawArc(RectF(rect.right - 2 * r, rect.bottom - 2 * r, rect.right, rect.bottom),
                0f, 90f, false, corner)
            canvas.drawLine(rect.right, rect.bottom - r - len, rect.right, rect.bottom - r, corner)
        }
    }

    private fun hideFrameToolbox() {
        trackRunnable?.let { mainHandler.removeCallbacks(it) }
        trackRunnable = null
        frameAnim?.cancel(); frameAnim = null
        if (LayrAccessibilityService.targetPkg == floatPkg) {
            LayrAccessibilityService.targetPkg = null
            LayrAccessibilityService.onBounds = null
        }
        frameView?.let { runCatching { wm.removeView(it) } }
        toolbox?.let { runCatching { wm.removeView(it) } }
        frameView = null; toolbox = null; frameParams = null
        frameSource = "mati"; frameMiss = 0
    }

    /**
     * Geser border+toolbox ke bounds aktual window (dari
     * AccessibilityService), di-lerp halus biar nempel mengikuti
     * saat user geser/resize window, bukan teleport.
     */
    private fun writeBorderDiag(source: String, detail: String) {
        frameSource = source
        val snap = LayrAccessibilityService.snapshot()
        prefs.edit().putString("borderDiag",
            "aksesibilitas=${if (LayrAccessibilityService.isActive()) "AKTIF" else "BELUM AKTIF"} | sumber=$source | $detail | window terlihat: $snap").apply()
    }

    /** Border HANYA dibuat dari bounds aktual aksesibilitas. */
    private fun createBorder(actual: Rect) {
        val fv = FrameView()
        val fp = overlayParams(actual.width() + dp(6), actual.height() + dp(6),
            focusable = false).apply {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            x = actual.left - dp(3); y = actual.top - dp(3)
        }
        frameParams = fp; frameView = fv
        runCatching { wm.addView(fv, fp) }
        if (animOn()) {
            fv.alpha = 0f
            fv.animate().alpha(1f).setDuration(220).start()
        }
        // bubble tetap paling atas
        bubble?.let { b -> runCatching { wm.removeView(b); wm.addView(b, bubbleParams) } }
    }

    private fun removeBorderOnly() {
        frameAnim?.cancel(); frameAnim = null
        frameView?.let { runCatching { wm.removeView(it) } }
        frameView = null; frameParams = null
    }

    private fun applyFrameBounds(actual: Rect) {
        val bar = toolbox ?: return
        if (actual.width() < dp(120) || actual.height() < dp(120)) return
        if (frameView == null) {
            createBorder(actual)
            floatBounds = Rect(actual)
            writeBorderDiag("aksesibilitas",
                "bounds aktual=${actual.width()}x${actual.height()}@${actual.left},${actual.top}")
            // toolbox nempel di bawah border yang baru lahir
            val dm0 = resources.displayMetrics
            toolboxParams.width = actual.width().coerceIn(dp(284),
                (dm0.widthPixels - dp(16)).coerceAtLeast(dp(284)))
            toolboxParams.x = (actual.left - dp(3)).coerceIn(dp(4),
                (dm0.widthPixels - toolboxParams.width - dp(4)).coerceAtLeast(dp(4)))
            val bb = actual.bottom + dp(3)
            toolboxParams.y = if (bb + dp(96) <= dm0.heightPixels) bb + dp(6)
                else (actual.top - dp(64)).coerceAtLeast(dp(4))
            runCatching { wm.updateViewLayout(bar, toolboxParams) }
            return
        }
        val fv = frameView ?: return
        val fp = frameParams ?: return
        floatBounds = Rect(actual)
        val dm = resources.displayMetrics
        val tx = actual.left - dp(3); val ty = actual.top - dp(3)
        val tw = actual.width() + dp(6); val th = actual.height() + dp(6)
        if (fp.x == tx && fp.y == ty && fp.width == tw && fp.height == th) return
        frameAnim?.cancel()
        val sx = fp.x; val sy = fp.y; val sw = fp.width; val sh = fp.height
        val stx = toolboxParams.x; val sty = toolboxParams.y
        fun toolboxTarget(frameY: Int, frameH: Int): Pair<Int, Int> {
            val bottom = frameY + frameH
            val x = tx.coerceIn(dp(4),
                (dm.widthPixels - toolboxParams.width - dp(4)).coerceAtLeast(dp(4)))
            val y = if (bottom + dp(58) <= dm.heightPixels) bottom + dp(6)
                else (frameY - dp(58)).coerceAtLeast(dp(4))
            return x to y
        }
        toolboxParams.width = actual.width().coerceIn(dp(284),
            (dm.widthPixels - dp(16)).coerceAtLeast(dp(284)))
        val (ttx, tty) = toolboxTarget(ty, th)
        if (!animOn()) {
            fp.x = tx; fp.y = ty; fp.width = tw; fp.height = th
            toolboxParams.x = ttx; toolboxParams.y = tty
            runCatching { wm.updateViewLayout(fv, fp) }
            runCatching { wm.updateViewLayout(bar, toolboxParams) }
            return
        }
        frameAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 180
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val f = it.animatedValue as Float
                fp.x = (sx + (tx - sx) * f).toInt()
                fp.y = (sy + (ty - sy) * f).toInt()
                fp.width = (sw + (tw - sw) * f).toInt()
                fp.height = (sh + (th - sh) * f).toInt()
                toolboxParams.x = (stx + (ttx - stx) * f).toInt()
                toolboxParams.y = (sty + (tty - sty) * f).toInt()
                runCatching { wm.updateViewLayout(fv, fp) }
                runCatching { wm.updateViewLayout(bar, toolboxParams) }
            }
            start()
        }
        // Border yang nempel beneran tidak perlu memudar cepat
        fv.alpha = 1f
    }

    /** Poll bounds aktual selama border tampil (aksesibilitas aktif). */
    private fun startFrameTracking(pkg: String) {
        trackRunnable?.let { mainHandler.removeCallbacks(it) }
        LayrAccessibilityService.targetPkg = pkg
        LayrAccessibilityService.onBounds = { p, r ->
            if (p == floatPkg) mainHandler.post { applyFrameBounds(r) }
        }
        frameMiss = 0
        frameWaitStart = System.currentTimeMillis()
        LayrAccessibilityService.boundsFor(pkg)?.let { applyFrameBounds(it) }
        val r = object : Runnable {
            override fun run() {
                if (toolbox == null || floatPkg != pkg) return
                val b = LayrAccessibilityService.boundsFor(pkg)
                if (b != null) {
                    frameMiss = 0
                    applyFrameBounds(b)
                } else {
                    frameMiss++
                    val waited = System.currentTimeMillis() - frameWaitStart
                    // Window target tidak ditemukan: border disembunyikan,
                    // TIDAK diganti border perkiraan. Toolbox tetap.
                    if (frameMiss >= 4) {
                        // Window target hilang: border+toolbox ikut
                        // hilang total, tidak ada kotak yatim nempel.
                        writeBorderDiag("tanpa-border",
                            "window target hilang, overlay dibersihkan")
                        hideFrameToolbox()
                        if (floatPkg == pkg) floatPkg = null
                        return
                    } else if (frameView == null && waited > 2500 && frameMiss == 10) {
                        writeBorderDiag("tanpa-border",
                            "aksesibilitas aktif tapi window target tidak ditemukan >2,5 dtk")
                    }
                }
                mainHandler.postDelayed(this, 280)
            }
        }
        trackRunnable = r
        mainHandler.postDelayed(r, 280)
    }

    /**
     * Tutup floating window aplikasi [pkg] beneran (tombol ✕),
     * bukan cuma border/toolbox. Android tidak memberi aplikasi
     * pihak ketiga API resmi buat menutup task aplikasi lain
     * (removeTask/forceStop butuh izin signature), jadi berurutan
     * dari yang paling halus, tiap tahap diverifikasi window-nya
     * benar-benar hilang lewat bounds aksesibilitas:
     * 1. ACTION_DISMISS root window (aplikasi finish sendiri)
     * 2. GLOBAL_ACTION_BACK selama window target fokus (maks 3x,
     *    seperti user menekan back sampai window tutup)
     * 3. Cadangan terakhir: HOME + killBackgroundProcesses
     *    (proses latar dibunuh sistem; task bisa tetap di recents)
     * Border+toolbox hilang duluan bersama window-nya. Window
     * floating aplikasi lain tidak disentuh (kecuali tahap HOME
     * bisa menggeser fokus). Gagal semua: toolbox dimunculkan lagi
     * + toast jujur, bukan pura-pura tertutup.
     */
    private fun closeFloating(pkg: String) {
        val label = floatLabel.ifBlank { pkg }
        hideFrameToolbox()
        val steps = mutableListOf<String>()
        fun gone() = LayrAccessibilityService.boundsFor(pkg) == null
        fun finish(ok: Boolean) {
            if (ok) {
                // Tutup bersih: proses latar SELALU dimatikan setelah
                // window hilang, bukan cuma cadangan terakhir.
                // Kartu recents adalah snapshot sistem; tidak ada API
                // resmi pihak ketiga buat menghapus task aplikasi
                // lain dari recents, dan Layr tidak menggerakkan UI
                // recents user. Jadi: window tutup + proses mati,
                // kartu recents mungkin tetap ada sampai sistem
                // membersihkannya sendiri.
                runCatching {
                    (getSystemService(ACTIVITY_SERVICE) as ActivityManager)
                        .killBackgroundProcesses(pkg)
                }
                steps += "killBackgroundProcesses (proses latar dimatikan)"
                steps += "kartu recents: snapshot sistem, tidak bisa dihapus pihak ketiga"
            }
            prefs.edit().putString("closeDiag",
                "${if (ok) "tertutup" else "GAGAL"}: ${steps.joinToString(" | ")}")
                .apply()
            if (ok) {
                if (floatPkg == pkg) floatPkg = null
                Toast.makeText(this, "$label ditutup + proses latar dimatikan",
                    Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this,
                    "$label belum bisa ditutup sistem, toolbox dimunculkan lagi",
                    Toast.LENGTH_LONG).show()
                if (floatPkg == pkg) showFrameToolbox()
            }
        }
        if (!LayrAccessibilityService.isActive()) {
            // Tanpa aksesibilitas tidak ada cara terarah + tidak bisa
            // verifikasi. Coba bunuh proses latar saja, jujur hasilnya.
            runCatching {
                (getSystemService(ACTIVITY_SERVICE) as ActivityManager)
                    .killBackgroundProcesses(pkg)
            }
            steps += "tanpa aksesibilitas: killBackgroundProcesses saja"
            prefs.edit().putString("closeDiag", steps.joinToString(" | ")).apply()
            Toast.makeText(this,
                "Aktifkan border otomatis (aksesibilitas) biar ✕ bisa menutup window $label",
                Toast.LENGTH_LONG).show()
            return
        }
        steps += "dismiss=${LayrAccessibilityService.dismissWindow(pkg)}"
        mainHandler.postDelayed({
            if (gone()) { steps += "hilang setelah dismiss"; finish(true); return@postDelayed }
            var backs = 0
            fun backStage() {
                if (gone()) { steps += "hilang setelah back x$backs"; finish(true); return }
                if (backs < 3 && LayrAccessibilityService.isFocused(pkg)) {
                    backs++
                    steps += "back#$backs=${LayrAccessibilityService.globalBack()}"
                    mainHandler.postDelayed({ backStage() }, 650)
                    return
                }
                // Cadangan terakhir
                steps += "home=${LayrAccessibilityService.globalHome()}"
                mainHandler.postDelayed({
                    runCatching {
                        (getSystemService(ACTIVITY_SERVICE) as ActivityManager)
                            .killBackgroundProcesses(pkg)
                    }
                    steps += "killBackgroundProcesses"
                    mainHandler.postDelayed({
                        if (gone()) { steps += "hilang setelah home+kill"; finish(true) }
                        else finish(false)
                    }, 700)
                }, 450)
            }
            backStage()
        }, 700)
    }

    private fun showFrameToolbox() {
        val bounds = floatBounds ?: return
        val pkg = floatPkg ?: return
        hideFrameToolbox()
        val dm = resources.displayMetrics
        val a11y = LayrAccessibilityService.isActive()

        // v1.0.7: border TIDAK PERNAH digambar dari bounds perkiraan.
        // Border hanya lahir di applyFrameBounds() dari bounds aktual
        // aksesibilitas. Tanpa aksesibilitas: toolbox kecil + chip
        // ajakan aktifkan. Tidak ada lagi border raksasa kosong.
        // Lebar toolbox mengikuti lebar window (maks selebar
        // window, min secukupnya buat tombol) — dulu tetap 350dp
        // dan jauh lebih lebar dari window-nya.
        val toolboxW = bounds.width().coerceIn(dp(284),
            (dm.widthPixels - dp(16)).coerceAtLeast(dp(284)))
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(5), dp(6), dp(5))
            minimumWidth = toolboxW
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#171233"))
                setStroke(dp(1), Color.argb(60, 167, 139, 250))
            }
            elevation = dp(12).toFloat()
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(Icons.view(this, R.drawable.ic_window, 16))
        row.addView(TextView(this).apply {
            text = floatLabel
            textSize = 11f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.parseColor("#C4B5FD"))
            setPadding(dp(4), 0, dp(4), 0)
            layoutParams = LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.WRAP_CONTENT)
        })
        fun toolBtn(iconRes: Int, desc: String, onClick: () -> Unit): ImageView =
            Icons.view(this, iconRes, 18, "#FFFFFF").apply {
                contentDescription = desc
                background = RippleDrawable(
                    ColorStateList.valueOf(Color.argb(70, 167, 139, 250)), null, null)
                // Kotak sentuh 34dp, ikon 18dp di tengah: ringkas
                // tapi tetap gampang disentuh.
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
                setPadding(dp(8), dp(8), dp(8), dp(8))
                isClickable = true
                setOnClickListener { onClick() }
            }
        fun relaunch(newBounds: Rect) {
            floatBounds = newBounds
            // Resize/posisi selalu window yang sama, tidak duplicate
            launchApp(pkg, overrideBounds = newBounds, reuseWindow = true)
        }
        row.addView(toolBtn(R.drawable.ic_fullscreen, "Fullscreen") {
            launchApp(pkg, forceFullscreen = true, reuseWindow = true)
        })
        row.addView(toolBtn(R.drawable.ic_remove, "Perkecil") {
            val b = LayrAccessibilityService.boundsFor(pkg) ?: floatBounds ?: return@toolBtn
            val nw = (b.width() * 0.90f).toInt().coerceAtLeast(dp(300))
            val nh = (b.height() * 0.90f).toInt().coerceAtLeast(dp(380))
            relaunch(Rect(b.left, b.top, b.left + nw, b.top + nh))
        })
        row.addView(toolBtn(R.drawable.ic_add, "Perbesar") {
            val b = LayrAccessibilityService.boundsFor(pkg) ?: floatBounds ?: return@toolBtn
            val nw = (b.width() * 1.11f).toInt()
                .coerceAtMost((dm.widthPixels * 0.92f).toInt())
            val nh = (b.height() * 1.11f).toInt()
                .coerceAtMost((dm.heightPixels * 0.72f).toInt())
            val nl = b.left.coerceAtMost((dm.widthPixels - nw).coerceAtLeast(0))
            val nt = b.top.coerceAtMost((dm.heightPixels - nh).coerceAtLeast(0))
            relaunch(Rect(nl, nt, nl + nw, nt + nh))
        })
        row.addView(toolBtn(R.drawable.ic_move, "Pindah posisi") {
            val b = LayrAccessibilityService.boundsFor(pkg) ?: floatBounds ?: return@toolBtn
            posPreset = (posPreset + 1) % 5
            val w = b.width(); val h = b.height()
            val (nl, nt) = when (posPreset) {
                1 -> dp(8) to dp(40)
                2 -> (dm.widthPixels - w - dp(8)) to dp(40)
                3 -> dp(8) to (dm.heightPixels - h - dp(90))
                4 -> (dm.widthPixels - w - dp(8)) to (dm.heightPixels - h - dp(90))
                else -> ((dm.widthPixels - w) / 2) to ((dm.heightPixels * 0.11f).toInt())
            }
            relaunch(Rect(nl.coerceAtLeast(0), nt.coerceAtLeast(dp(24)),
                nl.coerceAtLeast(0) + w, nt.coerceAtLeast(dp(24)) + h))
        })
        row.addView(toolBtn(R.drawable.ic_apps, "Buka panel") { showPanel() })
        row.addView(toolBtn(R.drawable.ic_collapse, "Sembunyikan toolbox") { hideFrameToolbox() })
        // ✕ = tutup floating window aplikasinya sekalian, bukan
        // cuma border/toolbox (permintaan pengguna v1.0.8).
        row.addView(toolBtn(R.drawable.ic_close, "Tutup aplikasi") { closeFloating(pkg) })
        bar.addView(row)

        if (!a11y) {
            // Chip ajakan: satu ketuk langsung ke Aksesibilitas
            val chip = TextView(this).apply {
                text = "Aktifkan border otomatis"
                Icons.compound(this@OverlayService, this, R.drawable.ic_accessibility, 15)
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#DDD6FE"))
                background = RippleDrawable(
                    ColorStateList.valueOf(Color.argb(70, 167, 139, 250)),
                    GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(Color.argb(38, 124, 58, 237))
                        setStroke(dp(1), Color.argb(70, 167, 139, 250))
                    }, null)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) }
                isClickable = true
                setOnClickListener {
                    runCatching {
                        startActivity(Intent(
                            android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure {
                        Toast.makeText(this@OverlayService,
                            "Pengaturan Aksesibilitas tidak bisa dibuka",
                            Toast.LENGTH_LONG).show()
                    }
                }
            }
            bar.addView(chip)
        }

        // Posisi awal toolbox: di bawah perkiraan window. Begitu
        // bounds aktual datang, applyFrameBounds memindahkannya
        // nempel persis di bawah border.
        toolboxParams = overlayParams(toolboxW,
            WindowManager.LayoutParams.WRAP_CONTENT, focusable = false).apply {
            flags = flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            x = (bounds.left - dp(3)).coerceIn(dp(4),
                (dm.widthPixels - toolboxW - dp(4)).coerceAtLeast(dp(4)))
            y = if (bounds.bottom + dp(110) <= dm.heightPixels) bounds.bottom + dp(6)
                else (bounds.top - dp(64)).coerceAtLeast(dp(4))
        }
        // Seret toolbox: border (kalau ada) ikut dengan offset yang sama
        var dragX = 0f; var dragY = 0f; var startTx = 0; var startTy = 0
        var startFx = 0; var startFy = 0; var dragged = false
        bar.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    dragX = e.rawX; dragY = e.rawY; dragged = false
                    startTx = toolboxParams.x; startTy = toolboxParams.y
                    startFx = frameParams?.x ?: 0; startFy = frameParams?.y ?: 0; false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - dragX).toInt(); val dy = (e.rawY - dragY).toInt()
                    if (abs(dx) > dp(10) || abs(dy) > dp(10)) {
                        dragged = true
                        toolboxParams.x = startTx + dx; toolboxParams.y = startTy + dy
                        runCatching { wm.updateViewLayout(bar, toolboxParams) }
                        val fp = frameParams
                        if (fp != null) {
                            fp.x = startFx + dx; fp.y = startFy + dy
                            frameView?.let { runCatching { wm.updateViewLayout(it, fp) } }
                        }
                        true
                    } else false
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragged
                else -> false
            }
        }
        toolbox = bar
        runCatching { wm.addView(bar, toolboxParams) }
        if (animOn()) {
            bar.alpha = 0f; bar.translationY = dp(12).toFloat()
            bar.animate().alpha(1f).translationY(0f)
                .setDuration(280).setInterpolator(DecelerateInterpolator()).start()
        }
        bubble?.let { b ->
            runCatching { wm.removeView(b); wm.addView(b, bubbleParams) }
        }
        if (a11y) {
            writeBorderDiag("tanpa-border", "menunggu bounds aktual window target")
            startFrameTracking(pkg)
        } else {
            writeBorderDiag("tanpa-border",
                "aksesibilitas belum aktif, border perkiraan tidak digambar")
        }
    }

    // ---------- bubble ----------

    inner class BubbleView : View(this@OverlayService) {
        var collapsedMode = false
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(90, 0, 0, 0) }
        private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(242, 255, 255, 255) }
        private val glyphDim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(120, 255, 255, 255) }
        private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#120C26") }
        private val hiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = Color.argb(70, 255, 255, 255)
            strokeCap = Paint.Cap.ROUND
        }
        private var cachedGradient: LinearGradient? = null
        private var cachedGradientH = 0f

        init { contentDescription = "Layr taskbar" }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val accent = Color.parseColor(theme()[0])
            val accentLight = Color.parseColor(theme()[3])
            val inset = dp(6).toFloat()          // ruang napas: bubble nggak nempel tepi
            ring.color = Color.argb(64, 255, 255, 255)
            ring.strokeWidth = resources.displayMetrics.density * 1.2f
            if (cachedGradient == null || cachedGradientH != h) {
                cachedGradientH = h
                // gradasi diagonal lebih kaya: ungu terang kiri-atas
                // ke ungu sangat gelap kanan-bawah (identitas logo)
                cachedGradient = LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(Color.parseColor("#4C2A8F"),
                        Color.parseColor("#241547"), Color.parseColor("#120C26")),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
                )
            }
            fill.shader = cachedGradient
            accentPaint.color = accent
            if (collapsedMode) {
                val rect = RectF(inset, inset, w - inset, h - inset)
                val r = rect.width() / 2f
                canvas.drawRoundRect(RectF(rect.left, rect.top + dp(2), rect.right, rect.bottom + dp(2)), r, r, shadow)
                canvas.drawRoundRect(rect, r, r, fill)
                canvas.drawRoundRect(rect, r, r, ring)
                val dotR = rect.width() * 0.16f
                for (i in -1..1) {
                    val paint = if (i == 0) accentPaint else glyphDim
                    canvas.drawCircle(w / 2f, h / 2f + i * h * 0.20f, dotR, paint)
                }
            } else {
                // Squircle (bukan lingkaran): bentuk aplikasi modern,
                // glyph = dua window bertumpuk + dock pill, persis
                // identitas logo Layr.
                val rect = RectF(inset, inset, w - inset, h - inset)
                val r = rect.width() * 0.34f
                // shadow berlapis lembut
                shadow.color = Color.argb(46, 0, 0, 0)
                canvas.drawRoundRect(RectF(rect.left, rect.top + dp(4), rect.right, rect.bottom + dp(4)), r, r, shadow)
                shadow.color = Color.argb(80, 0, 0, 0)
                canvas.drawRoundRect(RectF(rect.left, rect.top + dp(2), rect.right, rect.bottom + dp(2)), r, r, shadow)
                canvas.drawRoundRect(rect, r, r, fill)
                canvas.drawRoundRect(
                    RectF(rect.left + ring.strokeWidth / 2f, rect.top + ring.strokeWidth / 2f,
                        rect.right - ring.strokeWidth / 2f, rect.bottom - ring.strokeWidth / 2f),
                    r, r, ring)
                // highlight atas tipis biar ada dimensi
                hiPaint.strokeWidth = resources.displayMetrics.density * 1.2f
                hiPaint.color = Color.argb(90, 255, 255, 255)
                canvas.drawArc(
                    RectF(rect.left + dp(3), rect.top + dp(3), rect.right - dp(3), rect.bottom - dp(3)),
                    195f, 80f, false, hiPaint)
                // glyph window bertumpuk (proporsi logo, ~58% lebar)
                val gw = rect.width() * 0.58f
                val gx = rect.centerX() - gw / 2f
                val gy = rect.centerY() - gw * 0.52f
                val wr = gw * 0.16f
                // window belakang (offset kanan-atas, redup)
                glyphDim.color = Color.argb(110, Color.red(accentLight),
                    Color.green(accentLight), Color.blue(accentLight))
                canvas.drawRoundRect(
                    RectF(gx + gw * 0.22f, gy - gw * 0.10f,
                        gx + gw * 1.02f, gy + gw * 0.62f), wr, wr, glyphDim)
                // window utama
                accentPaint.color = accent
                canvas.drawRoundRect(
                    RectF(gx, gy, gx + gw * 0.84f, gy + gw * 0.72f), wr, wr, accentPaint)
                // titik title bar window utama
                glyph.color = Color.argb(242, 255, 255, 255)
                val dotR = gw * 0.045f
                for (i in 0..2) {
                    glyph.alpha = 242 - i * 70
                    canvas.drawCircle(gx + gw * (0.14f + i * 0.15f), gy + gw * 0.14f, dotR, glyph)
                }
                glyph.alpha = 242
                // baris isi window
                canvas.drawRoundRect(
                    RectF(gx + gw * 0.12f, gy + gw * 0.30f, gx + gw * 0.62f, gy + gw * 0.42f),
                    gw * 0.06f, gw * 0.06f, glyph)
                glyphDim.color = Color.argb(120, 255, 255, 255)
                canvas.drawRoundRect(
                    RectF(gx + gw * 0.12f, gy + gw * 0.50f, gx + gw * 0.46f, gy + gw * 0.60f),
                    gw * 0.05f, gw * 0.05f, glyphDim)
                // dock pill tumpang tindih di bawah window
                val dockW = gw * 0.92f
                val dockH = gw * 0.30f
                val dockX = rect.centerX() - dockW / 2f
                val dockY = gy + gw * 0.62f
                canvas.drawRoundRect(
                    RectF(dockX, dockY, dockX + dockW, dockY + dockH),
                    dockH / 2f, dockH / 2f, dockPaint)
                ring.color = Color.argb(150, Color.red(accentLight),
                    Color.green(accentLight), Color.blue(accentLight))
                canvas.drawRoundRect(
                    RectF(dockX, dockY, dockX + dockW, dockY + dockH),
                    dockH / 2f, dockH / 2f, ring)
                for (i in 0..2) {
                    val paint = if (i == 0) accentPaint else glyph
                    if (i > 0) glyph.alpha = 242 - (i - 1) * 110
                    canvas.drawCircle(dockX + dockW * (0.28f + i * 0.22f),
                        dockY + dockH / 2f, gw * 0.055f, paint)
                }
                glyph.alpha = 242
            }
        }
    }

    private fun showBubble() {
        if (bubble != null) return
        val b = BubbleView()
        val screenW = resources.displayMetrics.widthPixels
        val savedY = prefs.getInt("bubbleY", dp(220))
        val onRight = prefs.getBoolean("bubbleRight", false)
        val screenH = resources.displayMetrics.heightPixels
        bubbleParams = overlayParams(dp(bubbleSize() + 12), dp(bubbleSize() + 12), focusable = false).apply {
            when (prefs.getInt("position", 0)) {
                1 -> { x = dp(8); y = screenH - dp(bubbleSize() + 12) - dp(24) }
                2 -> { x = screenW - dp(bubbleSize() + 12) - dp(8); y = screenH - dp(bubbleSize() + 12) - dp(24) }
                3 -> { x = (screenW - dp(bubbleSize() + 12)) / 2; y = screenH - dp(bubbleSize() + 12) - dp(24) }
                else -> {
                    x = if (onRight) screenW - dp(bubbleSize() + 12) else 0
                    y = savedY
                }
            }
        }
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        var moved = false; var downAt = 0L
        b.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    breathing?.cancel()
                    b.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).start()
                    downX = e.rawX; downY = e.rawY
                    startX = bubbleParams.x; startY = bubbleParams.y
                    moved = false; downAt = System.currentTimeMillis(); true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - downX).toInt(); val dy = (e.rawY - downY).toInt()
                    if (abs(dx) > dp(6) || abs(dy) > dp(6)) moved = true
                    if (!collapsed) {
                        if (moved) b.animate().scaleX(1.08f).scaleY(1.08f).setDuration(120).start()
                        bubbleParams.x = startX + dx; bubbleParams.y = startY + dy
                        wm.updateViewLayout(b, bubbleParams)
                        if (panelOpen) positionPanel()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    b.animate().scaleX(1f).scaleY(1f).setDuration(220)
                        .setInterpolator(OvershootInterpolator(2.2f)).start()
                    if (e.action == MotionEvent.ACTION_CANCEL) return@setOnTouchListener true
                    val held = System.currentTimeMillis() - downAt
                    when {
                        collapsed -> setCollapsed(false)
                        !moved && held > 500 -> setCollapsed(true)
                        !moved -> togglePanel()
                        else -> snapBubble()
                    }
                    startBreathing(b)
                    true
                }
                else -> false
            }
        }
        bubble = b
        wm.addView(b, bubbleParams)
        startBreathing(b)
        if (animOn()) {
            b.scaleX = 0f; b.scaleY = 0f
            b.animate().scaleX(1f).scaleY(1f).setDuration(380)
                .setInterpolator(OvershootInterpolator(1.8f)).start()
        }
    }

    /** Napas halus bubble: scale 1.0 <-> 1.045 pelan, berhenti saat disentuh/collapse. */
    private fun startBreathing(b: BubbleView) {
        breathing?.cancel()
        if (!animOn()) return
        breathing = ValueAnimator.ofFloat(1f, 1.045f).apply {
            duration = 1800
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                if (!collapsed && bubble === b) {
                    val s = it.animatedValue as Float
                    b.scaleX = s; b.scaleY = s
                }
            }
            start()
        }
    }

    private fun snapBubble() {
        val b = bubble ?: return
        if (prefs.getInt("position", 0) != 0) {
            // posisi bawah: kembali ke anchor bawah
            val screenW2 = resources.displayMetrics.widthPixels
            val screenH2 = resources.displayMetrics.heightPixels
            bubbleParams.y = screenH2 - dp(bubbleSize() + 12) - dp(24)
            bubbleParams.x = when (prefs.getInt("position", 0)) {
                1 -> dp(8)
                2 -> screenW2 - dp(bubbleSize() + 12) - dp(8)
                else -> (screenW2 - dp(bubbleSize() + 12)) / 2
            }
            runCatching { wm.updateViewLayout(b, bubbleParams) }
            return
        }
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val onRight = bubbleParams.x + dp(28) > screenW / 2
        val targetX = if (onRight) screenW - dp(bubbleSize() + 12) else 0
        bubbleParams.y = bubbleParams.y.coerceIn(0, screenH - dp(bubbleSize() + 12))
        ValueAnimator.ofInt(bubbleParams.x, targetX).apply {
            duration = 240
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                bubbleParams.x = it.animatedValue as Int
                runCatching { wm.updateViewLayout(b, bubbleParams) }
                if (panelOpen) positionPanel()
            }
            start()
        }
        prefs.edit()
            .putBoolean("bubbleRight", onRight)
            .putInt("bubbleY", bubbleParams.y)
            .apply()
        if (panelOpen) positionPanel()
    }

    private fun setCollapsed(value: Boolean) {
        val b = bubble ?: return
        collapsed = value
        if (value) hidePanel()
        val screenW = resources.displayMetrics.widthPixels
        val onRight = bubbleParams.x + dp(28) > screenW / 2
        val targetW = if (value) dp(26) else dp(bubbleSize() + 12)
        val targetH = if (value) dp(84) else dp(bubbleSize() + 12)
        b.collapsedMode = value
        if (!animOn()) {
            bubbleParams.width = targetW; bubbleParams.height = targetH
            bubbleParams.x = if (onRight) screenW - targetW else 0
            b.invalidate()
            wm.updateViewLayout(b, bubbleParams)
            return
        }
        // Morph halus: ukuran + posisi meluncur, bukan teleport
        val startW = bubbleParams.width; val startH = bubbleParams.height
        val startX = bubbleParams.x
        val targetX = if (onRight) screenW - targetW else 0
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 300
            interpolator = OvershootInterpolator(1.2f)
            addUpdateListener {
                val t = it.animatedValue as Float
                bubbleParams.width = (startW + (targetW - startW) * t).toInt()
                bubbleParams.height = (startH + (targetH - startH) * t).toInt()
                bubbleParams.x = (startX + (targetX - startX) * t).toInt()
                b.invalidate()
                runCatching { wm.updateViewLayout(b, bubbleParams) }
            }
            start()
        }
    }

    // ---------- panel taskbar ----------
    private fun togglePanel() {
        if (panelOpen) hidePanel() else showPanel()
    }

    private fun appCell(entry: AppEntry, pinned: Boolean, onLong: () -> Unit): LinearLayout {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(6), dp(4), dp(6))
            isClickable = true
            background = RippleDrawable(
                ColorStateList.valueOf(Color.argb(60, 167, 139, 250)), null,
                GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat(); setColor(Color.WHITE)
                })
        }
        // Ikon aplikasi polos, tanpa tile/background dobel di belakangnya
        cell.addView(ImageView(this).apply {
            setImageBitmap(entry.icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        })
        cell.addView(TextView(this).apply {
            text = entry.label
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(4), dp(2), 0)
            setTextColor(if (pinned) Color.parseColor(theme()[3]) else Color.parseColor("#D9D4EC"))
        })
        cell.setOnClickListener { launchApp(entry.pkg) }
        cell.setOnLongClickListener { onLong(); true }
        return cell
    }

    private fun sectionLabel(text: String) = TextView(this).apply {
        this.text = text.uppercase(Locale("id", "ID"))
        textSize = 10.5f
        letterSpacing = 0.14f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(Color.parseColor("#7E76A3"))
        setPadding(dp(4), dp(12), 0, dp(2))
    }

    private fun showPanel() {
        // Panel dibuka: border+toolbox floating disembunyikan,
        // tidak ada kotak yatim di atas panel. Dimunculkan lagi
        // saat panel ditutup kalau window-nya masih ada.
        if (toolbox != null || frameView != null) hideFrameToolbox()
        // Panel lama yang masih animasi tutup: buang sekarang juga,
        // jangan sampai dua panel numpuk (ghost) dan animasi patah.
        // Panel sedang animasi tutup lalu dibuka lagi: balikkan
        // animasinya di panel yang sama, jangan buang+buat baru
        // (buang di tengah animasi = kedip/ghost).
        closingPanel?.let { old ->
            old.animate().cancel()
            closingPanel = null; hidingPanel = false
            panel = old; panelOpen = true
            panelShownAt = System.currentTimeMillis()
            if (animOn()) {
                old.animate().alpha(1f).translationY(0f)
                    .setDuration(180)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction { old.setLayerType(View.LAYER_TYPE_NONE, null) }
                    .start()
            } else {
                old.alpha = 1f; old.translationY = 0f
                old.setLayerType(View.LAYER_TYPE_NONE, null)
            }
            return
        }
        if (panelOpen) return
        val apps = appsCache ?: run {
            loadAppsAsync { /* panel sudah tampil; jangan rebuild (blink) */ }
            emptyList()
        }
        val screenW = resources.displayMetrics.widthPixels
        val panelW = minOf(dp(352), screenW - dp(16))

        val p = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(Color.parseColor("#100C22"))
                setStroke(dp(1), Color.argb(30, 255, 255, 255))
            }
            elevation = dp(16).toFloat()
        }

        // Header: jam besar + tanggal kecil
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(4))
        }
        header.addView(TextView(this).apply {
            text = SimpleDateFormat("HH:mm", Locale("id", "ID")).format(Date())
            textSize = 22f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
        })
        header.addView(TextView(this).apply {
            text = SimpleDateFormat("EEEE, d MMMM", Locale("id", "ID")).format(Date())
            textSize = 12f
            setTextColor(Color.parseColor("#8B84A8"))
            setPadding(dp(8), dp(6), 0, 0)
        })
        p.addView(header)
        if (apps.isEmpty()) p.addView(TextView(this).apply {
            text = "Memuat aplikasi…"; textSize = 13f
            setTextColor(Color.parseColor("#8B84A8")); setPadding(dp(4), dp(12), 0, dp(12))
        })
        p.addView(sectionLabel("Favorit"))

        // Favorit ter-pin
        val pinnedRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val pinnedScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(pinnedRow)
        }
        fun refreshPinned() {
            pinnedRow.removeAllViews()
            val pins = pinnedPkgs()
            if (pins.isEmpty()) {
                pinnedRow.addView(TextView(this@OverlayService).apply {
                    text = "Tahan lama aplikasi buat pin favorit"
                    textSize = 12f
                    setTextColor(Color.parseColor("#8B84A8"))
                    setPadding(0, dp(8), 0, dp(8))
                })
            } else {
                for (pkg in pins) {
                    val entry = apps.firstOrNull { it.pkg == pkg } ?: continue
                    pinnedRow.addView(appCell(entry, pinned = true) {
                        savePinned(pinnedPkgs().apply { remove(pkg) })
                        refreshPinned()
                        Toast.makeText(this@OverlayService, "Pin dilepas: ${entry.label}", Toast.LENGTH_SHORT).show()
                    })
                }
            }
        }
        refreshPinned()
        p.addView(pinnedScroll)

        // Recent tray: aplikasi terakhir dibuka lewat Layr
        val recentRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val recents = if (prefs.getBoolean("showRecent", true)) recentPkgs().take(prefs.getInt("recentMax", 8)).mapNotNull { pkg -> apps.firstOrNull { it.pkg == pkg } } else emptyList()
        if (recents.isNotEmpty()) {
            p.addView(sectionLabel("Terakhir dibuka"))
            for (entry in recents) recentRow.addView(appCell(entry, pinned = false) {})
            p.addView(HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false; addView(recentRow)
            })
        }

        // Search
        val search = EditText(this).apply {
            hint = "Cari aplikasi…"
            Icons.compound(this@OverlayService, this, R.drawable.ic_search, 18, "#8B84A8")
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#8B84A8"))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.argb(14, 255, 255, 255))
                setStroke(dp(1), Color.argb(22, 255, 255, 255))
            }
            setPadding(dp(16), dp(10), dp(16), dp(10))
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12); bottomMargin = dp(4) }
        }
        if (prefs.getBoolean("showSearch", true)) p.addView(search)

        val pinnedSetCache = pinnedPkgs().toMutableSet()
        // Grid semua aplikasi
        var shown = apps.filter { !hiddenPkgs().contains(it.pkg) }
        p.addView(sectionLabel("Semua aplikasi"))
        val grid = GridView(this).apply {
            numColumns = if (prefs.getBoolean("layoutGrid", true)) 4 else 1
            isFastScrollEnabled = prefs.getBoolean("fastScrollbar", false)
            verticalSpacing = dp(4)
            horizontalSpacing = dp(4)
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(300)
            )
        }
        grid.adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(pos: Int) = shown[pos]
            override fun getItemId(pos: Int) = pos.toLong()
            override fun getView(pos: Int, convertView: View?, parent: ViewGroup?): View {
                val entry = shown[pos]
                val cell = appCell(entry, pinned = pinnedSetCache.contains(entry.pkg)) {
                    val pins = pinnedPkgs()
                    // tahan lama kedua kali berturut-turut setelah pin = sembunyikan
                    if (pins.contains(entry.pkg) && prefs.getString("lastLong", "") == entry.pkg) {
                        val hid = hiddenPkgs().apply { add(entry.pkg) }
                        prefs.edit().putString("hidden", hid.joinToString(",")).putString("lastLong", "").apply()
                        shown = shown.filter { it.pkg != entry.pkg }
                        notifyDataSetChanged()
                        Toast.makeText(this@OverlayService, "Disembunyikan: ${entry.label} (reset di layar utama)", Toast.LENGTH_SHORT).show()
                        return@appCell
                    }
                    prefs.edit().putString("lastLong", entry.pkg).apply()
                    if (pins.contains(entry.pkg)) {
                        pins.remove(entry.pkg)
                        Toast.makeText(this@OverlayService, "Pin dilepas: ${entry.label}", Toast.LENGTH_SHORT).show()
                    } else {
                        pins.add(entry.pkg)
                        Toast.makeText(this@OverlayService, "Di-pin: ${entry.label}", Toast.LENGTH_SHORT).show()
                    }
                    savePinned(pins)
                    pinnedSetCache.clear(); pinnedSetCache.addAll(pins)
                    refreshPinned()
                    notifyDataSetChanged()
                }
                return cell
            }
        }
        p.addView(grid)

        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim()?.lowercase() ?: ""
                val visible = apps.filter { !hiddenPkgs().contains(it.pkg) }
                shown = if (q.isEmpty()) visible else visible.filter { it.label.lowercase().contains(q) }
                (grid.adapter as BaseAdapter).notifyDataSetChanged()
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })

        // Footer: pill custom
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        fun pill(label: String, iconRes: Int, danger: Boolean = false,
                 onClick: () -> Unit): LinearLayout =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = RippleDrawable(
                    ColorStateList.valueOf(Color.argb(60, 167, 139, 250)),
                    GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(Color.argb(14, 255, 255, 255))
                        setStroke(dp(1), Color.argb(20, 255, 255, 255))
                    },
                    GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat(); setColor(Color.WHITE)
                    })
                setPadding(0, dp(8), 0, dp(7))
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = dp(8) }
                isClickable = true
                contentDescription = label
                addView(Icons.view(this@OverlayService, iconRes, 20,
                    if (danger) "#FCA5A5" else "#A78BFA"))
                addView(TextView(this@OverlayService).apply {
                    text = label
                    textSize = 10f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(3), 0, 0)
                    setTextColor(if (danger) Color.parseColor("#FCA5A5")
                        else Color.parseColor("#C4B5FD"))
                })
                // Tanpa animasi scale tekan: ripple saja. Scale pill +
                // animasi tutup panel bertabrakan = kedip (blink glitch).
                setOnClickListener { onClick() }
            }
        footer.addView(pill("Tutup", R.drawable.ic_close) { hidePanel() })
        footer.addView(pill("Tema", R.drawable.ic_palette) {
            prefs.edit().putInt("theme", (prefs.getInt("theme", 0) + 1) % themes.size).apply()
            hidePanelInstant(); bubble?.let { wm.removeView(it) }; bubble = null; showBubble(); showPanel()
        })
        footer.addView(pill("Ukuran", R.drawable.ic_bubble) {
            prefs.edit().putInt("bubbleSize", (prefs.getInt("bubbleSize", 1) + 1) % 3).apply()
            hidePanelInstant(); bubble?.let { wm.removeView(it) }; bubble = null; showBubble()
            Toast.makeText(this@OverlayService, "Ukuran bubble: ${bubbleSize()}dp", Toast.LENGTH_SHORT).show()
        })
        if (prefs.getBoolean("altCollapse", false)) {
            footer.addView(pill("Sembunyi", R.drawable.ic_collapse) { setCollapsed(true) })
        }
        footer.addView(pill("Spek", R.drawable.ic_phone) {
            hidePanelInstant()
            startActivity(Intent(this@OverlayService, DeviceActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        footer.addView(pill("Dashboard", R.drawable.ic_dashboard) {
            hidePanelInstant()
            startActivity(Intent(this@OverlayService, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        footer.addView(pill("Atur", R.drawable.ic_settings) {
            hidePanelInstant()
            startActivity(Intent(this@OverlayService, SettingsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        footer.addView(pill("Matikan", R.drawable.ic_power, danger = true) { stopSelf() }
            .apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = 0 })
        p.addView(footer)

        panel = p
        panelOpen = true
        panelShownAt = System.currentTimeMillis()
        // Anti-blink: posisi dan alpha awal diset SEBELUM addView.
        // Dulu panel ditambah di (0,0) alpha penuh, baru dipindah
        // dan di-alpha-kan: frame pertama itu kedip/ghost-nya.
        val fromBelow0 = bubbleParams.y >= resources.displayMetrics.heightPixels / 2
        val pp = overlayParams(panelW, WindowManager.LayoutParams.WRAP_CONTENT, focusable = true)
        pp.x = bubbleParams.x.coerceIn(dp(8),
            resources.displayMetrics.widthPixels - panelW - dp(8))
        pp.y = if (!fromBelow0) bubbleParams.y + dp(64)
               else (bubbleParams.y - dp(520)).coerceAtLeast(dp(8))
        if (animOn()) {
            p.alpha = 0f
            p.translationY = if (fromBelow0) dp(10).toFloat() else -dp(10).toFloat()
        }
        wm.addView(p, pp)
        if (prefs.getBoolean("collapseKeyboard", true)) {
            var lastVisibleH = 0
            p.viewTreeObserver.addOnGlobalLayoutListener {
                val rect = Rect()
                p.getWindowVisibleDisplayFrame(rect)
                val visibleH = rect.height()
                if (lastVisibleH > 0 && visibleH < lastVisibleH - dp(160) && panelOpen) {
                    hidePanel()
                }
                if (visibleH > 0) lastVisibleH = visibleH
            }
        }
        if (animOn()) {
            // Animasi aman overlay: hanya alpha + geser kecil di
            // view yang sudah terpasang. Tanpa scale/pivot/elevation
            // redraw yang rawan kedip di HyperOS.
            p.animate().alpha(1f).translationY(0f)
                .setDuration(180)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    private fun positionPanel() {
        val p = panel ?: return
        val params = p.layoutParams as WindowManager.LayoutParams
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        params.x = bubbleParams.x.coerceIn(dp(8), screenW - params.width - dp(8))
        // Panel di bawah bubble; kalau bubble di paruh bawah, panel di atasnya.
        params.y = if (bubbleParams.y < screenH / 2) bubbleParams.y + dp(64)
                   else (bubbleParams.y - dp(520)).coerceAtLeast(dp(8))
        wm.updateViewLayout(p, params)
    }

    /** Tutup panel seketika tanpa animasi (ganti tema/ukuran, buka activity). */
    private fun hidePanelInstant() {
        val p = panel ?: closingPanel
        panel = null; closingPanel = null
        panelOpen = false; hidingPanel = false
        p?.let {
            it.animate().cancel()
            runCatching { wm.removeView(it) }
        }
    }

    private fun hidePanel() {
        if (hidingPanel) return
        val p = panel ?: run { panelOpen = false; return }
        panel = null
        panelOpen = false
        // Batalkan animasi anak (stagger grid dll) SELALU, bukan cuma
        // saat animasi mati. Dulu cancelChildren hanya dipanggil di
        // jalur !animOn, jadi stagger anak melawan animasi tutup
        // panel dan hasilnya kedip (blink glitch tombol Tutup).
        fun cancelChildren(v: View) {
            v.animate().cancel()
            if (v is ViewGroup) for (i in 0 until v.childCount) cancelChildren(v.getChildAt(i))
        }
        cancelChildren(p)
        if (!animOn()) {
            runCatching { wm.removeView(p) }
            return
        }
        val fromBelow = bubbleParams.y >= resources.displayMetrics.heightPixels / 2
        closingPanel = p
        hidingPanel = true
        // Tutup aman: alpha + geser kecil saja, tanpa ganti layer
        // type / scale / pivot (itu yang bikin blink di HyperOS).
        p.animate().alpha(0f)
            .translationY(if (fromBelow) dp(8).toFloat() else -dp(8).toFloat())
            .setDuration(160)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                if (closingPanel === p) closingPanel = null
                hidingPanel = false
                runCatching { wm.removeView(p) }
                if (floatPkg != null && prefs.getBoolean("floatToolbox", true)) {
                    mainHandler.postDelayed({ showFrameToolbox() }, 200)
                }
            }.start()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!prefs.getBoolean("anchorRotation", true)) return
        val b = bubble ?: return
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        if (prefs.getInt("position", 0) != 0) {
            snapBubble()
        } else {
            val onRight = prefs.getBoolean("bubbleRight", false)
            bubbleParams.x = if (onRight) screenW - dp(bubbleSize() + 12) else 0
            bubbleParams.y = bubbleParams.y.coerceIn(0, screenH - dp(bubbleSize() + 12))
            runCatching { wm.updateViewLayout(b, bubbleParams) }
        }
        if (panelOpen) positionPanel()
    }

    override fun onDestroy() {
        prefs.edit().putBoolean("serviceOn", false).apply()
        breathing?.cancel()
        hideFrameToolbox()
        hidePanel()
        bubble?.let { runCatching { wm.removeView(it) } }
        bubble = null
        super.onDestroy()
    }
}

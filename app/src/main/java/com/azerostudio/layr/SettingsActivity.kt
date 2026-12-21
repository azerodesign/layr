package com.azerostudio.layr

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * Pengaturan Layr — Material Design, tema gelap + primary ungu.
 * Kategori mengikuti struktur Taskbar: General, Appearance, Recent apps,
 * Freeform mode, Desktop mode, Advanced, About. Semua toggle berperilaku
 * nyata (dibaca OverlayService), bukan pajangan.
 */
class SettingsActivity : Activity() {
    private val prefs get() = getSharedPreferences("layr", MODE_PRIVATE)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private val bg = Color.parseColor("#0E0A1F")
    private val surface = Color.parseColor("#171233")
    private val primary = Color.parseColor("#A78BFA")
    private val onSurface = Color.parseColor("#E9E5FF")
    private val muted = Color.parseColor("#8B84A8")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this).apply { setBackgroundColor(bg) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(40))
        }
        scroll.addView(root)
        root.addView(TextView(this).apply {
            text = "Pengaturan Layr"
            textSize = 26f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
        })
        root.addView(TextView(this).apply {
            text = "Taskbar melayang · Material Design"
            textSize = 13f; setTextColor(muted); setPadding(0, dp(4), 0, dp(8))
        })

        // ---------- General ----------
        root.addView(category("General settings", R.drawable.ic_settings))
        root.addView(card {
            addView(cycleRow("Layout menu aplikasi", "Grid atau daftar",
                listOf("Grid", "List"), if (prefs.getBoolean("layoutGrid", true)) 0 else 1) {
                prefs.edit().putBoolean("layoutGrid", it == 0).apply()
            })
            addView(divider())
            addView(cycleRow("Posisi taskbar", "Letak bubble di layar",
                listOf("Tepi layar", "Bawah kiri", "Bawah kanan", "Bawah tengah"),
                prefs.getInt("position", 0)) {
                prefs.edit().putInt("position", it).apply(); restartBubbleHint()
            })
            addView(divider())
            addView(switchRow("Search bar di panel", "Tampilkan kolom cari aplikasi",
                "showSearch", true))
            addView(divider())
            addView(switchRow("Scrollbar cepat", "Geser cepat daftar aplikasi",
                "fastScrollbar", false))
            addView(divider())
            addView(switchRow("Collapse saat memilih aplikasi",
                "Panel menutup setelah aplikasi dibuka", "collapseOnSelect", true))
            addView(divider())
            addView(switchRow("Collapse saat keyboard muncul",
                "Panel menutup otomatis saat keyboard tampil", "collapseKeyboard", true))
            addView(divider())
            addView(switchRow("Tombol collapse alternatif",
                "Tampilkan tombol Sembunyi di panel (selain tahan bubble)",
                "altCollapse", false))
            addView(divider())
            addView(switchRow("Anchor saat rotasi",
                "Bubble mempertahankan posisi relatif setelah layar berputar",
                "anchorRotation", true))
            addView(divider())
            addView(switchRow("Launch on boot",
                "Nyalakan taskbar otomatis setelah HP restart", "launchOnBoot", false))
            addView(divider())
            addView(actionRow("Aplikasi tersembunyi & favorit",
                "Tahan lama aplikasi di panel: pin favorit, tahan lagi untuk sembunyikan. Ketuk untuk tampilkan semua lagi.") {
                prefs.edit().remove("hidden").apply()
                Toast.makeText(this@SettingsActivity,
                    "Semua aplikasi ditampilkan lagi", Toast.LENGTH_SHORT).show()
            })
            addView(divider())
            addView(actionRow("Pengaturan notifikasi sistem",
                "Notifikasi \"Layr aktif\" dari Android") {
                runCatching {
                    startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                }
            })
        })

        // ---------- Appearance ----------
        root.addView(category("Appearance", R.drawable.ic_palette))
        root.addView(card {
            addView(cycleRow("Tema warna", "Warna aksen bubble & panel",
                listOf("Ungu", "Cyan", "Pink", "Hijau", "Abu"),
                prefs.getInt("theme", 0)) {
                prefs.edit().putInt("theme", it).apply(); restartBubbleHint()
            })
            addView(divider())
            addView(switchRow("Animasi", "Transisi panel, bubble, dan daftar aplikasi",
                "animations", true))
            addView(divider())
            addView(cycleRow("Ukuran bubble", "Diameter bubble taskbar",
                listOf("Kecil 48dp", "Sedang 56dp", "Besar 64dp"),
                prefs.getInt("bubbleSize", 1)) {
                prefs.edit().putInt("bubbleSize", it).apply(); restartBubbleHint()
            })
        })

        // ---------- Recent apps ----------
        root.addView(category("Recent apps", R.drawable.ic_history))
        root.addView(card {
            addView(switchRow("Tampilkan aplikasi terakhir",
                "Baris \"Terakhir dibuka\" di panel", "showRecent", true))
            addView(divider())
            addView(cycleRow("Jumlah recent", "Maksimal aplikasi terakhir ditampilkan",
                listOf("4", "8"), if (prefs.getInt("recentMax", 8) == 4) 0 else 1) {
                prefs.edit().putInt("recentMax", if (it == 0) 4 else 8).apply()
            })
        })

        // ---------- Freeform mode ----------
        root.addView(category("Freeform mode", R.drawable.ic_window))
        root.addView(card {
            addView(switchRow("Freeform window support",
                "Eksperimental: buka aplikasi sebagai floating window",
                "freeformEnabled", true))
            addView(divider())
            addView(switchRow("Border & toolbox floating",
                "Bingkai ungu + tombol atur di bawah window floating (bisa diseret, ✕ buat sembunyi)",
                "floatToolbox", true))
            addView(divider())
            addView(actionRow("Border otomatis (aksesibilitas)",
                if (LayrAccessibilityService.isActive())
                    "AKTIF — border mengikuti posisi+ukuran window asli, termasuk saat digeser. Ketuk buat buka pengaturan Aksesibilitas."
                else
                    "BELUM AKTIF — tanpa ini border tidak digambar sama sekali (toolbox tetap ada + chip ajakan). Aktifkan 'Layr — border floating otomatis' di Aksesibilitas. Layr hanya membaca posisi+ukuran window, TIDAK membaca isi layar/teks/ketikan. Ketuk buat buka.") {
                runCatching {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }.onFailure {
                    Toast.makeText(this@SettingsActivity,
                        "Pengaturan Aksesibilitas tidak bisa dibuka", Toast.LENGTH_LONG).show()
                }
            })
            addView(divider())
            addView(switchRow("Simpan ukuran window per aplikasi",
                "Ukuran terakhir dipakai lagi saat aplikasi dibuka",
                "saveWindowSizes", true))
            addView(divider())
            addView(switchRow("Selalu buka di window baru",
                "Jangan pakai ulang task aplikasi yang sudah jalan",
                "alwaysNewWindow", true))
            addView(divider())
            addView(switchRow("Game dibuka fullscreen",
                "Aplikasi kategori game tidak di-floating",
                "gamesFullscreen", true))
            addView(divider())
            addView(cycleRow("Ukuran window default", "Ukuran awal floating window",
                listOf("Phone (88% × 62%)", "Besar (92% × 72%)",
                    "Setengah layar (88% × 50%)", "Kecil (64% × 42%)"),
                prefs.getInt("defaultWindowSize", 0)) {
                prefs.edit().putInt("defaultWindowSize", it).apply()
            })
            addView(divider())
            addView(actionRow("Panduan: aktifkan floating window HyperOS",
                "Kalau aplikasi tetap full screen: Pengaturan → Pengaturan tambahan → Jendela melayang, pastikan aktif. " +
                "Di Opsi Pengembang, aktifkan juga \"Enable freeform windows\" dan \"Force activities to be resizable\" kalau ada. Ketuk untuk buka Opsi Pengembang.") {
                runCatching {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                }.onFailure {
                    Toast.makeText(this@SettingsActivity,
                        "Opsi Pengembang belum aktif di HP ini", Toast.LENGTH_LONG).show()
                }
            })
        })

        // ---------- Desktop mode ----------
        root.addView(category("Desktop mode", R.drawable.ic_desktop))
        root.addView(card {
            addView(infoRow("Belum didukung",
                "Desktop mode (monitor eksternal / mode desktop penuh) butuh dukungan sistem yang tidak dibuka HyperOS untuk aplikasi pihak ketiga tanpa root/LSPosed. Layr fokus ke floating window di layar HP."))
        })

        // ---------- Advanced ----------
        root.addView(category("Advanced features", R.drawable.ic_cpu))
        root.addView(card {
            val diag = prefs.getString("lastFreeformDiag", null) ?: "belum ada launch"
            val feature = packageManager.hasSystemFeature(
                "android.software.freeform_window_management")
            addView(infoRow("Diagnostik freeform",
                "Fitur freeform sistem: ${if (feature) "dilaporkan ada" else "tidak dilaporkan"}\nLaunch terakhir: $diag"))
            addView(divider())
            val bdiag = prefs.getString("borderDiag", null) ?: "belum ada floating"
            addView(infoRow("Diagnostik border",
                "Aksesibilitas: ${if (LayrAccessibilityService.isActive()) "AKTIF" else "BELUM AKTIF"}\n$bdiag"))
            addView(divider())
            val cdiag = prefs.getString("closeDiag", null) ?: "belum pernah tutup dari toolbox"
            addView(infoRow("Diagnostik tutup window",
                "Tombol ✕ toolbox menutup floating window + mematikan proses latar aplikasinya. Kartu recents adalah snapshot sistem dan tidak bisa dihapus aplikasi pihak ketiga, jadi mungkin tetap terlihat walau prosesnya sudah mati. Tutup terakhir: $cdiag"))
            addView(divider())
            val rdiag = prefs.getString("resizeDiag", null) ?: "belum pernah resize dari toolbox"
            addView(infoRow("Diagnostik resize window",
                "Tombol +/−/posisi/fullscreen toolbox memakai window yang sama, tidak duplicate. Resize terakhir: $rdiag"))
            addView(divider())
            addView(actionRow("Pengaturan baterai & autostart",
                "Biar taskbar tidak dibunuh battery saver HyperOS") {
                runCatching {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:$packageName")))
                }
            })
        })

        // ---------- About ----------
        root.addView(category("About", R.drawable.ic_info))
        root.addView(card {
            addView(infoRow("Layr v1.0.9",
                "Taskbar melayang ringan oleh AzeroStudio. Bubble: ketuk buka panel, seret pindah, tahan sembunyi."))
            addView(divider())
            val updateStatus = infoRow("Update aplikasi",
                "Versi terpasang: v${Updater.currentVersion(this@SettingsActivity)}. " +
                "Sumber: GitHub Releases azerodesign/layr.")
            addView(updateStatus)
            addView(divider())
            addView(actionRow("Cek update",
                "Lihat versi terbaru, download + install dari sini") {
                Toast.makeText(this@SettingsActivity, "Mengecek update…", Toast.LENGTH_SHORT).show()
                Updater.check { release, error ->
                    runOnUiThread {
                        when {
                            error != null -> Toast.makeText(this@SettingsActivity, error,
                                Toast.LENGTH_LONG).show()
                            release == null -> Toast.makeText(this@SettingsActivity,
                                "Tidak ada info update", Toast.LENGTH_LONG).show()
                            !Updater.isNewer(release.version,
                                Updater.currentVersion(this@SettingsActivity)) ->
                                Toast.makeText(this@SettingsActivity,
                                    "Sudah versi terbaru (${release.version})",
                                    Toast.LENGTH_LONG).show()
                            else -> {
                                val notes = release.notes.take(400)
                                Toast.makeText(this@SettingsActivity,
                                    "Update ${release.version} tersedia. " +
                                    "Download dimulai…\n$notes",
                                    Toast.LENGTH_LONG).show()
                                Updater.download(this@SettingsActivity, release.apkUrl,
                                    onProgress = { pct ->
                                        if (pct % 25 == 0) runOnUiThread {
                                            Toast.makeText(this@SettingsActivity,
                                                "Download update $pct%",
                                                Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onDone = { file, err ->
                                        runOnUiThread {
                                            when {
                                                err != null -> Toast.makeText(this@SettingsActivity, err,
                                                    Toast.LENGTH_LONG).show()
                                                file != null -> {
                                                    val msg = Updater.install(this@SettingsActivity, file)
                                                    if (msg != null) Toast.makeText(this@SettingsActivity,
                                                        msg, Toast.LENGTH_LONG).show()
                                                }
                                            }
                                        }
                                    })
                            }
                        }
                    }
                }
            })
        })

        setContentView(scroll)
        // Stagger masuk: kategori+card meluncur naik bergantian
        if (prefs.getBoolean("animations", true)) {
            for (i in 0 until root.childCount) {
                val child = root.getChildAt(i)
                child.alpha = 0f
                child.translationY = dp(22).toFloat()
                child.animate().alpha(1f).translationY(0f)
                    .setStartDelay(i * 45L).setDuration(380)
                    .setInterpolator(android.view.animation.DecelerateInterpolator())
                    .start()
            }
        }
    }

    private fun restartBubbleHint() {
        Toast.makeText(this,
            "Terapkan: matikan lalu nyalakan lagi taskbar dari panel",
            Toast.LENGTH_SHORT).show()
    }

    private fun category(title: String, iconRes: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(24), 0, dp(8))
        addView(Icons.view(this@SettingsActivity, iconRes, 16, "#A78BFA"))
        addView(TextView(this@SettingsActivity).apply {
            text = title.uppercase()
            textSize = 11f
            letterSpacing = 0.14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(primary)
            setPadding(dp(8), 0, 0, 0)
        })
    }

    private fun card(build: LinearLayout.() -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(surface)
            setStroke(dp(1), Color.argb(20, 255, 255, 255))
        }
        elevation = dp(2).toFloat()
        setPadding(dp(16), dp(8), dp(16), dp(8))
        build()
    }

    private fun divider() = View(this).apply {
        setBackgroundColor(Color.argb(16, 255, 255, 255))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
    }

    private fun ripple(): RippleDrawable {
        val tv = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
        return RippleDrawable(
            ColorStateList.valueOf(Color.argb(40, 167, 139, 250)), null, null)
    }

    private fun iconFor(title: String): Int = when {
        title.contains("Layout") -> R.drawable.ic_apps
        title.contains("Posisi") -> R.drawable.ic_move
        title.contains("Search") -> R.drawable.ic_search
        title.contains("Scrollbar") -> R.drawable.ic_collapse
        title.contains("keyboard") -> R.drawable.ic_keyboard
        title.contains("Collapse") -> R.drawable.ic_collapse
        title.contains("Anchor") -> R.drawable.ic_rotate
        title.contains("boot") -> R.drawable.ic_boot
        title.contains("tersembunyi") -> R.drawable.ic_eye
        title.contains("notifikasi") -> R.drawable.ic_notif
        title.contains("Tema") -> R.drawable.ic_palette
        title.contains("Animasi") -> R.drawable.ic_star
        title.contains("bubble") -> R.drawable.ic_bubble
        title.contains("terakhir") || title.contains("recent") -> R.drawable.ic_history
        title.contains("Border") -> R.drawable.ic_window
        title.contains("aksesibilitas") -> R.drawable.ic_accessibility
        title.contains("Simpan ukuran") -> R.drawable.ic_save
        title.contains("window baru") -> R.drawable.ic_add
        title.contains("Game") -> R.drawable.ic_game
        title.contains("Ukuran window") -> R.drawable.ic_fullscreen
        title.contains("Panduan") -> R.drawable.ic_info
        title.contains("baterai") -> R.drawable.ic_battery
        title.contains("Diagnostik") -> R.drawable.ic_cpu
        title.contains("Freeform") -> R.drawable.ic_window
        title.contains("Layr v") -> R.drawable.ic_layers
        else -> R.drawable.ic_settings
    }

    private fun rowTexts(title: String, subtitle: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        addView(Icons.tile(this@SettingsActivity, iconFor(title)))
        addView(LinearLayout(this@SettingsActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@SettingsActivity).apply {
                text = title; textSize = 15f; setTextColor(onSurface)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            addView(TextView(this@SettingsActivity).apply {
                text = subtitle; textSize = 12.5f; setTextColor(muted)
                setPadding(0, dp(2), dp(12), 0)
            })
        })
    }

    private fun switchRow(title: String, subtitle: String, key: String, def: Boolean): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(12))
            background = ripple()
        }
        row.addView(rowTexts(title, subtitle))
        val sw = Switch(this).apply {
            isChecked = prefs.getBoolean(key, def)
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(primary, Color.parseColor("#6B6488")))
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(Color.argb(120, 124, 58, 237), Color.argb(60, 255, 255, 255)))
            setOnCheckedChangeListener { _, v ->
                prefs.edit().putBoolean(key, v).apply()
            }
        }
        row.addView(sw)
        row.setOnClickListener { sw.isChecked = !sw.isChecked }
        return row
    }

    private fun cycleRow(title: String, subtitle: String, options: List<String>,
                         initial: Int, onPick: (Int) -> Unit): View {
        var idx = initial.coerceIn(0, options.lastIndex)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(12))
            background = ripple()
            isClickable = true
        }
        row.addView(rowTexts(title, subtitle))
        val value = TextView(this).apply {
            text = options[idx]; textSize = 13f; setTextColor(primary)
            gravity = Gravity.END
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        row.addView(value)
        row.setOnClickListener {
            idx = (idx + 1) % options.size
            if (prefs.getBoolean("animations", true)) {
                value.animate().alpha(0f).translationY(-dp(6).toFloat())
                    .setDuration(110).withEndAction {
                        value.text = options[idx]
                        value.translationY = dp(6).toFloat()
                        value.animate().alpha(1f).translationY(0f)
                            .setDuration(180).start()
                    }.start()
            } else {
                value.text = options[idx]
            }
            onPick(idx)
        }
        return row
    }

    private fun actionRow(title: String, subtitle: String, onClick: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(12))
            background = ripple()
            isClickable = true
            setOnClickListener { onClick() }
        }
        row.addView(rowTexts(title, subtitle))
        row.addView(TextView(this).apply {
            text = "›"; textSize = 20f; setTextColor(muted)
        })
        return row
    }

    private fun infoRow(title: String, body: String): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(12))
        }
        col.addView(Icons.tile(this, iconFor(title)))
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(texts)
        texts.addView(TextView(this).apply {
            text = title; textSize = 15f; setTextColor(onSurface)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        texts.addView(TextView(this).apply {
            text = body; textSize = 12.5f; setTextColor(muted)
            setPadding(0, dp(4), 0, 0)
        })
        return col
    }
}

package com.azerostudio.layr

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

/**
 * Dashboard Layr: status taskbar/floating, akses cepat, logo.
 * v1.0.9: ketuk ikon Layr SELALU membuka dashboard ini (dulu saat
 * taskbar jalan ikon langsung membuka panel, dashboard tidak
 * pernah terlihat — pengguna sampai bilang dashboard tidak dibuat).
 * Panel dibuka dari tombol utama di dashboard / bubble / pill
 * "Dashboard" di footer panel buat balik ke sini.
 */
class MainActivity : Activity() {
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val prefs get() = getSharedPreferences("layr", MODE_PRIVATE)
    private var statusCard: LinearLayout? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Dashboard selalu tampil, taskbar jalan atau mati.
        build()
    }

    override fun onResume() {
        super.onResume()
        statusCard?.let { fillStatus(it) }
    }

    private fun build() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0E0A1F"))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(32), dp(20), dp(40))
        }
        scroll.addView(root)

        // ---------- header: logo + nama + versi ----------
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(ImageView(this).apply {
            setImageDrawable(packageManager.getApplicationIcon(packageName))
            layoutParams = LinearLayout.LayoutParams(dp(76), dp(76))
        })
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, 0, 0)
        }
        titles.addView(TextView(this).apply {
            text = "Layr"
            textSize = 34f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
        })
        titles.addView(TextView(this).apply {
            text = "Taskbar melayang · v1.0.9"
            textSize = 13f
            setTextColor(Color.parseColor("#A78BFA"))
        })
        titles.addView(TextView(this).apply {
            text = "Ketuk bubble buat grid aplikasi, seret buat pindah,\ntahan buat sembunyi. Aplikasi dibuka melayang."
            textSize = 13f
            setTextColor(Color.parseColor("#8B84A8"))
            setPadding(0, dp(6), 0, 0)
            setLineSpacing(0f, 1.25f)
        })
        header.addView(titles)
        root.addView(header)

        // ---------- status ----------
        root.addView(category("Status", R.drawable.ic_dashboard))
        val sc = card()
        statusCard = sc
        fillStatus(sc)
        root.addView(sc)

        // ---------- aksi utama ----------
        root.addView(Button(this).apply {
            text = if (prefs.getBoolean("serviceOn", false))
                "Buka panel taskbar" else "Nyalakan taskbar melayang"
            Icons.compound(this@MainActivity, this, R.drawable.ic_layers, 19, "#FFFFFF")
            isAllCaps = false
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            background = RippleDrawable(
                ColorStateList.valueOf(Color.argb(70, 255, 255, 255)),
                GradientDrawable().apply {
                    cornerRadius = dp(28).toFloat()
                    setColor(Color.parseColor("#7C3AED"))
                }, null)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(18) }
            setPadding(dp(20), dp(16), dp(20), dp(16))
            setOnClickListener { startPanel() }
        })

        // ---------- akses cepat 2 kolom ----------
        root.addView(category("Akses cepat", R.drawable.ic_apps))
        root.addView(quickRow(
            "Pengaturan" to { startActivity(Intent(this, SettingsActivity::class.java)) },
            "Spek device" to { startActivity(Intent(this, DeviceActivity::class.java)) }
        ))
        root.addView(quickRow(
            "Pengaturan baterai" to {
                runCatching {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")))
                }
            },
            "Matikan taskbar" to {
                stopService(Intent(this, OverlayService::class.java))
                prefs.edit().putBoolean("serviceOn", false).apply()
                statusCard?.let { fillStatus(it) }
            }
        ))
        root.addView(quickRow(
            "Tampilkan aplikasi tersembunyi" to {
                prefs.edit().remove("hidden").apply()
                android.widget.Toast.makeText(this,
                    "Aplikasi tersembunyi ditampilkan lagi ✓",
                    android.widget.Toast.LENGTH_SHORT).show()
            },
            "Mode freeform" to {
                startActivity(Intent(this, SettingsActivity::class.java))
            }
        ))

        // ---------- tips baterai ----------
        root.addView(category("Biar nggak dibunuh battery saver", R.drawable.ic_battery))
        root.addView(card().apply {
            addView(TextView(this@MainActivity).apply {
                text = "Xiaomi/HyperOS: Pengaturan → Aplikasi → Layr → " +
                    "Hemat baterai → Tanpa batasan + Autostart ON.\n" +
                    "Samsung: Baterai → Batas penggunaan latar → Layr jangan dibatasi.\n" +
                    "Oppo/Vivo: Baterai → Layr → izinkan jalan di latar.\n" +
                    "Ini best effort — sebagian OEM tetap agresif."
                textSize = 13f
                setTextColor(Color.parseColor("#B8B3C7"))
                setLineSpacing(0f, 1.35f)
            })
        })

        if (prefs.getBoolean("animations", true)) {
            for (i in 0 until root.childCount) {
                val child = root.getChildAt(i)
                child.alpha = 0f
                child.translationY = dp(20).toFloat()
                child.animate().alpha(1f).translationY(0f)
                    .setStartDelay(i * 55L).setDuration(400)
                    .setInterpolator(android.view.animation.DecelerateInterpolator())
                    .start()
            }
        }
        setContentView(scroll)
    }

    private fun fillStatus(card: LinearLayout) {
        card.removeAllViews()
        val on = prefs.getBoolean("serviceOn", false)
        val overlay = Settings.canDrawOverlays(this)
        val freeform = packageManager.hasSystemFeature(
            "android.software.freeform_window_management")
        val diag = prefs.getString("lastFreeformDiag", null)
        card.addView(statusRow("Taskbar", if (on) "jalan" else "mati", on))
        card.addView(statusRow("Izin overlay",
            if (overlay) "aktif" else "belum aktif", overlay))
        card.addView(statusRow("Floating window",
            if (freeform) "didukung sistem" else "tidak dilaporkan sistem", freeform))
        if (diag != null) {
            card.addView(TextView(this).apply {
                text = "Launch terakhir: $diag"
                textSize = 12f
                setTextColor(Color.parseColor("#8B84A8"))
                setPadding(0, dp(8), 0, 0)
            })
        }
    }

    private fun statusRow(label: String, value: String, ok: Boolean) =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, dp(5))
            addView(Icons.view(this@MainActivity, when (label) {
                "Taskbar" -> R.drawable.ic_layers
                "Izin overlay" -> R.drawable.ic_eye
                else -> R.drawable.ic_window
            }, 18).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(10)
            })
            addView(View(this@MainActivity).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(if (ok) "#34D399" else "#F87171"))
                }
                layoutParams = LinearLayout.LayoutParams(dp(9), dp(9))
                    .apply { marginEnd = dp(12) }
            })
            addView(TextView(this@MainActivity).apply {
                text = label; textSize = 14f
                setTextColor(Color.parseColor("#8B84A8"))
                layoutParams = LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(this@MainActivity).apply {
                text = value; textSize = 14f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(Color.parseColor("#E9E5FF"))
            })
        }

    private fun category(label: String, iconRes: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(24), 0, dp(8))
        addView(Icons.view(this@MainActivity, iconRes, 16))
        addView(TextView(this@MainActivity).apply {
            text = label.uppercase(Locale.ROOT)
            textSize = 11f
            letterSpacing = 0.14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.parseColor("#A78BFA"))
            setPadding(dp(8), 0, 0, 0)
        })
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(Color.parseColor("#171233"))
            setStroke(dp(1), Color.argb(28, 255, 255, 255))
        }
        setPadding(dp(16), dp(12), dp(16), dp(12))
        elevation = dp(4).toFloat()
    }

    private fun quickRow(a: Pair<String, () -> Unit>,
                         b: Pair<String, () -> Unit>) =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
            addView(quickBtn(a.first, a.second, marginEnd = dp(10)))
            addView(quickBtn(b.first, b.second, marginEnd = 0))
        }

    private fun quickBtn(label: String, onClick: () -> Unit, marginEnd: Int) =
        TextView(this).apply {
            text = label
            Icons.compound(this@MainActivity, this, when (label) {
                "Pengaturan" -> R.drawable.ic_settings
                "Spek device" -> R.drawable.ic_phone
                "Pengaturan baterai" -> R.drawable.ic_battery
                "Matikan taskbar" -> R.drawable.ic_power
                "Mode freeform" -> R.drawable.ic_window
                else -> R.drawable.ic_eye
            }, 17)
            textSize = 14f
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.parseColor("#C4B5FD"))
            background = RippleDrawable(
                ColorStateList.valueOf(Color.argb(60, 167, 139, 250)),
                GradientDrawable().apply {
                    cornerRadius = dp(18).toFloat()
                    setColor(Color.parseColor("#171233"))
                    setStroke(dp(1), Color.argb(28, 255, 255, 255))
                }, null)
            layoutParams = LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { this.marginEnd = marginEnd }
            setPadding(dp(10), dp(16), dp(10), dp(16))
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun startPanel() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName"))
            )
            return
        }
        val intent = Intent(this, OverlayService::class.java)
        if (prefs.getBoolean("serviceOn", false)) {
            intent.setAction(OverlayService.ACTION_SHOW_PANEL)
        }
        startForegroundService(intent)
        moveTaskToBack(true)
    }
}

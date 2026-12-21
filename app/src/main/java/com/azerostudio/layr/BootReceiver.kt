package com.azerostudio.layr

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Launch on boot: nyalakan taskbar setelah restart, kalau user mengaktifkan
 *  dan izin overlay masih ada. BOOT_COMPLETED adalah pengecualian resmi
 *  larangan start foreground service dari background. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = context.getSharedPreferences("layr", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("launchOnBoot", false)) return
        if (!Settings.canDrawOverlays(context)) return
        runCatching {
            context.startForegroundService(Intent(context, OverlayService::class.java))
        }
    }
}

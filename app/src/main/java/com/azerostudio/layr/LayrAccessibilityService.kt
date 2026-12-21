package com.azerostudio.layr

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Border floating otomatis: membaca HANYA bounds (posisi+ukuran)
 * window aplikasi yang sedang melayang, supaya border+toolbox Layr
 * nempel persis dan mengikuti saat user geser/resize window.
 *
 * Privasi ketat: service ini TIDAK membaca isi layar, teks, atau
 * ketikan. Dari window cuma diambil package name root (buat cocokkan
 * aplikasi target) dan getBoundsInScreen(). Node root langsung
 * di-recycle, tidak pernah ditelusuri isinya.
 */
class LayrAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: LayrAccessibilityService? = null
            private set
        /** Dipanggil OverlayService: (package target) -> bounds aktual. */
        @Volatile var onBounds: ((String, Rect) -> Unit)? = null
        @Volatile var targetPkg: String? = null

        fun boundsFor(pkg: String): Rect? = instance?.findBounds(pkg)
        fun isActive() = instance != null
        fun dismissWindow(pkg: String): Boolean =
            instance?.dismissFloating(pkg) ?: false
        fun floatingCount(pkg: String): Int =
            instance?.countFloating(pkg) ?: -1
        fun dismissExtras(pkg: String, keep: Rect?): Int =
            instance?.dismissExtraFloating(pkg, keep) ?: 0
        fun isFocused(pkg: String): Boolean =
            instance?.focusedFloating(pkg) ?: false
        fun globalBack(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_BACK) ?: false
        fun globalHome(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_HOME) ?: false
        /** Ringkasan window terlihat buat diagnostik: package+bounds saja. */
        fun snapshot(): String = instance?.visibleWindows() ?: "service mati"
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        targetPkg?.let { pkg -> findBounds(pkg)?.let { onBounds?.invoke(pkg, it) } }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = targetPkg ?: return
        val t = event?.eventType ?: return
        if (t != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            t != AccessibilityEvent.TYPE_WINDOWS_CHANGED) return
        findBounds(pkg)?.let { onBounds?.invoke(pkg, it) }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    /** Daftar window aplikasi terlihat: package + bounds, tanpa isi layar. */
    fun visibleWindows(): String {
        val wins = runCatching { windows }.getOrNull() ?: return "tidak bisa dibaca"
        val out = mutableListOf<String>()
        for (w in wins) {
            if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = runCatching { w.root }.getOrNull()
            val pkg = root?.packageName?.toString() ?: "?"
            root?.recycle()
            val r = Rect(); w.getBoundsInScreen(r)
            out += "$pkg ${r.width()}x${r.height()}@${r.left},${r.top}" +
                if (w.isFocused) "*" else ""
            if (out.size >= 8) break
        }
        return if (out.isEmpty()) "0 window aplikasi" else out.joinToString("; ")
    }

    /**
     * Minta window melayang [pkg] menutup dirinya lewat
     * ACTION_DISMISS pada root window-nya. Ini jalur paling halus:
     * aplikasi yang memutuskan (finish activity), bukan proses
     * dibunuh. Root hanya disentuh buat action ini, isi layar
     * tidak dibaca/ditelusuri. Balik true kalau action diterima.
     */
    fun dismissFloating(pkg: String): Boolean {
        val dm = resources.displayMetrics
        val wins = runCatching { windows }.getOrNull() ?: return false
        var accepted = false
        for (w in wins) {
            if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = runCatching { w.root }.getOrNull() ?: continue
            val rootPkg = root.packageName?.toString()
            if (rootPkg == pkg) {
                val r = Rect(); w.getBoundsInScreen(r)
                val full = r.width() >= dm.widthPixels - 4 &&
                    r.height() >= dm.heightPixels - 4
                if (!full) {
                    val ok = runCatching {
                        root.performAction(
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_DISMISS)
                    }.getOrDefault(false)
                    if (ok) accepted = true
                }
            }
            root.recycle()
        }
        return accepted
    }

    /** Semua window melayang [pkg]: (bounds, fokus). */
    private fun floatingWindows(pkg: String): List<Pair<Rect, Boolean>> {
        val dm = resources.displayMetrics
        val out = mutableListOf<Pair<Rect, Boolean>>()
        val wins = runCatching { windows }.getOrNull() ?: return out
        for (w in wins) {
            if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = runCatching { w.root }.getOrNull() ?: continue
            val rootPkg = root.packageName?.toString()
            root.recycle()
            if (rootPkg != pkg) continue
            val r = Rect(); w.getBoundsInScreen(r)
            if (r.width() < 120 || r.height() < 120) continue
            val full = r.width() >= dm.widthPixels - 4 &&
                r.height() >= dm.heightPixels - 4
            if (!full) out += Rect(r) to (w.isFocused || w.isActive)
        }
        return out
    }

    fun countFloating(pkg: String): Int = floatingWindows(pkg).size

    /**
     * Sapu duplikat: dismiss semua window melayang [pkg] kecuali
     * satu yang dipertahankan (paling dekat ke [keep], atau yang
     * fokus). Dipakai setelah resize/posisi toolbox kalau sistem
     * tetap membuat task baru meski flag reuse sudah dipakai.
     * Balik jumlah dismiss yang diterima sistem.
     */
    fun dismissExtraFloating(pkg: String, keep: Rect?): Int {
        val dm = resources.displayMetrics
        val wins = runCatching { windows }.getOrNull() ?: return 0
        // Tentukan window yang dipertahankan: skor kedekatan bounds
        // ke target + bonus fokus.
        data class Cand(val bounds: Rect, val focused: Boolean, val score: Long)
        val cands = mutableListOf<Cand>()
        for (w in wins) {
            if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = runCatching { w.root }.getOrNull() ?: continue
            val rootPkg = root.packageName?.toString()
            root.recycle()
            if (rootPkg != pkg) continue
            val r = Rect(); w.getBoundsInScreen(r)
            if (r.width() < 120 || r.height() < 120) continue
            val full = r.width() >= dm.widthPixels - 4 &&
                r.height() >= dm.heightPixels - 4
            if (full) continue
            val dist: Long = if (keep == null) 0L else
                (kotlin.math.abs(r.left - keep.left) +
                    kotlin.math.abs(r.top - keep.top) +
                    kotlin.math.abs(r.width() - keep.width()) +
                    kotlin.math.abs(r.height() - keep.height())).toLong()
            val score = -dist + if (w.isFocused || w.isActive) 100_000L else 0L
            cands += Cand(Rect(r), w.isFocused || w.isActive, score)
        }
        if (cands.size <= 1) return 0
        val keepBounds = cands.maxByOrNull { it.score }!!.bounds
        var dismissed = 0
        var keptOne = false
        for (w in wins) {
            if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = runCatching { w.root }.getOrNull() ?: continue
            val rootPkg = root.packageName?.toString()
            if (rootPkg != pkg) { root.recycle(); continue }
            val r = Rect(); w.getBoundsInScreen(r)
            val full = r.width() >= dm.widthPixels - 4 &&
                r.height() >= dm.heightPixels - 4
            if (!full && r.width() >= 120 && r.height() >= 120) {
                if (!keptOne && r == keepBounds) {
                    keptOne = true
                } else {
                    val ok = runCatching {
                        root.performAction(
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_DISMISS)
                    }.getOrDefault(false)
                    if (ok) dismissed++
                }
            }
            root.recycle()
        }
        return dismissed
    }

    /** Window melayang [pkg] sedang fokus (menerima input)? */
    fun focusedFloating(pkg: String): Boolean {
        val dm = resources.displayMetrics
        val wins = runCatching { windows }.getOrNull() ?: return false
        for (w in wins) {
            if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            if (!w.isFocused && !w.isActive) continue
            val root = runCatching { w.root }.getOrNull() ?: continue
            val rootPkg = root.packageName?.toString()
            root.recycle()
            if (rootPkg != pkg) continue
            val r = Rect(); w.getBoundsInScreen(r)
            val full = r.width() >= dm.widthPixels - 4 &&
                r.height() >= dm.heightPixels - 4
            if (!full) return true
        }
        return false
    }

    /** Bounds window aplikasi [pkg] yang paling masuk akal (freeform). */
    fun findBounds(pkg: String): Rect? {
        val dm = resources.displayMetrics
        var best: Rect? = null
        var bestScore = -1L
        val wins = runCatching { windows }.getOrNull() ?: return null
        for (w in wins) {
            if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = runCatching { w.root }.getOrNull()
            val rootPkg = root?.packageName?.toString()
            root?.recycle()
            if (rootPkg != pkg) continue
            val r = Rect()
            w.getBoundsInScreen(r)
            if (r.width() < 120 || r.height() < 120) continue
            // Window fullscreen bukan target border; yang dicari
            // window melayang (lebih kecil dari layar).
            val full = r.width() >= dm.widthPixels - 4 &&
                r.height() >= dm.heightPixels - 4
            if (full) continue
            val score = r.width().toLong() * r.height() +
                if (w.isFocused) 10_000_000L else 0L
            if (score > bestScore) { bestScore = score; best = Rect(r) }
        }
        return best
    }
}

package com.azerostudio.layr

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Ikon Material-style Layr (vector drawable sendiri di res/drawable). */
object Icons {
    const val ACCENT = "#A78BFA"

    fun view(ctx: Context, resId: Int, sizeDp: Int = 20,
             tint: String = ACCENT): ImageView {
        val d = ctx.resources.displayMetrics.density
        return ImageView(ctx).apply {
            setImageResource(resId)
            imageTintList = ColorStateList.valueOf(Color.parseColor(tint))
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(
                (sizeDp * d).toInt(), (sizeDp * d).toInt())
        }
    }

    /** Ikon di tile ungu lembut, dipakai baris spek/pengaturan. */
    fun tile(ctx: Context, resId: Int, boxDp: Int = 38): LinearLayout {
        val d = ctx.resources.displayMetrics.density
        return LinearLayout(ctx).apply {
            gravity = android.view.Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = 12 * d
                setColor(Color.argb(26, 124, 58, 237))
                setStroke((1 * d).toInt(), Color.argb(46, 167, 139, 250))
            }
            layoutParams = LinearLayout.LayoutParams(
                (boxDp * d).toInt(), (boxDp * d).toInt()
            ).apply { marginEnd = (12 * d).toInt() }
            addView(view(ctx, resId, 20))
        }
    }

    /** Pasang ikon kiri di TextView (pill footer, tombol cepat). */
    fun compound(ctx: Context, tv: TextView, resId: Int,
                 sizeDp: Int = 16, tint: String = ACCENT) {
        val d = ctx.resources.displayMetrics.density
        val dr = ctx.getDrawable(resId)?.mutate() ?: return
        dr.setTint(Color.parseColor(tint))
        val s = (sizeDp * d).toInt()
        dr.setBounds(0, 0, s, s)
        tv.setCompoundDrawables(dr, null, null, null)
        tv.compoundDrawablePadding = (6 * d).toInt()
    }
}

package io.github.mikeyphw.iceravenx.runtime

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import io.github.mikeyphw.iceravenx.foundation.UiMetrics
import io.github.mikeyphw.iceravenx.foundation.ManagerPresentation
import kotlin.math.roundToInt

/** Injected native views deliberately keep the browser's own theme and classloader. */
internal object NativeUiComponents {
    fun dp(context: Context, value: Int): Int = (value * context.resources.displayMetrics.density).roundToInt()

    fun panel(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(context, UiMetrics.CONTENT), dp(context, UiMetrics.COMPACT),
                   dp(context, UiMetrics.CONTENT), dp(context, UiMetrics.COMPACT))
    }

    fun label(context: Context, value: String): TextView = TextView(context).apply {
        text = value
        val space = dp(context, UiMetrics.COMPACT)
        setPadding(0, space, 0, space)
    }

    fun button(context: Context, title: String, enabled: Boolean = true, action: () -> Unit): Button =
        Button(context).apply {
            text = title
            setAllCaps(false)
            minimumHeight = maxOf(minimumHeight, dp(context, UiMetrics.TOUCH))
            minHeight = maxOf(minHeight, dp(context, UiMetrics.TOUCH))
            isEnabled = enabled
            setOnClickListener { action() }
        }

    /** A wrapping, theme-colored profile/status chip. Text remains the accessible status. */
    fun chip(context: Context, value: String): TextView = label(context, value).apply {
        val horizontal = dp(context, UiMetrics.CONTENT)
        val vertical = dp(context, UiMetrics.COMPACT)
        setPadding(horizontal, vertical, horizontal, vertical)
        background = GradientDrawable().apply {
            cornerRadius = dp(context, 16).toFloat()
            setStroke(dp(context, 1), currentTextColor)
        }
    }

    fun touchTarget(view: View) {
        view.minimumHeight = maxOf(view.minimumHeight, dp(view.context, UiMetrics.TOUCH))
    }

    fun swipeToClick(view: View) {
        var startX = 0f
        var startY = 0f
        var tracking = false
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startX = event.x; startY = event.y; tracking = true; false }
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> { tracking = false; false }
                MotionEvent.ACTION_UP -> {
                    val swipe = tracking && ManagerPresentation.horizontalSwipe(event.x-startX, event.y-startY, dp(v.context, 56).toFloat())
                    tracking = false
                    if (swipe) {
                        val cancel = MotionEvent.obtain(event)
                        try { cancel.action = MotionEvent.ACTION_CANCEL; v.onTouchEvent(cancel) } finally { cancel.recycle() }
                        v.performClick()
                        true
                    } else false
                }
                else -> false
            }
        }
    }

}

package io.github.mikeyphw.iceravenx.runtime

import android.content.Context
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import io.github.mikeyphw.iceravenx.foundation.UiMetrics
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
}

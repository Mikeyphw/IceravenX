package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import io.github.mikeyphw.iceravenx.foundation.*
import java.lang.ref.WeakReference
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Native settings access is independent of enhancement activation and never writes browser prefs. */
internal class NativeSettingsRuntime(private val surface: NativeSettingsSurfaces, private val event: (String) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS, ArrayBlockingQueue(1),
        { task -> Thread(task, "iceravenx-settings").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy())
    private var active: Binding? = null
    @Volatile private var closed = false
    private class Binding(val fragment: WeakReference<Any>, val entry: NativeSettingsSurfaces.Entry) {
        var panel: Panel? = null
    }
    private class Panel(val dialog: AlertDialog, val content: LinearLayout) {
        @Volatile var open = true
        var busy = false
        var snapshot: NativeSettingsSnapshot? = null
    }
    fun resume(fragment: Any?) {
        if (closed) return
        val location = surface.location(fragment)
        if (location == null) { stop(fragment); return }
        val prior = active
        if (prior != null && prior.fragment.get() === fragment && surface.owns(prior.entry, location)) return
        clear()
        val ref = WeakReference(requireNotNull(fragment))
        val entry = surface.insert(location) { try { open(ref) } catch (_: Exception) { event("NATIVE_SETTINGS_UNAVAILABLE"); fallbackNotice(location.activity) } catch (_: LinkageError) { event("NATIVE_SETTINGS_UNAVAILABLE"); fallbackNotice(location.activity) } }
        if (entry == null) { event("NATIVE_SETTINGS_ENTRY_REFUSED"); return }
        active = Binding(ref, entry)
        event("NATIVE_SETTINGS_ENTRY_READY")
    }
    fun stop(fragment: Any?) { if (active?.fragment?.get() === fragment) clear() }
    private fun clear() {
        val old = active ?: return
        active = null
        old.panel?.open = false
        try { old.panel?.dialog?.dismiss() }
        catch (_: Exception) { event("NATIVE_SETTINGS_CLEANUP_FAILED") }
        catch (_: LinkageError) { event("NATIVE_SETTINGS_CLEANUP_FAILED") }
        finally { old.panel = null; surface.detach(old.entry) }
    }
    fun close() {
        closed = true
        worker.shutdown()
        if (Looper.myLooper() == Looper.getMainLooper()) clear() else main.post { clear() }
    }
    private fun live(binding: Binding): Boolean {
        if (closed || active !== binding) return false
        return try { surface.location(binding.fragment.get())?.let { surface.owns(binding.entry, it) } == true }
        catch (_: Exception) { false } catch (_: LinkageError) { false }
    }
    private fun fallbackNotice(activity: Activity) {
        if (!activity.isFinishing && !activity.isDestroyed)
            Toast.makeText(activity, "IceravenX settings unavailable. Open the IceravenX companion from your launcher.", Toast.LENGTH_LONG).show()
    }
    private fun companion(activity: Activity) {
        // Explicit component only; no URL, browser data or settings extras are transferred.
        try { activity.startActivity(Intent().setClassName(NativeSettingsProtocol.COMPANION,
            "io.github.mikeyphw.iceravenx.settings.MainActivity")) }
        catch (_: Exception) { fallbackNotice(activity) }
    }
    private fun open(ref: WeakReference<Any>) {
        val binding = active ?: return
        if (binding.fragment !== ref || !live(binding)) return
        if (binding.panel?.dialog?.isShowing == true) return
        val activity = binding.entry.location.activity
        val root = NativeUiComponents.panel(activity)
        val scroll = ScrollView(activity).apply { isFillViewport = true; addView(root) }
        val dialog = AlertDialog.Builder(activity).setTitle("IceravenX settings").setView(scroll)
            .setNegativeButton("Close", null).create()
        val panel = Panel(dialog, root)
        binding.panel = panel
        dialog.setOnDismissListener { panel.open = false; if (binding.panel === panel) binding.panel = null }
        dialog.show()
        read(binding, panel)
    }
    private fun current(binding: Binding, panel: Panel) = live(binding) && binding.panel === panel && panel.dialog.isShowing
    private fun read(binding: Binding, panel: Panel) = request(binding, panel, null)
    private fun request(binding: Binding, panel: Panel, edit: NativeSettingsEdit?) {
        if (!current(binding, panel) || panel.busy) return
        panel.busy = true
        val before = panel.snapshot
        render(binding, panel, if (edit == null) "Reading companion configuration…" else "Saving reviewed changes…")
        try {
            worker.execute {
                if (closed || !panel.open) return@execute
                val activity = binding.entry.location.activity
                val result = try {
                    // Fixed authority and provider owner. Do not trust a third-party authority or call arbitrary methods.
                    val info = activity.packageManager.resolveContentProvider(NativeSettingsProtocol.AUTHORITY, 0)
                    require(info?.packageName == NativeSettingsProtocol.COMPANION && info.authority == NativeSettingsProtocol.AUTHORITY)
                    val reply = activity.contentResolver.call(Uri.parse("content://${NativeSettingsProtocol.AUTHORITY}"),
                        if (edit == null) NativeSettingsProtocol.READ else NativeSettingsProtocol.EDIT, null,
                        if (edit == null) NativeSettingsWire.readRequest() else NativeSettingsWire.editRequest(edit)) ?: error("no settings response")
                    NativeSettingsWire.decodeReply(reply)
                } catch (_: Exception) { NativeSettingsResult(if (edit == null) NativeSettingsStatus.UNAVAILABLE else NativeSettingsStatus.UNCERTAIN, null) }
                  catch (_: LinkageError) { NativeSettingsResult(if (edit == null) NativeSettingsStatus.UNAVAILABLE else NativeSettingsStatus.UNCERTAIN, null) }
                main.post {
                    if (current(binding, panel)) {
                        panel.busy = false
                        val checked = NativeSettingsTransactions.validateResponse(edit, before, result)
                        panel.snapshot = checked.snapshot
                        render(binding, panel, message(checked))
                    }
                }
            }
        } catch (_: Exception) {
            panel.busy = false
            panel.snapshot = null
            render(binding, panel, "Settings worker unavailable. Reload or use the companion.")
        }
    }
    private fun message(result: NativeSettingsResult) = when (result.status) {
        NativeSettingsStatus.READY -> "Configuration revision ${result.snapshot!!.revision}. Review changes before saving."
        NativeSettingsStatus.APPLIED -> "Stored revision ${result.snapshot!!.revision}. Runtime activation is not confirmed; restart Iceraven if needed."
        NativeSettingsStatus.UNCHANGED -> "No changes needed."
        NativeSettingsStatus.STALE -> "Configuration changed elsewhere. Current values loaded; review and apply again explicitly."
        NativeSettingsStatus.UNAVAILABLE -> "Configuration unavailable. Connect LSPosed or recover settings in the companion."
        NativeSettingsStatus.REFUSED -> "Configuration update refused. Reload or use the companion."
        NativeSettingsStatus.UNCERTAIN -> "Save could not be confirmed. Reload to verify before making another change. No automatic retry."
    }
    private fun render(binding: Binding, panel: Panel, status: String) {
        val activity = binding.entry.location.activity
        val root = panel.content
        root.removeAllViews()
        root.addView(NativeUiComponents.label(activity, status).apply { accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE })
        val snapshot = panel.snapshot
        if (!panel.busy && snapshot != null) {
            fun check(label: String, selected: Boolean) = CheckBox(activity).apply {
                text = label; isChecked = selected
                minimumHeight = maxOf(minimumHeight, NativeUiComponents.dp(activity, UiMetrics.TOUCH))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                root.addView(this)
            }
            val enabled = check("Enable enhancements", snapshot.enabled)
            val safe = check("Safe mode (stops enhancements)", snapshot.safeMode)
            root.addView(NativeUiComponents.label(activity, "Features · selected does not mean active"))
            val selected = Feature.entries.associateWith { feature ->
                check(feature.label + if (feature in snapshot.paused) " (paused)" else "", feature in snapshot.features)
            }
            root.addView(NativeUiComponents.button(activity, "Apply reviewed settings") {
                val edit = NativeSettingsEdit(snapshot.revision, enabled.isChecked, safe.isChecked, selected.filterValues { it.isChecked }.keys)
                request(binding, panel, edit)
            })
        }
        root.addView(NativeUiComponents.button(activity, "Reload configuration", !panel.busy) { read(binding, panel) })
        root.addView(NativeUiComponents.button(activity, "Open IceravenX companion", !panel.busy) { panel.dialog.dismiss(); companion(activity) })
        root.addView(NativeUiComponents.label(activity, "Use the companion for detailed rules, recovery, diagnostics and profile management."))
    }
}

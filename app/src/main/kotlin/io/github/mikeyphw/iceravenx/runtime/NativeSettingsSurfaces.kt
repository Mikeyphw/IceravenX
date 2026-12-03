package io.github.mikeyphw.iceravenx.runtime

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.os.Looper
import android.view.View
import io.github.mikeyphw.iceravenx.foundation.HookSpecs
import io.github.mikeyphw.iceravenx.foundation.NativeSettingsProtocol
import io.github.mikeyphw.iceravenx.foundation.TargetProfile
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy

/** Exact admitted DEX SettingsFragment / Preference contract; resolve all members before any hook.
 * Resolve the R8-retained members, not upstream-only accessors. Refuse any drift.
 * No AndroidX classes from the companion are loaded into the browser.
 */
internal class NativeSettingsSurfaces(private val loader: ClassLoader) {
    private fun type(name: String) = Class.forName(name, false, loader)
    private fun method(owner: Class<*>, name: String, result: Class<*>, vararg params: Class<*>): Method =
        owner.getMethod(name, *params).also {
            require(it.returnType == result && Modifier.isPublic(it.modifiers) && !Modifier.isStatic(it.modifiers))
        }
    private val fragment = type("org.mozilla.fenix.settings.SettingsFragment")
    private val baseFragment = type("androidx.fragment.app.Fragment")
    private val fragmentActivity = type("androidx.fragment.app.FragmentActivity")
    private val prefFragment = type("androidx.preference.PreferenceFragmentCompat")
    private val pref = type("androidx.preference.Preference")
    private val group = type("androidx.preference.PreferenceGroup")
    private val category = type("androidx.preference.PreferenceCategory")
    private val screen = type("androidx.preference.PreferenceScreen")
    private val listener = type("androidx.preference.Preference\$OnPreferenceClickListener")
    private val manager = type("androidx.preference.PreferenceManager")
    private val adapter = type("androidx.preference.PreferenceGroupAdapter")
    private val sync = type("androidx.preference.PreferenceGroupAdapter\$1")
    private val home = type("org.mozilla.fenix.HomeActivity")
    private val bool = Boolean::class.javaPrimitiveType!!
    private val int = Int::class.javaPrimitiveType!!
    private val void = Void.TYPE
    private val lifecycle = listOf("onResume", "onStop", "onDestroyView").map { name ->
        fragment.getDeclaredMethod(name).also {
            require(it.returnType == void && Modifier.isPublic(it.modifiers) && Modifier.isFinal(it.modifiers) &&
                !Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) && !Modifier.isNative(it.modifiers))
        }
    }
    val onResume = lifecycle[0]
    val onPause = requireNotNull(HookSpecs.extensions[1].named(loader)).also {
        require(fragment.getMethod("onPause") == it)
    }
    val onStop = lifecycle[1]
    val onDestroyView = lifecycle[2]
    private fun field(owner: Class<*>, name: String, value: Class<*>, writable: Boolean = false): Field =
        owner.getDeclaredField(name).also {
            require(it.type == value && Modifier.isPublic(it.modifiers) && !Modifier.isStatic(it.modifiers) &&
                (!writable || !Modifier.isFinal(it.modifiers)))
        }
    private val preferenceManager = field(prefFragment, "mPreferenceManager", manager)
    private val preferenceScreen = field(manager, "mPreferenceScreen", screen)
    private val getActivity = method(baseFragment, "getActivity", fragmentActivity)
    private val view = field(baseFragment, "mView", View::class.java)
    private val added = field(baseFragment, "mAdded", bool)
    private val state = field(baseFragment, "mState", int)
    private val find = method(group, "findPreference", pref, CharSequence::class.java)
    private val parent = field(pref, "mParentGroup", group)
    private val add = method(group, "addPreference", void, pref)
    private val remove = method(group, "removePreferenceInt", void, pref)
    private val adapterField = field(pref, "mListener", adapter)
    private val handlerField = field(adapter, "mHandler", android.os.Handler::class.java)
    private val syncField = field(adapter, "mSyncRunnable", sync)
    private val setKey = method(pref, "setKey", void, String::class.java)
    private val setTitle = method(pref, "setTitle", void, CharSequence::class.java)
    private val setSummary = method(pref, "setSummary", void, CharSequence::class.java)
    private val persistent = field(pref, "mPersistent", bool, true)
    private val order = field(pref, "mOrder", int, true)
    private val click = field(pref, "mOnClickListener", listener, true)
    private val constructor = pref.getConstructor(Context::class.java)
    init {
        require(Runnable::class.java.isAssignableFrom(sync) && baseFragment.isAssignableFrom(prefFragment) && prefFragment.isAssignableFrom(fragment) && group.isAssignableFrom(category) && group.isAssignableFrom(screen))
        require(listener.isInterface && listener.getMethod("onPreferenceClick", pref).returnType == bool)
    }
    data class Location(val activity: Activity, val root: Any, val general: Any)
    data class Entry(val location: Location, val preference: Any)
    /** The known customization resource is a child of General in the pinned upstream XML.
     * Check actual structural membership; never use localized text or append to another category.
     */
    @SuppressLint("DiscouragedApi")
    fun location(value: Any?): Location? {
        if (Looper.myLooper() != Looper.getMainLooper() || value?.javaClass != fragment || !added.getBoolean(value) || state.getInt(value) != 7) return null
        val activity = getActivity.invoke(value) as? Activity ?: return null
        if (!home.isInstance(activity) || activity.packageName != TargetProfile.PACKAGE || activity.isFinishing || activity.isDestroyed || view.get(value) == null) return null
        val pm = preferenceManager.get(value) ?: return null
        val root = preferenceScreen.get(pm) ?: return null
        val res = activity.resources.getIdentifier("pref_key_customize", "string", TargetProfile.PACKAGE)
        if (res != 0x7f1408cb || activity.getString(res) != "pref_key_customize") return null
        val anchor = find.invoke(root, "pref_key_customize") ?: return null
        val general = parent.get(anchor) ?: return null
        if (!category.isInstance(general) || parent.get(general) !== root) return null
        // Search in the entire screen to avoid a duplicate in any other category.
        return Location(activity, root, general)
    }
    fun owns(entry: Entry, location: Location) = entry.location.root === location.root &&
        entry.location.general === location.general && parent.get(entry.preference) === location.general &&
        find.invoke(location.root, NativeSettingsProtocol.ENTRY) === entry.preference
    fun insert(location: Location, open: () -> Unit): Entry? {
        if (find.invoke(location.root, NativeSettingsProtocol.ENTRY) != null) return null
        val row = constructor.newInstance(location.activity)
        persistent.setBoolean(row, false)
        setKey.invoke(row, NativeSettingsProtocol.ENTRY)
        setTitle.invoke(row, NativeSettingsProtocol.TITLE)
        setSummary.invoke(row, NativeSettingsProtocol.SUMMARY)
        order.setInt(row, Int.MAX_VALUE - 1)
        val callback = Proxy.newProxyInstance(loader, arrayOf(listener)) { proxy, called, args ->
            when (called.name) {
                "onPreferenceClick" -> { if (args?.singleOrNull() === row) open(); true }
                "equals" -> proxy === args?.singleOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "IceravenX settings entry"
                else -> error("unexpected preference callback")
            }
        }
        click.set(row, callback)
        val entry = Entry(location, row)
        try {
            add.invoke(location.general, row)
            if (owns(entry, location)) return entry
        } catch (e: Exception) { detach(entry); throw e }
          catch (e: LinkageError) { detach(entry); throw e }
        detach(entry)
        return null
    }
    fun detach(entry: Entry) {
        // Clear only this module's callback/row, never remove a stock preference or colliding key.
        try { click.set(entry.preference, null) } catch (_: Exception) {} catch (_: LinkageError) {}
        try {
            if (parent.get(entry.preference) === entry.location.general) {
                remove.invoke(entry.location.general, entry.preference)
                // The R8-inlined public removal wrapper is absent. Mirror the stock add
                // path's adapter synchronization after removing only our owned row.
                adapterField.get(entry.location.general)?.let { a ->
                    val h = handlerField.get(a) as android.os.Handler
                    val r = syncField.get(a) as Runnable
                    h.removeCallbacks(r); h.post(r)
                }
            }
        } catch (_: Exception) {} catch (_: LinkageError) {}
    }
}

package io.github.mikeyphw.iceravenx.foundation

import java.util.Locale
import kotlin.math.abs

/** Transient, read-only presentation of admitted native rows. No persistent/private data store. */
internal object ManagerPresentation {
    const val TAB_PAGE = 40
    const val EXTENSION_PAGE = 20
    const val SELECTION_LIMIT = 64
    const val UNASSIGNED = "" // cannot be a persisted WorkspaceGroup ID

    data class Section(val id: String, val name: String, val color: GroupColor,
                       val count: Int, val expanded: Boolean, val rows: List<WorkspaceTab>)
    data class WorkspacePage(val sections: List<Section>, val matching: List<TabKey>,
                             val page: Int, val pages: Int, val hiddenSelected: Int)

    fun workspaces(book: WorkspaceBook, tabs: List<WorkspaceTab>, group: String?, query: String,
                   sort: WorkspaceSort, duplicates: Boolean, collapsed: Set<String>,
                   requestedPage: Int, selected: Set<TabKey>): WorkspacePage {
        val matching = book.visible(tabs, group, query, sort, duplicates)
        val grouped = matching.groupBy { book.member(it.key)?.group ?: UNASSIGNED }
        val all = book.groups.filter { group == null || it.id == group }
            .sortedWith(compareBy<WorkspaceGroup> { it.id != "inbox" }.thenBy { it.name.lowercase(Locale.ROOT) }.thenBy { it.id })
            .map { Section(it.id, it.name, it.color, grouped[it.id].orEmpty().size, it.id !in collapsed, grouped[it.id].orEmpty()) } +
            if (group == null && UNASSIGNED in grouped) listOf(Section(UNASSIGNED, "Unassigned", GroupColor.SLATE,
                grouped.getValue(UNASSIGNED).size, UNASSIGNED !in collapsed, grouped.getValue(UNASSIGNED))) else emptyList()
        val expanded = all.filter { it.expanded }.flatMap { it.rows }
        val pages = ((expanded.size - 1).coerceAtLeast(0) / TAB_PAGE) + 1
        val page = requestedPage.coerceIn(0, pages - 1)
        val visibleKeys = expanded.drop(page * TAB_PAGE).take(TAB_PAGE).map { it.key }.toSet()
        val admitted = tabs.filter { it.regular && it.privateTab == book.privateBook }.map { it.key }.toSet()
        return WorkspacePage(all.map { it.copy(rows = if (it.expanded) it.rows.filter { t -> t.key in visibleKeys } else emptyList()) },
            matching.map { it.key }, page, pages, selected.count { it in admitted && it !in visibleKeys })
    }

    enum class ExtensionFilter { ALL, ENABLED, DISABLED, PROTECTED }
    data class ExtensionPage(val entries: List<ExtensionInfo>, val count: Int, val page: Int, val pages: Int)
    fun extensions(live: List<ExtensionInfo>, book: ExtensionBook, query: String, favorites: Boolean,
                   filter: ExtensionFilter, requestedPage: Int): ExtensionPage {
        val matches = live.filter { e ->
            (!favorites || e.key.id in book.favorites) && (e.name.contains(query, true) || e.key.id.contains(query, true)) &&
                when (filter) {
                    ExtensionFilter.ALL -> true
                    ExtensionFilter.ENABLED -> e.enabled
                    ExtensionFilter.DISABLED -> !e.enabled
                    ExtensionFilter.PROTECTED -> !e.manageable
                }
        }.sortedWith(compareByDescending<ExtensionInfo> { it.key.id in book.favorites }
            .thenBy { it.name.lowercase(Locale.ROOT) }.thenBy { it.key.id })
        val pages = ((matches.size - 1).coerceAtLeast(0) / EXTENSION_PAGE) + 1
        val page = requestedPage.coerceIn(0, pages - 1)
        return ExtensionPage(matches.drop(page * EXTENSION_PAGE).take(EXTENSION_PAGE), matches.size, page, pages)
    }

    enum class ProfileState { MATCHES, CHANGES, STALE }
    fun profileState(profile: ExtensionProfile, live: List<ExtensionInfo>): ProfileState {
        val byId = live.associateBy { it.key.id }
        if (profile.choices.any { choice -> byId[choice.key.id]?.let { it.key == choice.key && it.manageable } != true }) return ProfileState.STALE
        return if (profile.choices.all { byId.getValue(it.key.id).enabled == it.enabled }) ProfileState.MATCHES else ProfileState.CHANGES
    }

    /** A horizontal gesture only opens the same accessible action chooser as a tap. */
    fun horizontalSwipe(dx: Float, dy: Float, threshold: Float): Boolean =
        dx.isFinite() && dy.isFinite() && threshold.isFinite() && threshold > 0 && abs(dx) >= threshold && abs(dx) > 2 * abs(dy)
}

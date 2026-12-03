package io.github.mikeyphw.iceravenx.settings

import android.os.Build
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mikeyphw.iceravenx.foundation.ConnectionPresentation
import io.github.mikeyphw.iceravenx.foundation.SettingsSection
import io.github.mikeyphw.iceravenx.foundation.UiMetrics
import kotlin.math.roundToInt

/** Material Expressive in the companion; system light/dark and dynamic color remain authoritative. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable internal fun IcxTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val color = if (Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) darkColorScheme() else lightColorScheme()
    MaterialExpressiveTheme(colorScheme = color, content = content)
}

/** Reference navigation surface for the later companion redesign; no external routes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun IcxTopBar(sections: List<SettingsSection>, onNavigate: (SettingsSection) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    TopAppBar(
        title = { Text("IceravenX", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        actions = {
            Box {
                TextButton(onClick = { expanded = true }, modifier = Modifier.heightIn(min = UiMetrics.TOUCH.dp)) {
                    Text("Sections")
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    sections.forEach { section ->
                        DropdownMenuItem(text = { Text(section.label) }, onClick = {
                            expanded = false
                            onNavigate(section)
                        }, modifier = Modifier.heightIn(min = UiMetrics.TOUCH.dp))
                    }
                }
            }
        }
    )
}

/** Sections remain composed: a navigation jump must not discard an in-progress reviewed form. */
@Composable internal fun IcxSection(section: SettingsSection, onOffset: (SettingsSection, Int) -> Unit,
                                    content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().onGloballyPositioned { coordinates ->
            onOffset(section, coordinates.positionInParent().y.roundToInt())
        },
        verticalArrangement = Arrangement.spacedBy(UiMetrics.CONTENT.dp),
        content = content
    )
}

@Composable internal fun IcxHeading(title: String) {
    Text(title, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
}

/** Status text always accompanies semantic color. Never equate service connection with activation. */
@Composable internal fun IcxConnectionCard(presentation: ConnectionPresentation, message: String, target: String) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (presentation) {
        ConnectionPresentation.CONNECTED -> colors.secondaryContainer to colors.onSecondaryContainer
        ConnectionPresentation.INVALID_CONFIGURATION -> colors.errorContainer to colors.onErrorContainer
        ConnectionPresentation.DISCONNECTED -> colors.surfaceVariant to colors.onSurfaceVariant
    }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(UiMetrics.CORNER.dp),
         colors = CardDefaults.cardColors(containerColor = container, contentColor = content)) {
        Column(Modifier.padding(UiMetrics.CONTENT.dp), verticalArrangement = Arrangement.spacedBy(UiMetrics.COMPACT.dp)) {
            IcxHeading(presentation.title)
            Text(message)
            Text(target, style = MaterialTheme.typography.bodySmall)
            Text("Other builds are not admitted automatically.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable internal fun IcxNotice(title: String, description: String) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(UiMetrics.CORNER.dp),
            color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(UiMetrics.CONTENT.dp), verticalArrangement = Arrangement.spacedBy(UiMetrics.COMPACT.dp)) {
            IcxHeading(title)
            Text(description, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** One labelled, accessible switch target; the visual Switch has no duplicate click handler. */
@Composable internal fun IcxToggleRow(title: String, description: String, checked: Boolean,
                                      enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = UiMetrics.TOUCH.dp)
        .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
        .padding(vertical = UiMetrics.COMPACT.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = UiMetrics.CORNER.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if(description.isNotBlank()) Text(description, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable internal fun IcxConfirmDialog(title: String, description: String, onConfirm: () -> Unit,
                                          onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(description) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Confirm") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

/** Separate destination pages, not a jump in a single large document. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun IcxPageBar(section: SettingsSection, home: () -> Unit) {
    TopAppBar(title = { Text(if (section == SettingsSection.OVERVIEW) "IceravenX" else section.label,
        maxLines = 1, overflow = TextOverflow.Ellipsis) }, navigationIcon = {
        if (section != SettingsSection.OVERVIEW) TextButton(onClick = home,
            modifier = Modifier.heightIn(min = UiMetrics.TOUCH.dp)) { Text("Back") }
    })
}

@Composable internal fun IcxDestinationCard(title: String, description: String, open: () -> Unit) {
    Card(onClick = open, modifier = Modifier.fillMaxWidth().heightIn(min = UiMetrics.TOUCH.dp)) {
        Column(Modifier.padding(UiMetrics.CONTENT.dp), verticalArrangement = Arrangement.spacedBy(UiMetrics.SMALL.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/**
 * Retain in-memory form state during navigation without serializing URLs, imports or reviews.
 * Unselected pages are not measured/placed and have no exposed semantics. No hidden page is clickable.
 */
@Composable internal fun IcxRouteHost(sections: List<SettingsSection>, selected: SettingsSection,
                                     modifier: Modifier = Modifier, content: @Composable ColumnScope.(SettingsSection) -> Unit) {
    androidx.compose.ui.layout.Layout(content = {
        sections.forEach { section -> key(section.id) {
            val semantics = if (section == selected) Modifier else Modifier.clearAndSetSemantics { }
            Column(Modifier.fillMaxSize().then(semantics).verticalScroll(rememberScrollState())
                .padding(UiMetrics.PAGE.dp), verticalArrangement = Arrangement.spacedBy(UiMetrics.CONTENT.dp)) {
                content(section)
            }
        } }
    }, modifier = modifier) { children, constraints ->
        val index = sections.indexOf(selected)
        val visible = children.getOrNull(index)?.measure(constraints)
        layout(visible?.width ?: constraints.minWidth, visible?.height ?: constraints.minHeight) {
            visible?.placeRelative(0, 0)
        }
    }
}

/** Editor section changes retain drafts in the owning screen, never in saved-instance state. */
@Composable internal fun <T> IcxEditorTabs(values:List<T>,selected:T,label:(T)->String,select:(T)->Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(UiMetrics.COMPACT.dp)) {
        values.forEach { option -> FilterChip(selected=option==selected,onClick={select(option)},label={Text(label(option))},modifier=Modifier.heightIn(min=UiMetrics.TOUCH.dp)) }
    }
}
@Composable internal fun IcxRuleCard(row:io.github.mikeyphw.iceravenx.foundation.RoutingPresentation.RuleRow,onEdit:()->Unit,onRemove:()->Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(UiMetrics.CONTENT.dp),verticalArrangement=Arrangement.spacedBy(UiMetrics.COMPACT.dp)) {
            Text(row.title,style=MaterialTheme.typography.titleMedium)
            Text(row.scope,style=MaterialTheme.typography.bodyMedium)
            Text(row.detail,style=MaterialTheme.typography.bodySmall)
            if(row.conflict)Text("Conflicting rule · review precedence",color=MaterialTheme.colorScheme.error)
            if(row.expired)Text("Expired · not applied",style=MaterialTheme.typography.labelMedium)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(UiMetrics.COMPACT.dp)) {
                TextButton(onClick=onEdit,modifier=Modifier.weight(1f).heightIn(min=UiMetrics.TOUCH.dp)){Text("Edit")}
                TextButton(onClick=onRemove,modifier=Modifier.weight(1f).heightIn(min=UiMetrics.TOUCH.dp)){Text("Remove")}
            }
        }
    }
}
@Composable internal fun IcxSearch(value:String,change:(String)->Unit,label:String) {
    OutlinedTextField(value,{change(it.take(128))},label={Text(label)},singleLine=true,modifier=Modifier.fillMaxWidth(),trailingIcon={if(value.isNotEmpty())TextButton(onClick={change("")}){Text("Clear")}})
}

/** Large reviewed rule/batch descriptions remain readable at enlarged font sizes. */
@Composable internal fun IcxEditorReview(title:String,description:String,onConfirm:()->Unit,onDismiss:()->Unit) {
    AlertDialog(onDismissRequest=onDismiss,title={Text(title)},text={
        Column(Modifier.fillMaxWidth().heightIn(max=360.dp).verticalScroll(rememberScrollState())){Text(description)}
    },confirmButton={TextButton(onClick=onConfirm,modifier=Modifier.heightIn(min=UiMetrics.TOUCH.dp)){Text("Confirm")}},
        dismissButton={TextButton(onClick=onDismiss,modifier=Modifier.heightIn(min=UiMetrics.TOUCH.dp)){Text("Cancel")}})
}

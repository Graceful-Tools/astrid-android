package com.gracefultools.astrid.ui.sidebar

import com.gracefultools.astrid.ui.theme.SidebarShapes
import com.gracefultools.astrid.ui.theme.PaneWidth
import com.gracefultools.astrid.ui.theme.FrameSize
import com.gracefultools.astrid.ui.theme.AvatarSize
import com.gracefultools.astrid.ui.theme.DotSize
import com.gracefultools.astrid.ui.theme.IosTypeSize
import com.gracefultools.astrid.ui.theme.AccountCardShapes
import androidx.compose.ui.graphics.RectangleShape
import com.gracefultools.astrid.ui.theme.TouchSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.gracefultools.astrid.R
import com.gracefultools.astrid.model.ListSummary
import com.gracefultools.astrid.ui.common.AstridTextButton
import com.gracefultools.astrid.ui.common.Avatar
import com.gracefultools.astrid.ui.common.initialsOf
import com.gracefultools.astrid.ui.tasks.parseColor
import com.gracefultools.astrid.ui.theme.AstridTheme
import com.gracefultools.astrid.ui.theme.Radius
import com.gracefultools.astrid.ui.theme.Spacing
import com.gracefultools.astrid.ui.theme.TextStyles
import com.gracefultools.astrid.ui.theme.IconSize
import com.gracefultools.astrid.ui.theme.CircleSize
import com.gracefultools.astrid.ui.theme.Gap
import com.gracefultools.astrid.ui.theme.AstridShadows
import com.gracefultools.astrid.ui.theme.shadow

/** iOS SidebarBrandHeader: the logo column every row's icon centres in, and the gap after it. */
private val LogoColumn = FrameSize.sidebarLogoColumn
private val LogoGap = Spacing.s8

/**
 * iOS's sidebar, as a navigation drawer (AATD-39): the brand header with search, My Tasks, Favorites,
 * Lists (Add List first), and the floating account card at the foot — avatar and name to Profile,
 * the gear to Settings. On the theme's own background, about 85% of a phone's width.
 */
@Composable
fun SidebarDrawer(
    state: SidebarState,
    onSelect: (ListSummary) -> Unit,
    onSettings: () -> Unit,
    onCreate: (String) -> Unit = {},
    onSearch: () -> Unit = {},
    onProfile: () -> Unit = {},
    onToggleFavorite: (ListSummary) -> Unit = {},
    onAddList: (() -> Unit)? = null,
    /** A public list from the two featured sections (AATD-46). */
    onSelectPublic: (com.gracefultools.astrid.ui.publiclists.PublicListSummary) -> Unit = {},
    /** "See all … lists →": the Featured Lists browser. */
    onSeeAllPublic: () -> Unit = {},
    /** A public section's heading: hide or show it (core D79, ADEV-891). */
    onToggleSection: (SidebarSection) -> Unit = {},
    /** A project's name: its project view (ADEV-712). */
    onSelectProject: (SidebarProject) -> Unit = {},
    /** The bell: the inbox (ADEV-794). Null hides it. */
    onNotifications: (() -> Unit)? = null,
    /** What the bell's badge says, or null for no badge. */
    notificationsBadge: String? = null,
) {
    val colors = AstridTheme.colors
    val addingFallback = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    // Which projects show their lists, by id: the rows are rebuilt on every sidebar read, so an
    // expansion kept on a row would fold up under the reader whenever anything synced.
    val expanded = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(setOf<String>()) }
    val width = (LocalConfiguration.current.screenWidthDp * 0.85f).dp.coerceAtMost(PaneWidth.sidebarMax)
    ModalDrawerSheet(
        drawerContainerColor = colors.bgPrimary, drawerShape = RectangleShape,
        modifier = Modifier.widthIn(max = width).fillMaxHeight(),
    ) {
        Box(Modifier.fillMaxHeight().statusBarsPadding()) {
            Column(Modifier.fillMaxHeight()) {
                Group(Position.Only, Modifier.padding(top = Spacing.s8)) { BrandHeader(onSearch, onNotifications, notificationsBadge) }
                LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = Gap.floatingClearance)) {
                    state.myTasks?.let { mine ->
                        item { Group(Position.Only) { MyTasksEntry(mine, state.selectedId == mine.id, state.counts[mine.id] ?: 0) { onSelect(mine) } } }
                    }
                    if (state.favorites.isNotEmpty()) {
                        item { Section(stringResource(R.string.navigation_favorites)) }
                        itemsIndexed(state.favorites, key = { _, it -> "f" + it.id }) { index, list ->
                            Group(Position.of(index, state.favorites.size)) {
                                Entry(list, state.selectedId == list.id, state.counts[list.id], state.images[list.id], state.showListImages, { onSelect(list) }, { onToggleFavorite(list) })
                            }
                        }
                    }
                    item { Section(stringResource(R.string.navigation_lists)) }
                    item { Group(if (state.lists.isEmpty()) Position.Only else Position.First) { AddListEntry { onAddList?.invoke() ?: run { addingFallback.value = true } } } }
                    itemsIndexed(state.lists, key = { _, it -> "l" + it.id }) { index, list ->
                        Group(if (index == state.lists.lastIndex) Position.Last else Position.Middle) {
                            Entry(list, state.selectedId == list.id, state.counts[list.id], state.images[list.id], state.showListImages, { onSelect(list) }, { onToggleFavorite(list) })
                        }
                    }
                    // The core's Projects section (AWTD-1681): none when it draws none. A project's
                    // name opens its project view; the chevron shows its lists (spec rule 10).
                    if (state.projects.isNotEmpty()) {
                        item { Section(stringResource(R.string.navigation_projects)) }
                        state.projects.forEachIndexed { index, project ->
                            val open = project.id in expanded.value
                            val last = index == state.projects.lastIndex
                            item(key = "p" + project.id) {
                                Group(Position.of(index, state.projects.size).takeIf { !open || project.lists.isEmpty() } ?: if (index == 0) Position.First else Position.Middle) {
                                    ProjectEntry(
                                        project, selected = state.selectedProjectId == project.id, open = open,
                                        onOpen = { onSelectProject(project) },
                                        onToggle = { expanded.value = if (open) expanded.value - project.id else expanded.value + project.id },
                                    )
                                }
                            }
                            if (open) itemsIndexed(project.lists, key = { _, it -> "p" + project.id + ":" + it.id }) { at, list ->
                                Group(if (last && at == project.lists.lastIndex) Position.Last else Position.Middle) {
                                    Box(Modifier.padding(start = Spacing.s16)) {
                                        Entry(list, state.selectedProjectId == null && state.selectedId == list.id, state.counts[list.id], state.images[list.id], state.showListImages, { onSelect(list) }, null)
                                    }
                                }
                            }
                        }
                    }
                    publicSection(
                        "pc", SidebarSection.PUBLIC_SHARED_LISTS, R.string.navigation_public_shared_lists, R.string.navigation_see_all_collaborative,
                        state.collaborativeLists, state, onSelectPublic, onSeeAllPublic, onToggleSection,
                    )
                    publicSection(
                        "ps", SidebarSection.PUBLIC_LISTS, R.string.navigation_public_lists, R.string.navigation_see_all_suggested,
                        state.suggestedLists, state, onSelectPublic, onSeeAllPublic, onToggleSection,
                    )
                }
            }
            AccountCard(state.user, onProfile, onSettings, Modifier.align(Alignment.BottomCenter))
        }
    }
    if (addingFallback.value) CreateListDialog(onDismiss = { addingFallback.value = false }) { addingFallback.value = false; onCreate(it) }
}

/**
 * iOS's featuredCollaborativeSection / featuredSuggestedSection: one card holding an uppercase
 * caption header, at most two lists, then "See all … lists →" in accent when there are more.
 * The heading hides and shows the rest (core D79): the whole row is the toggle, the chevron leads.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.publicSection(
    key: String,
    id: SidebarSection,
    title: Int,
    seeAll: Int,
    section: List<com.gracefultools.astrid.ui.publiclists.PublicListSummary>,
    state: SidebarState,
    onSelect: (com.gracefultools.astrid.ui.publiclists.PublicListSummary) -> Unit,
    onSeeAll: () -> Unit,
    onToggle: (SidebarSection) -> Unit,
) {
    if (section.isEmpty()) return
    val hidden = id in state.hiddenSections
    val shown = com.gracefultools.astrid.ui.publiclists.PublicListSections.sidebarRows(section)
    val more = com.gracefultools.astrid.ui.publiclists.PublicListSections.hasMore(section)
    item(key = "$key-header") {
        Group(if (hidden) Position.Only else Position.First) {
            PublicSectionHeading(stringResource(title), id, hidden) { onToggle(id) }
        }
    }
    if (hidden) return
    itemsIndexed(shown, key = { _, it -> "$key-" + it.id }) { index, list ->
        Group(if (!more && index == shown.lastIndex) Position.Last else Position.Middle) {
            val summary = list.asListSummary()
            Entry(summary, state.selectedId == list.id, list.taskCount, state.images[list.id], state.showListImages, { onSelect(list) }, null)
        }
    }
    if (more) item(key = "$key-more") {
        Group(Position.Last) {
            Text(
                stringResource(seeAll), style = TextStyles.caption, color = AstridTheme.colors.accentInk,
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.s8).clip(RoundedCornerShape(Radius.medium))
                    .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onSeeAll)
                    .testTag("sidebar:$key-see-all").padding(start = Spacing.s12, top = Gap.s13, bottom = Gap.s13),
            )
        }
    }
}

/**
 * A public section's heading as its own hide/show toggle (core D79 §2, §6): the project chevron,
 * leading, right when hidden and down when shown. TalkBack hears "Hide {section}" or "Show
 * {section}", with a state of expanded or collapsed.
 */
@Composable
private fun PublicSectionHeading(title: String, id: SidebarSection, hidden: Boolean, onToggle: () -> Unit) {
    val colors = AstridTheme.colors
    val label = stringResource(if (hidden) R.string.navigation_show_section else R.string.navigation_hide_section, title)
    val stateWords = stringResource(if (hidden) R.string.navigation_section_collapsed else R.string.navigation_section_expanded)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.s8).clip(RoundedCornerShape(Radius.medium))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onToggle)
            .testTag("sidebar:section-toggle:${id.key}")
            .semantics {
                contentDescription = label
                stateDescription = stateWords
                heading()
                if (hidden) expand { onToggle(); true } else collapse { onToggle(); true }
            }
            .padding(start = Spacing.s4, end = Spacing.s12, top = Spacing.s4, bottom = Spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (hidden) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.Filled.KeyboardArrowDown, null,
            tint = colors.textMuted, modifier = Modifier.size(IconSize.tab),
        )
        Text(title.uppercase(), style = TextStyles.caption, color = colors.textSecondary)
    }
}

@Composable
private fun CreateListDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lists_new_list)) },
        text = { androidx.compose.material3.OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.lists_new_name)) }, singleLine = true) },
        confirmButton = { AstridTextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.lists_create)) } },
        dismissButton = { AstridTextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

/** iOS SidebarBrandHeader: the character (28.8, radius 6), the lowercase wordmark (21.6 semibold), search. */
@Composable
private fun BrandHeader(onSearch: () -> Unit, onNotifications: (() -> Unit)?, badge: String?) {
    val colors = AstridTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(start = Spacing.s16, end = Spacing.s8, top = Spacing.s4, bottom = Spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.astrid_character), null, Modifier.size(LogoColumn).clip(RoundedCornerShape(Radius.small)))
        Spacer(Modifier.width(LogoGap))
        Text(
            stringResource(R.string.brand_wordmark), fontSize = IosTypeSize.wordmark, fontWeight = FontWeight.SemiBold, color = colors.textPrimary,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (onNotifications != null) NotificationsBell(onNotifications, badge)
        Icon(
            Icons.Outlined.Search, stringResource(R.string.navigation_search), tint = colors.textPrimary,
            modifier = Modifier.size(CircleSize.lg).clip(CircleShape).clickable(onClick = onSearch).padding(Spacing.s8).testTag("sidebar:search"),
        )
    }
}

/**
 * The inbox's bell beside the magnifier (ADEV-794), with the unread count as a badge. TalkBack
 * reads "Notifications" and the count.
 */
@Composable
private fun NotificationsBell(onClick: () -> Unit, badge: String?) {
    val colors = AstridTheme.colors
    val label = stringResource(R.string.notifications_title)
    val spoken = if (badge == null) label else "$label, $badge"
    androidx.compose.material3.BadgedBox(
        badge = {
            if (badge != null) androidx.compose.material3.Badge(containerColor = colors.accent, contentColor = colors.onFill) {
                Text(badge, modifier = Modifier.testTag("sidebar:notificationsBadge"))
            }
        },
        modifier = Modifier.size(CircleSize.lg).clip(CircleShape).clickable(onClick = onClick).padding(Spacing.s8)
            .testTag("sidebar:notifications").semantics(mergeDescendants = true) { contentDescription = spoken },
    ) {
        Icon(Icons.Outlined.Notifications, null, tint = colors.textPrimary)
    }
}

/** Where a row sits in its group: the card's corners round only at its ends, dividers between. */
private enum class Position {
    First, Middle, Last, Only;
    companion object { fun of(index: Int, size: Int) = when { size == 1 -> Only; index == 0 -> First; index == size - 1 -> Last; else -> Middle } }
}

/**
 * iOS 26's sidebar: each group is a rounded card (white on Ocean and Light, headerBg on Dark),
 * inset 12 from the edges, its rows divided by a hairline that starts after the icon column.
 */
@Composable
private fun Group(position: Position, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val colors = AstridTheme.colors
    val r = SidebarShapes.groupRadius
    val shape = when (position) {
        Position.Only -> RoundedCornerShape(r)
        Position.First -> RoundedCornerShape(topStart = r, topEnd = r)
        Position.Last -> RoundedCornerShape(bottomStart = r, bottomEnd = r)
        Position.Middle -> RectangleShape
    }
    Column(
        modifier.padding(horizontal = Spacing.s12).padding(bottom = if (position == Position.Only || position == Position.Last) Spacing.s12 else 0.dp)
            .fillMaxWidth().clip(shape).background(colors.floating)
            .padding(top = if (position == Position.Only || position == Position.First) Gap.s6 else 0.dp,
                bottom = if (position == Position.Only || position == Position.Last) Gap.s6 else 0.dp),
    ) {
        if (position == Position.Middle || position == Position.Last) {
            androidx.compose.material3.HorizontalDivider(Modifier.padding(start = Gap.sidebarDividerInset, end = Spacing.s16), color = colors.divider)
        }
        content()
    }
}

/** Title-case, as iOS's sidebar list style draws "Favorites" and "Lists". */
@Composable
private fun Section(title: String) {
    Text(
        title, style = TextStyles.headline, color = AstridTheme.colors.textSecondary,
        modifier = Modifier.padding(start = Gap.s28, top = Spacing.s8, bottom = Spacing.s8).semantics { heading() },
    )
}

/** A sidebar row: iOS's ListRowButtonStyle — accent at 0.1 when selected, a 0.98 press. */
@Composable
private fun RowShell(
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val colors = AstridTheme.colors
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.s8, vertical = Gap.s1)
            .clip(RoundedCornerShape(Radius.medium))
            .background(if (selected) (if (colors.isDark) colors.bgTertiary else colors.accent.copy(alpha = 0.1f)) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag(tag)
            .semantics { this.selected = selected }
            .padding(start = Spacing.s12, end = Spacing.s4, top = Gap.s13, bottom = Gap.s13),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LogoGap),
        content = content,
    )
}

/** iOS's My Tasks row: an accent dot, the name, the filter glyph, and the count capsule — always. */
@Composable
private fun MyTasksEntry(list: ListSummary, selected: Boolean, count: Int, onClick: () -> Unit) {
    val colors = AstridTheme.colors
    RowShell(selected, "sidebar:${list.id}", onClick) {
        Box(Modifier.width(LogoColumn), contentAlignment = Alignment.Center) { Box(Modifier.size(DotSize.accent).clip(CircleShape).background(colors.accent)) }
        Text(stringResource(R.string.navigation_my_tasks), style = TextStyles.body, color = colors.textPrimary, maxLines = 1, modifier = Modifier.weight(1f))
        Icon(Icons.Outlined.FilterList, null, tint = colors.textMuted, modifier = Modifier.size(IconSize.tab))
        CountCapsule(count)
    }
}

@Composable
private fun AddListEntry(onClick: () -> Unit) {
    val colors = AstridTheme.colors
    RowShell(false, "sidebar:add-list", onClick) {
        Box(Modifier.width(LogoColumn), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.AddCircle, null, tint = colors.accentInk, modifier = Modifier.size(IconSize.xl))
        }
        Text(stringResource(R.string.navigation_add_list), style = TextStyles.body, color = colors.accentInk, modifier = Modifier.weight(1f))
    }
}

/** iOS ListRowView: the list's picture (12, radius 2.4) in the logo column, name, privacy, count. Long press favourites. */
@Composable
private fun Entry(list: ListSummary, selected: Boolean, count: Int?, image: String?, showImages: Boolean, onClick: () -> Unit, onFavorite: (() -> Unit)?) {
    val colors = AstridTheme.colors
    val haptics = LocalHapticFeedback.current
    RowShell(selected, "sidebar:${list.id}", onClick, onLongClick = onFavorite?.let { { haptics.performHapticFeedback(HapticFeedbackType.LongPress); it() } }) {
        Box(Modifier.width(LogoColumn), contentAlignment = Alignment.Center) {
            if (showImages) ListPicture(list, image, IconSize.xs)
            else Icon(Icons.Filled.Tag, null, tint = parseColor(list.color), modifier = Modifier.size(IconSize.xs))
        }
        Text(list.name, style = TextStyles.body, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        when (list.privacy) {
            "PUBLIC" -> Icon(Icons.Outlined.Public, stringResource(R.string.lists_privacy_public), tint = colors.accentInk, modifier = Modifier.size(IconSize.chip))
            "SHARED" -> Icon(Icons.Filled.People, stringResource(R.string.lists_privacy_shared), tint = AstridTheme.colors.successInk, modifier = Modifier.size(IconSize.chip))
        }
        CountCapsule(count ?: list.taskCount ?: 0)
    }
}

/**
 * A project in the Projects section (ADEV-712): its colour, its name (which opens the project view)
 * and a chevron that shows or hides its lists. TalkBack hears the chevron as expanded or collapsed.
 */
@Composable
private fun ProjectEntry(project: SidebarProject, selected: Boolean, open: Boolean, onOpen: () -> Unit, onToggle: () -> Unit) {
    val colors = AstridTheme.colors
    val listsLabel = stringResource(R.string.navigation_lists)
    RowShell(selected, "sidebar:project:${project.id}", onOpen) {
        Box(Modifier.width(LogoColumn), contentAlignment = Alignment.Center) {
            Box(Modifier.size(DotSize.accent).clip(CircleShape).background(parseColor(project.color)))
        }
        Text(project.name, style = TextStyles.body, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (project.lists.isNotEmpty()) {
            Icon(
                if (open) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.textMuted,
                modifier = Modifier.size(IconSize.tab).clip(CircleShape)
                    .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onToggle)
                    .testTag("sidebar:project-toggle:${project.id}")
                    .semantics {
                        contentDescription = listsLabel
                        if (open) collapse { onToggle(); true } else expand { onToggle(); true }
                    },
            )
        }
    }
}

/**
 * iOS ListImageView: the list's own picture, else iOS's default icon for it — one of four, chosen by
 * a hash of the id so it never changes (ListImageHelper.getConsistentDefaultImage) — clipped to a
 * rounded square. Below 12 it is a dot of the list's colour.
 */
@Composable
fun ListPicture(list: ListSummary, image: String?, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val tint = parseColor(list.color)
    // A secure file the core fetched with the session is a path on this device: hand Coil a File,
    // which it reads as one (a bare path string is not reliably a file to it).
    val source: Any = image?.let { if (it.startsWith("/")) java.io.File(it) else it } ?: defaultListImage(list.id)
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.2f)).background(tint)) {
        AsyncImage(model = source, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
    }
}

/** iOS ListImageHelper.simpleHash → /icons/default_list_<0-3>.png on the API's host. */
fun defaultListImage(listId: String, base: String = com.gracefultools.astrid.Brand.baseUrl): String {
    if (listId.isEmpty()) return "$base/icons/default_list_0.png"
    // Swift's Int is 64-bit and its &- / &+ wrap: Kotlin's Long does the same, so the same id picks
    // the same picture on both.
    var hash = 0L
    for (ch in listId) hash = (hash shl 5) - hash + ch.code.toLong()
    return "$base/icons/default_list_${kotlin.math.abs(hash) % 4}.png"
}

/** iOS's count: callout, textSecondary, in a capsule of gray 0.1 (bgTertiary on Dark), shown at 0 too. */
@Composable
private fun CountCapsule(count: Int) {
    val colors = AstridTheme.colors
    Text(
        count.toString(), style = TextStyles.callout, color = colors.textSecondary,
        modifier = Modifier.clip(CircleShape).background(if (colors.isDark) colors.bgTertiary else colors.neutral.copy(alpha = 0.1f))
            .padding(horizontal = Spacing.s4 + Spacing.s2, vertical = Spacing.s4),
    )
}

/**
 * iOS's floating account card: 40 avatar and the name (to Profile), the gear (to Settings), on a
 * rounded-24 card inset 12 at the sides and 8 at the bottom.
 */
@Composable
private fun AccountCard(user: com.gracefultools.astrid.model.UserSummary?, onProfile: () -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val colors = AstridTheme.colors
    val shape = AccountCardShapes.card
    val settings = stringResource(R.string.navigation_settings)
    Row(
        modifier.navigationBarsPadding().padding(start = Spacing.s12, end = Spacing.s12, bottom = Spacing.s8).fillMaxWidth()
            .shadow(AstridShadows.accountCard, shape).clip(shape).background(colors.floating).padding(horizontal = Spacing.s8, vertical = Spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).clip(AccountCardShapes.profile).clickable(onClick = onProfile).testTag("sidebar:profile").padding(Spacing.s4),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
        ) {
            Avatar(user?.image, initialsOf(user?.name, user?.email), AvatarSize.xl)
            Text(user?.display ?: "", style = TextStyles.headline, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(
            Icons.Outlined.Settings, settings, tint = colors.textPrimary,
            modifier = Modifier.size(TouchSize.hitTarget).clip(CircleShape).clickable(onClick = onSettings).padding(Gap.s10).testTag("sidebar:settings"),
        )
    }
}

@Composable
fun SpacerH(h: Int) = Spacer(Modifier.height(h.dp))

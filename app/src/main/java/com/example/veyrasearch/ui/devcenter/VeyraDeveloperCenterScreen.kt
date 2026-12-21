package com.example.veyrasearch.ui.devcenter

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.veyrasearch.model.DeveloperGatewayUiState
import com.example.veyrasearch.ui.VeyraWrapRow
import kotlinx.coroutines.launch

@Composable
fun VeyraDeveloperCenterScreen(
    gatewayState: DeveloperGatewayUiState,
    isAuthenticated: Boolean,
    initialSection: DevCenterSection = DevCenterSection.OVERVIEW,
    playgroundClient: DeveloperPlaygroundClient = remember { DeveloperPlaygroundClient() },
    onCopy: (String, String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberDevCenterPalette()
    var activeSection by rememberSaveable(initialSection) { mutableStateOf(initialSection) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val contentListState = rememberLazyListState()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val filteredSections = remember(searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) DevCenterSection.entries
        else DevCenterSection.entries.filter {
            it.title.lowercase().contains(q) ||
                it.group.lowercase().contains(q) ||
                it.searchKeywords.contains(q)
        }
    }

    LaunchedEffect(activeSection) {
        contentListState.scrollToItem(0)
    }

    BackHandler {
        if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        } else {
            onClose()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .testTag("veyra_developer_center_screen")
    ) {
        val showLeftSidebar = maxWidth >= 600.dp
        val showRightToc = maxWidth >= 960.dp

        val mainContent: @Composable () -> Unit = {
            Column(modifier = Modifier.fillMaxSize()) {
                DevCenterTopBar(
                    palette = palette,
                    showMenuButton = !showLeftSidebar,
                    activeSection = activeSection,
                    onMenuClick = { scope.launch { drawerState.open() } },
                    onBack = onClose
                )

                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (showLeftSidebar) {
                        DevCenterSidebar(
                            palette = palette,
                            sections = filteredSections,
                            activeSection = activeSection,
                            searchQuery = searchQuery,
                            onSearchChange = { searchQuery = it },
                            onSelectSection = { activeSection = it },
                            modifier = Modifier
                                .width(248.dp)
                                .fillMaxHeight()
                        )
                        VerticalDivider(color = palette.border)
                    }

                    LazyColumn(
                        state = contentListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("dev_center_main_content"),
                        contentPadding = PaddingValues(
                            horizontal = if (showLeftSidebar) 24.dp else 16.dp,
                            vertical = 18.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        item(key = "breadcrumb") {
                            DevCenterBreadcrumb(palette = palette, section = activeSection)
                        }

                        if (!showRightToc) {
                            item(key = "mobile_toc") {
                                DevCenterInlineToc(palette = palette, section = activeSection)
                            }
                        }

                        item(key = "section_body_${activeSection.name}") {
                            Box(modifier = Modifier.fillMaxWidth().widthIn(max = 820.dp)) {
                                if (activeSection == DevCenterSection.PLAYGROUND) {
                                    DeveloperPlaygroundPanel(
                                        palette = palette,
                                        playgroundClient = playgroundClient,
                                        onCopy = onCopy
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                        DeveloperDocSectionBody(
                                            section = activeSection,
                                            palette = palette,
                                            gatewayState = gatewayState,
                                            isAuthenticated = isAuthenticated,
                                            onNavigateSection = { activeSection = it },
                                            onCopy = onCopy
                                        )
                                    }
                                }
                            }
                        }

                        item(key = "dev_center_footer") {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                HorizontalDivider(color = palette.border)
                                Text(
                                    text = "VEYRA Search API Developer Center • AURA COMMUNITY ACT",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary
                                )
                            }
                        }
                    }

                    if (showRightToc) {
                        VerticalDivider(color = palette.border)
                        DevCenterRightToc(
                            palette = palette,
                            section = activeSection,
                            onOpenPlayground = { activeSection = DevCenterSection.PLAYGROUND },
                            modifier = Modifier
                                .width(220.dp)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }

        if (showLeftSidebar) {
            mainContent()
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = palette.sidebarBg,
                        modifier = Modifier.width(292.dp).statusBarsPadding()
                    ) {
                        DevCenterSidebar(
                            palette = palette,
                            sections = filteredSections,
                            activeSection = activeSection,
                            searchQuery = searchQuery,
                            onSearchChange = { searchQuery = it },
                            onSelectSection = {
                                activeSection = it
                                scope.launch { drawerState.close() }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                },
                content = mainContent
            )
        }
    }
}

@Composable
private fun DevCenterTopBar(
    palette: DevCenterPalette,
    showMenuButton: Boolean,
    activeSection: DevCenterSection,
    onMenuClick: () -> Unit,
    onBack: () -> Unit
) {
    Surface(
        color = palette.surface,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .testTag("dev_center_top_bar")
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Profile", tint = palette.textPrimary)
                }
                if (showMenuButton) {
                    IconButton(
                        onClick = onMenuClick,
                        modifier = Modifier.size(48.dp).testTag("dev_center_menu_btn")
                    ) {
                        Icon(Icons.Default.Menu, contentDescription = "Open documentation menu", tint = palette.textPrimary)
                    }
                }
                Icon(Icons.Default.Code, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "VEYRA Developer Center",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Search API v1 • ${activeSection.title}",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(color = palette.border)
        }
    }
}

@Composable
private fun DevCenterSidebar(
    palette: DevCenterPalette,
    sections: List<DevCenterSection>,
    activeSection: DevCenterSection,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onSelectSection: (DevCenterSection) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(palette.sidebarBg)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Search docs...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("dev_center_search_input")
        )

        val grouped = remember(sections) { sections.groupBy { it.group } }
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            grouped.forEach { (groupName, groupItems) ->
                item(key = "grp_$groupName") {
                    Text(
                        text = groupName.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = palette.textSecondary,
                        modifier = Modifier.padding(start = 10.dp, top = 10.dp, bottom = 4.dp)
                    )
                }
                items(groupItems, key = { it.name }) { section ->
                    val selected = section == activeSection
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) palette.primaryContainer else palette.sidebarBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { onSelectSection(section) }
                            .testTag("dev_center_nav_${section.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = section.title,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (selected) palette.primary else palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DevCenterBreadcrumb(palette: DevCenterPalette, section: DevCenterSection) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Developer Center", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(14.dp))
        Text(section.group, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(14.dp))
        Text(section.title, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = palette.primary)
    }
}

@Composable
private fun DevCenterInlineToc(palette: DevCenterPalette, section: DevCenterSection) {
    VeyraWrapRow(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
        section.onThisPage.forEach { heading ->
            Surface(
                shape = RoundedCornerShape(50),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border)
            ) {
                Text(
                    text = heading,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun DevCenterRightToc(
    palette: DevCenterPalette,
    section: DevCenterSection,
    onOpenPlayground: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(palette.sidebarBg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "ON THIS PAGE",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = palette.textSecondary
        )
        section.onThisPage.forEach { heading ->
            Text(
                text = heading,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
        }
        if (section != DevCenterSection.PLAYGROUND) {
            HorizontalDivider(color = palette.border, modifier = Modifier.padding(top = 6.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = palette.primaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(onClick = onOpenPlayground)
            ) {
                Text(
                    text = "Open API Playground →",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                )
            }
        }
    }
}

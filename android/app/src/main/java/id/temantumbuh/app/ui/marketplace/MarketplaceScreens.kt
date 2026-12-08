package id.temantumbuh.app.ui.marketplace

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.userMessage
import id.temantumbuh.app.data.demo.DEMO_NO_SERVER_DOWNLOAD
import id.temantumbuh.app.data.demo.MaterialAccessView
import id.temantumbuh.app.data.demo.MergedLibraryItem
import id.temantumbuh.app.data.demo.MergedSubscription
import id.temantumbuh.app.domain.formatDate
import id.temantumbuh.app.domain.formatRupiah
import id.temantumbuh.app.domain.model.Category
import id.temantumbuh.app.domain.model.Material
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.ui.commerce.ContainerCommercePort
import id.temantumbuh.app.ui.common.NO_APP_FOR_LINK
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.startActivitySafely
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.theme.*
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.asString

/** Component-internal sizes of the Toko screens (not shared design tokens). */
private object StoreSize {
    val rowThumb = 72.dp
    val libraryThumb = 48.dp
    val cover = 150.dp
    val avatar = 32.dp
}

// ---------------------------------------------------------------- list (A-06)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarketplaceScreen(container: AppContainer, navigate: (String) -> Unit) {
    val vm = viewModel { MarketplaceViewModel(container.catalogRepository, ContainerOwnershipSource(container)) }
    val s by vm.state.collectAsStateWithLifecycle()
    // TT-030: owned materials are hidden; re-read ownership whenever the store is shown again (e.g. after a
    // checkout), so a verified purchase leaves the store and shows in Materi Saya.
    var resumed by remember { mutableStateOf(false) }
    suspend fun syncChildProfile() {
        val list = container.demo.children.load().getOrDefault(emptyList())
        val selId = container.demo.children.selectedId()
        val child = list.firstOrNull { it.profile.id == selId } ?: list.firstOrNull()
        vm.setChildProfile(child?.profile?.nickname, child?.profile?.learningNeeds.orEmpty())
    }
    LaunchedEffect(Unit) { syncChildProfile() }
    val scopeSync = rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (resumed) {
            vm.refreshOwnership()
            scopeSync.launch { syncChildProfile() }
        }
        resumed = true
    }
    val keyboard = LocalSoftwareKeyboardController.current
    // Category and sort are visible controls; the sheet holds price and subscription access.
    val chips = remember(s.filters, s.categories) {
        activeFilterChips(s.filters, s.categories).filter { it.key == FilterKey.PRICE || it.key == FilterKey.SUBSCRIPTION }
    }
    // Local simulated access on top of the server `access` (ADR 0017); recomputed when the demo store changes.
    val demoChanges by container.demo.changes.collectAsStateWithLifecycle()
    val accessById by produceState(emptyMap<String, MaterialAccessView>(), s.items, demoChanges) {
        value = if (container.demo.enabled && s.items.isNotEmpty()) container.demo.commerce.accessFor(s.items) else emptyMap()
    }
    LaunchedEffect(demoChanges) { if (demoChanges > 0) vm.refreshOwnership() }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = TtSpacing.s5, end = TtSpacing.s4, top = TtSpacing.s4, bottom = TtSpacing.s1),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.store_title), style = TtTypeA.screenTitle, modifier = Modifier.weight(1f).semantics { heading() })
            Surface(
                onClick = { navigate(Routes.LIBRARY) },
                shape = TtPillShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Row(
                    Modifier.heightIn(min = TtSize.chipHeight).padding(horizontal = TtSpacing.s3),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1),
                ) {
                    Icon(painterResource(R.drawable.ic_tt_library), contentDescription = null, modifier = Modifier.size(TtIconSize.sm))
                    Text(stringResource(R.string.library_title), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Column(Modifier.padding(horizontal = TtSpacing.s5), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            TtSearchField(s.query, vm::onQuery, stringResource(R.string.store_search), onSearch = { keyboard?.hide(); vm.searchNow() })
        }
        CategoryChips(s.categories, s.categoriesFailed, s.filters.categoryId, vm::setCategory, vm::loadCategories)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s1),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2),
        ) {
            Text(
                s.countText?.asString().orEmpty(), style = MaterialTheme.typography.bodySmall,
                color = TtTheme.colors.mutedText, modifier = Modifier.weight(1f),
            )
            FilterButton(chips.size, onClick = vm::openFilters)
            TtSortMenu(SORT_OPTIONS.map { TtOption(it.value, stringResource(it.label)) }, selected = s.filters.sort, onSelect = vm::setSort)
        }
        if (chips.isNotEmpty()) {
            FlowRow(
                Modifier.padding(horizontal = TtSpacing.s5),
                horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2),
                verticalArrangement = Arrangement.spacedBy(TtSpacing.s1),
            ) {
                chips.forEach { chip -> TtRemovableChip(chip.label.asString(), onRemove = { vm.removeFilter(chip.key) }) }
            }
        }
        HorizontalDivider(Modifier.padding(top = TtSpacing.s2), color = MaterialTheme.colorScheme.outlineVariant)
        if (s.offline) OfflineBanner()
        MarketplaceResults(s, vm, accessById, navigate, Modifier.weight(1f))
    }

    s.draft?.let { draft -> FilterSheet(draft, vm) }
}

/** Horizontally scrolling category chips ("Semua" + server categories). */
@Composable
private fun CategoryChips(categories: List<Category>, failed: Boolean, selected: String?, onSelect: (String?) -> Unit, onRetry: () -> Unit) {
    if (failed && categories.isEmpty()) {
        Box(Modifier.padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s2)) {
            TtBanner(stringResource(R.string.categories_failed), BadgeTone.WARNING, actionLabel = stringResource(R.string.action_retry), onAction = onRetry, live = true)
        }
        return
    }
    val categoryLabel = stringResource(R.string.filter_category)
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s2)
            .selectableGroup()
            .semantics { contentDescription = categoryLabel },
        horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2),
    ) {
        TtFilterChip(stringResource(R.string.filter_all), selected = selected == null, onClick = { onSelect(null) })
        categories.forEach { c -> TtFilterChip(c.name, selected = selected == c.id, onClick = { onSelect(c.id) }) }
    }
}

@Composable
private fun FilterButton(activeCount: Int, onClick: () -> Unit) {
    val a11y = if (activeCount > 0) stringResource(R.string.filter_a11y_active, activeCount) else stringResource(R.string.filter_a11y_none)
    val label = if (activeCount > 0) stringResource(R.string.filter_button_count, activeCount) else stringResource(R.string.filter_button)
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = if (activeCount > 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (activeCount > 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            if (activeCount > 0) TtBorderWidth.strong else TtBorderWidth.hairline,
            if (activeCount > 0) MaterialTheme.colorScheme.primary else TtTheme.colors.borderStrong,
        ),
        modifier = Modifier.semantics {
            contentDescription = a11y
        },
    ) {
        Row(Modifier.heightIn(min = TtSize.chipHeight).padding(horizontal = TtSpacing.s3), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_tt_tune), contentDescription = null, modifier = Modifier.size(TtIconSize.md))
            Spacer(Modifier.width(TtSpacing.s1))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun MarketplaceResults(
    s: MarketState,
    vm: MarketplaceViewModel,
    accessById: Map<String, MaterialAccessView>,
    navigate: (String) -> Unit,
    modifier: Modifier,
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
            last >= listState.layoutInfo.totalItemsCount - 4
        }
    }
    // Keyed on the item count too: if the list is still near its end after a page arrives (large font
    // scale), the next page is requested instead of the pagination stalling.
    LaunchedEffect(nearEnd, s.items.size, s.visibleItems.size) { if (nearEnd) vm.loadMore() }
    // New search / filters: back to the top of the list.
    LaunchedEffect(s.query, s.filters) { if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(0) }

    val loadingLabel = stringResource(R.string.store_loading)
    val loadingMoreLabel = stringResource(R.string.store_loading_more)
    Box(modifier.fillMaxWidth()) {
        when {
            s.visibleItems.isEmpty() && s.loading -> SkeletonList(Modifier.semantics(mergeDescendants = true) { contentDescription = loadingLabel }, count = 4)
            s.items.isEmpty() && s.error != null -> ErrorView(s.error.asString(), s.offline, vm::retry)
            s.allOwned -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                // TT-030: everything that matches is already owned.
                EmptyView(
                    stringResource(if (s.hasCriteria) R.string.store_all_owned_match else R.string.store_all_owned),
                    description = stringResource(R.string.store_all_owned_body),
                    actionLabel = stringResource(R.string.open_my_materials), onAction = { navigate(Routes.LIBRARY) }, icon = Icons.Filled.CheckCircle,
                )
            }
            s.isEmpty -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                if (s.hasCriteria) {
                    EmptyView(
                        stringResource(R.string.store_not_found),
                        description = stringResource(R.string.store_not_found_body),
                        actionLabel = stringResource(R.string.filter_clear), onAction = vm::resetAll, icon = Icons.Filled.Search,
                    )
                } else {
                    EmptyView(stringResource(R.string.store_empty), description = stringResource(R.string.store_empty_body))
                }
            }
            else -> ContentWidth(Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = TtSpacing.s5, end = TtSpacing.s5, top = TtSpacing.s3, bottom = TtSpacing.s5),
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.cardGap),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(s.visibleItems, key = { it.id }) { m ->
                        val recommendedFor = s.childName?.takeIf { s.childNeeds.isNotEmpty() && matchesChildNeeds(m, s.childNeeds) }
                        MaterialRow(m, accessKind(m, accessById[m.id]), recommendedFor = recommendedFor) { navigate(Routes.material(m.id)) }
                    }
                    if (s.loading) {
                        item(key = "loading") {
                            Box(Modifier.fillMaxWidth().padding(TtSpacing.s4).semantics { contentDescription = loadingMoreLabel }, contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                    s.error?.let { msg ->
                        item(key = "error") { TtBanner(msg.asString(), BadgeTone.ERROR, actionLabel = stringResource(R.string.action_retry), onAction = vm::retry, live = true) }
                    }
                }
            }
        }
    }
}

/** Price and subscription access (the server filters); category and sort are on the screen itself. */
@Composable
private fun FilterSheet(draft: FilterDraft, vm: MarketplaceViewModel) {
    val focus = LocalFocusManager.current
    TtBottomSheet(
        title = stringResource(R.string.filter_sheet_title),
        onDismiss = vm::closeFilters,
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3), verticalAlignment = Alignment.CenterVertically) {
                TtSecondaryButton(
                    stringResource(R.string.action_reset), onClick = { vm.editDraft { it.copy(minText = "", maxText = "", subscriptionOnly = false) } },
                    modifier = Modifier.weight(1f), enabled = draft.minText.isNotEmpty() || draft.maxText.isNotEmpty() || draft.subscriptionOnly,
                )
                TtPrimaryButton(stringResource(R.string.action_apply), onClick = vm::applyDraft, modifier = Modifier.weight(1f), enabled = draft.priceError == null)
            }
        },
    ) {
        TtSectionLabel(stringResource(R.string.price_range), Modifier.padding(top = TtSpacing.s4, bottom = TtSpacing.s2))
        Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            TtTextField(
                draft.minText, { v -> vm.editDraft { it.copy(minText = sanitizePriceInput(v)) } }, stringResource(R.string.price_min),
                helper = stringResource(R.string.price_unbounded_hint),
                keyboardType = KeyboardType.Number, imeAction = ImeAction.Next,
                keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
            )
            TtTextField(
                draft.maxText, { v -> vm.editDraft { it.copy(maxText = sanitizePriceInput(v)) } }, stringResource(R.string.price_max),
                helper = stringResource(R.string.price_unbounded_hint), error = draft.priceError?.asString(),
                keyboardType = KeyboardType.Number, imeAction = ImeAction.Done,
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            )
        }
        TtSectionLabel(stringResource(R.string.access_section), Modifier.padding(top = TtSpacing.s4, bottom = TtSpacing.s1))
        TtSwitchRow(
            stringResource(R.string.ownership_subscription),
            checked = draft.subscriptionOnly,
            onCheckedChange = { on -> vm.editDraft { it.copy(subscriptionOnly = on) } },
            description = stringResource(R.string.filter_subscription_desc),
        )
        Spacer(Modifier.height(TtSpacing.s4))
    }
}

/** TT-042: credential-free loader for covers, provided by the nav graph. Null in previews and tests. */
val LocalPublicMedia = androidx.compose.runtime.staticCompositionLocalOf<id.temantumbuh.app.data.repository.PublicMedia?> { null }

/** The material cover from the server, or null while loading / when there is none. */
@Composable
private fun rememberCover(url: String?): android.graphics.Bitmap? {
    val media = LocalPublicMedia.current
    val bmp by androidx.compose.runtime.produceState(url?.let { media?.cached(it) }, url, media) {
        if (url != null && media != null && value == null) value = media.image(url)
    }
    return bmp
}

/** Square thumbnail: the cover when there is one, else category colour + material-type icon (decorative). */
@Composable
private fun MaterialThumb(m: Material, size: androidx.compose.ui.unit.Dp, showType: Boolean = true) {
    val (bg, fg) = placeholderColors(placeholderIndex(m.category?.id ?: m.id, PLACEHOLDER_PALETTE_SIZE))
    val cover = rememberCover(m.coverUrl)
    if (cover != null) {
        Box(Modifier.size(size).clip(MaterialTheme.shapes.medium).background(bg).clearAndSetSemantics { }) {
            androidx.compose.foundation.Image(cover.asImageBitmap(), contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (showType) {
                Text(
                    materialTypeLabel(m.materialType).asString(), style = MaterialTheme.typography.labelSmall, color = fg,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(TtSpacing.s1)
                        .background(MaterialTheme.colorScheme.surface, TtPillShape).padding(horizontal = TtSpacing.s2),
                )
            }
        }
        return
    }
    Column(
        Modifier.size(size).background(bg, MaterialTheme.shapes.medium).clearAndSetSemantics { },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        MaterialTypeIcon(m.materialType, tint = fg, modifier = Modifier.size(if (showType) 26.dp else 24.dp))
        if (showType) {
            Spacer(Modifier.height(TtSpacing.s1 / 2))
            Text(materialTypeLabel(m.materialType).asString(), style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1)
        }
    }
}

/** Crisp vector icon matching the material type (VIDEO, PDF, WORKSHEET, AUDIO, IMAGE). */
@Composable
private fun MaterialTypeIcon(type: String, tint: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = (w * 0.09f).coerceAtLeast(2f), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        when (type.uppercase()) {
            "VIDEO" -> {
                drawCircle(tint.copy(alpha = 0.16f), radius = w * 0.48f)
                drawCircle(tint, radius = w * 0.44f, style = stroke)
                val tri = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.40f, h * 0.30f)
                    lineTo(w * 0.72f, h * 0.50f)
                    lineTo(w * 0.40f, h * 0.70f)
                    close()
                }
                drawPath(tri, tint)
            }
            "AUDIO" -> {
                drawCircle(tint, radius = w * 0.13f, center = androidx.compose.ui.geometry.Offset(w * 0.30f, h * 0.72f))
                drawCircle(tint, radius = w * 0.13f, center = androidx.compose.ui.geometry.Offset(w * 0.70f, h * 0.64f))
                drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.41f, h * 0.70f), androidx.compose.ui.geometry.Offset(w * 0.41f, h * 0.24f), stroke.width, androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.81f, h * 0.62f), androidx.compose.ui.geometry.Offset(w * 0.81f, h * 0.18f), stroke.width, androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.41f, h * 0.24f), androidx.compose.ui.geometry.Offset(w * 0.81f, h * 0.18f), stroke.width * 1.3f, androidx.compose.ui.graphics.StrokeCap.Round)
            }
            "IMAGE" -> {
                val r = androidx.compose.ui.geometry.CornerRadius(w * 0.14f)
                drawRoundRect(tint.copy(alpha = 0.14f), androidx.compose.ui.geometry.Offset(w * 0.12f, h * 0.18f), androidx.compose.ui.geometry.Size(w * 0.76f, h * 0.64f), r)
                drawRoundRect(tint, androidx.compose.ui.geometry.Offset(w * 0.12f, h * 0.18f), androidx.compose.ui.geometry.Size(w * 0.76f, h * 0.64f), r, style = stroke)
                drawCircle(tint, radius = w * 0.08f, center = androidx.compose.ui.geometry.Offset(w * 0.34f, h * 0.38f))
                val mtn = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.20f, h * 0.74f)
                    lineTo(w * 0.44f, h * 0.50f)
                    lineTo(w * 0.58f, h * 0.62f)
                    lineTo(w * 0.70f, h * 0.48f)
                    lineTo(w * 0.82f, h * 0.74f)
                }
                drawPath(mtn, tint, style = stroke)
            }
            else -> {
                // PDF / WORKSHEET: clean document page with folded corner and text lines.
                val doc = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.20f, h * 0.12f)
                    lineTo(w * 0.60f, h * 0.12f)
                    lineTo(w * 0.80f, h * 0.32f)
                    lineTo(w * 0.80f, h * 0.88f)
                    lineTo(w * 0.20f, h * 0.88f)
                    close()
                }
                drawPath(doc, tint.copy(alpha = 0.14f))
                drawPath(doc, tint, style = stroke)
                drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.33f, h * 0.48f), androidx.compose.ui.geometry.Offset(w * 0.67f, h * 0.48f), stroke.width, androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.33f, h * 0.64f), androidx.compose.ui.geometry.Offset(w * 0.60f, h * 0.64f), stroke.width, androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
    }
}

/** Marketplace row (A-06): thumbnail, title, teacher · language, price and access tags. One touch target. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MaterialRow(m: Material, kind: MaterialAccessKind, recommendedFor: String? = null, onClick: () -> Unit) {
    val accessTag = accessTagLabel(kind)?.asString()
    val subTag = m.subscriptionEligible && m.price > 0
    val subLabel = stringResource(R.string.ownership_subscription)
    val rowMeta = materialRowMeta(m).asString()
    val price = priceLabel(m).asString()
    val a11y = listOfNotNull(
        m.title, rowMeta, price,
        if (subTag) subLabel else null, accessTag,
        if (kind.isSimulated) stringResource(R.string.demo_simulated_tag_a11y) else null,
    ).joinToString(", ")
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = a11y },
    ) {
        Row(Modifier.padding(TtSpacing.s3), horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            MaterialThumb(m, StoreSize.rowThumb)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1 / 2)) {
                Text(m.title, style = TtTypeA.rowTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(rowMeta, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(TtSpacing.s1))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2),
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.s1),
                ) {
                    Text(price, style = TtTypeA.rowTitle, modifier = Modifier.align(Alignment.CenterVertically))
                    if (recommendedFor != null) TtStatusTag(stringResource(R.string.store_recommended_for, recommendedFor), BadgeTone.INFO, Modifier.align(Alignment.CenterVertically))
                    if (subTag) TtStatusTag(subLabel, BadgeTone.NEUTRAL, Modifier.align(Alignment.CenterVertically))
                    if (accessTag != null) TtStatusTag(accessTag, BadgeTone.SUCCESS, Modifier.align(Alignment.CenterVertically))
                    if (kind.isSimulated) TtSimulatedTag(Modifier.align(Alignment.CenterVertically))
                }
            }
        }
    }
}

/** Product card for a material: placeholder cover, server price and ownership (`access`). */
@Composable
fun MaterialCard(m: Material, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TtProductCard(
        title = m.title,
        priceText = priceLabel(m).asString(),
        onClick = onClick,
        modifier = modifier,
        subtitle = m.teacher?.name,
        meta = materialMeta(m).asString(),
        ownership = ownershipOf(m.access),
        placeholderKey = m.category?.id ?: m.id,
    )
}

/**
 * Downloads the MAIN file and opens it inside the app: PDFs in the view-only viewer, video and audio in the
 * player (TT-042); both block screenshots. Other types open in another app.
 */
suspend fun downloadAndOpen(
    container: AppContainer,
    context: Context,
    materialId: String,
    title: String,
    coverUrl: String? = null,
    navigate: ((String) -> Unit)? = null,
): UiText? =
    container.materialDownloader.download(materialId, title).fold(
        onSuccess = { downloaded -> openInApp(container, context, downloaded, title, coverUrl, navigate) },
        onFailure = { e -> e.userMessage },
    )

/** Free preview, same in-app viewers (TT-042). */
suspend fun previewAndOpen(container: AppContainer, context: Context, m: Material, navigate: (String) -> Unit): UiText? =
    container.publicMedia.preview(m.id).fold(
        onSuccess = { d -> openInApp(container, context, d, context.getString(R.string.material_preview_title, m.title), m.coverUrl, navigate) },
        onFailure = { e -> e.userMessage },
    )

private fun openInApp(
    container: AppContainer,
    context: Context,
    d: id.temantumbuh.app.data.repository.MaterialDownloader.Downloaded,
    title: String,
    coverUrl: String?,
    navigate: ((String) -> Unit)?,
): UiText? {
    val ext = d.file.extension.lowercase()
    return when {
        navigate != null && (d.mimeType.equals("application/pdf", true) || ext == "pdf") -> { navigate(Routes.materialPdf(d.file.name, title)); null }
        navigate != null && (ext == "mp4" || ext == "mp3") -> { navigate(Routes.materialMedia(d.file.name, title, coverUrl)); null }
        else -> container.materialDownloader.open(context, d)
    }
}

// ---------------------------------------------------------------- detail (A-07)

@Composable
fun MaterialDetailScreen(container: AppContainer, id: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel(key = "material-$id") { MaterialDetailViewModel(id, ContainerCommercePort(container)) }
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    var previewLoading by remember { mutableStateOf(false) }
    var downloadError by remember { mutableStateOf<UiText?>(null) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var first by remember { mutableStateOf(true) }
    // Back from a checkout (real or simulated): show the new access.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (first) first = false else vm.refresh() }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.material_detail_title), onBack = onBack)
        when (val st = s.material) {
            UiState.Loading -> DetailSkeleton()
            is UiState.Error -> ErrorView(st.message.asString(), st.offline, vm::load)
            is UiState.Success -> {
                val m = st.data
                val kind = s.kind
                val options = if (kind == MaterialAccessKind.NONE) {
                    purchaseOptions(m, if (s.hasActiveSubscription) null else s.monthlyPlan)
                } else {
                    emptyList()
                }
                val choice = options.getOrNull(selected.coerceIn(0, (options.size - 1).coerceAtLeast(0)))
                if (st.offline) OfflineBanner()
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    ContentWidth(Modifier.padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s2)) {
                        DetailCover(m)
                        Spacer(Modifier.height(TtSpacing.s3))
                        Text(m.title, style = TtTypeA.pageTitle, modifier = Modifier.semantics { heading() })
                        m.teacher?.let { t -> TeacherLink(t.name) { navigate(Routes.teacher(t.id)) } }
                        Spacer(Modifier.height(TtSpacing.s2))
                        DetailFacts(m)
                        Spacer(Modifier.height(TtSpacing.s4))
                        Text(stringResource(R.string.material_about_title), style = TtTypeA.tileTitle, modifier = Modifier.semantics { heading() })
                        Spacer(Modifier.height(TtSpacing.s1))
                        Text(
                            m.description.ifBlank {
                                stringResource(
                                    R.string.material_summary_fallback,
                                    materialTypeLabel(m.materialType).asString().lowercase(),
                                    m.category?.name ?: stringResource(R.string.app_name),
                                )
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(TtSpacing.s4))
                        ContentsCard(m, previewLoading) {
                            previewLoading = true; downloadError = null
                            scope.launch {
                                downloadError = previewAndOpen(container, context, m, navigate)
                                previewLoading = false
                            }
                        }
                        Spacer(Modifier.height(TtSpacing.s5))
                        AccessSection(m, kind, options, choice, s.demoEnabled, onSelect = { selected = it }, navigate = navigate)
                        Spacer(Modifier.height(TtSpacing.s4))
                    }
                }
                // Download/open failure sits right above the sticky action bar that triggered it.
                downloadError?.let {
                    Box(Modifier.fillMaxWidth().padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s2)) {
                        ErrorBanner(it, onDismiss = { downloadError = null })
                    }
                }
                DetailActionBar(m, kind, choice, downloading, s.demoEnabled) {
                    when {
                        kind.canDownload -> {
                            downloading = true; downloadError = null
                            scope.launch {
                                downloadError = downloadAndOpen(container, context, m.id, m.title, m.coverUrl, navigate)
                                downloading = false
                            }
                        }
                        kind == MaterialAccessKind.SIMULATED_OWNED -> navigate(Routes.LIBRARY)
                        kind == MaterialAccessKind.SIMULATED_SUBSCRIPTION -> navigate(Routes.SUBSCRIPTION)
                        choice != null -> navigate(choice.route)
                        detailCta(m) == DetailCta.SUBSCRIBE_ONLY -> navigate(Routes.SUBSCRIPTION)
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailCover(m: Material) {
    val (bg, fg) = placeholderColors(placeholderIndex(m.category?.id ?: m.id, PLACEHOLDER_PALETTE_SIZE))
    val cover = rememberCover(m.coverUrl)
    Box(
        Modifier.fillMaxWidth().then(if (cover != null) Modifier.aspectRatio(4f / 3f) else Modifier.height(StoreSize.cover))
            .clip(MaterialTheme.shapes.large).background(bg),
    ) {
        if (cover != null) {
            androidx.compose.foundation.Image(
                cover.asImageBitmap(), contentDescription = stringResource(R.string.material_cover_cd, m.title),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.matchParentSize(),
            )
        } else androidx.compose.foundation.Canvas(Modifier.matchParentSize().clearAndSetSemantics { }) {
            drawCircle(fg.copy(alpha = 0.08f), radius = size.height * 0.55f, center = androidx.compose.ui.geometry.Offset(size.width * 0.88f, size.height * 0.22f))
            drawCircle(fg.copy(alpha = 0.06f), radius = size.height * 0.35f, center = androidx.compose.ui.geometry.Offset(size.width * 0.12f, size.height * 0.18f))
        }
        if (cover == null) Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            modifier = Modifier.align(Alignment.Center).size(76.dp).clearAndSetSemantics { },
        ) {
            Box(contentAlignment = Alignment.Center) {
                MaterialTypeIcon(m.materialType, tint = fg, modifier = Modifier.size(40.dp))
            }
        }
        if (m.subscriptionEligible && m.price > 0) {
            Text(
                stringResource(R.string.ownership_subscription),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.align(Alignment.TopEnd).padding(TtSpacing.s3)
                    .background(MaterialTheme.colorScheme.secondaryContainer, TtPillShape)
                    .padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s1),
            )
        }
        val tag = listOfNotNull(m.category?.name, materialTypeLabel(m.materialType).asString()).joinToString(" · ")
        Text(
            tag, style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.align(Alignment.BottomStart).padding(TtSpacing.s3)
                .background(MaterialTheme.colorScheme.surface, TtPillShape)
                .padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s1),
        )
    }
}

@Composable
private fun TeacherLink(name: String, onClick: () -> Unit) {
    val a11y = stringResource(R.string.teacher_link_a11y, name)
    Row(
        Modifier
            .heightIn(min = TtSize.minTouch)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.teacher_open_profile), onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = a11y },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(StoreSize.avatar).background(TtTheme.colors.accentContainer, CircleShape), contentAlignment = Alignment.Center) {
            Text(name.trim().take(1).uppercase(), style = MaterialTheme.typography.labelLarge, color = TtTheme.colors.onAccentContainer)
        }
        Spacer(Modifier.width(TtSpacing.s2))
        Text(name, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.width(TtSpacing.s2))
        Text(stringResource(R.string.teacher_profile_link), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    }
}

/** Bahasa / Jenis / Terjual (what is inside, from the server record). */
@Composable
private fun DetailFacts(m: Material) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
        listOf(stringResource(R.string.fact_language) to languageShort(m.language).asString(), stringResource(R.string.fact_type) to materialTypeLabel(m.materialType).asString(), stringResource(R.string.fact_sold) to m.salesCount.toString()).forEach { (label, value) ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.weight(1f).fillMaxHeight().semantics(mergeDescendants = true) {},
            ) {
                Column(Modifier.padding(TtSpacing.s2), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(label, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                    Text(value, style = TtTypeA.rowTitle, maxLines = 2)
                }
            }
        }
    }
}

/** TT-042: what is inside (by type) and the free sample, opened in the app. */
@Composable
private fun ContentsCard(m: Material, previewLoading: Boolean, onPreview: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val type = m.materialType.uppercase()
    val points = when (type) {
        "VIDEO" -> listOf(R.string.contents_video_1, R.string.contents_video_2, R.string.contents_common_access)
        "AUDIO" -> listOf(R.string.contents_audio_1, R.string.contents_audio_2, R.string.contents_common_access)
        else -> listOf(R.string.contents_pdf_1, R.string.contents_pdf_2, R.string.contents_common_access)
    }
    Surface(shape = MaterialTheme.shapes.large, color = cs.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(TtSpacing.s4), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            Text(stringResource(R.string.contents_title), style = TtTypeA.tileTitle, color = cs.onSecondaryContainer, modifier = Modifier.semantics { heading() })
            points.forEach { p ->
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = TtTheme.colors.success, modifier = Modifier.size(TtIconSize.md))
                    Spacer(Modifier.width(TtSpacing.s2))
                    Text(stringResource(p), style = MaterialTheme.typography.bodyMedium, color = cs.onSecondaryContainer)
                }
            }
            if (m.hasPreview) {
                Spacer(Modifier.height(TtSpacing.s1))
                TtPrimaryButton(
                    stringResource(
                        when (type) {
                            "VIDEO" -> R.string.material_preview_video
                            "AUDIO" -> R.string.material_preview_audio
                            else -> R.string.material_preview_pdf
                        },
                    ),
                    onClick = onPreview, modifier = Modifier.fillMaxWidth(), loading = previewLoading, leadingIcon = Icons.Filled.PlayArrow,
                )
            }
        }
    }
}

/** Access panel: owned / subscription / simulated, or the purchase options (one-time + monthly only). */
@Composable
private fun AccessSection(
    m: Material,
    kind: MaterialAccessKind,
    options: List<PurchaseOption>,
    choice: PurchaseOption?,
    demo: Boolean,
    onSelect: (Int) -> Unit,
    navigate: (String) -> Unit,
) {
    when (kind) {
        MaterialAccessKind.SERVER_OWNED -> TtBanner(stringResource(R.string.access_banner_owned), BadgeTone.SUCCESS)
        MaterialAccessKind.SERVER_SUBSCRIPTION -> TtBanner(stringResource(R.string.access_banner_subscription), BadgeTone.SUCCESS)
        MaterialAccessKind.SERVER_ACCESS -> TtBanner(stringResource(R.string.access_banner_access), BadgeTone.SUCCESS)
        MaterialAccessKind.SIMULATED_OWNED, MaterialAccessKind.SIMULATED_SUBSCRIPTION -> SimulatedAccessPanel(kind)
        MaterialAccessKind.NONE -> {
            if (options.isEmpty()) {
                when (detailCta(m)) {
                    DetailCta.SUBSCRIBE_ONLY -> TtBanner(
                        stringResource(R.string.access_subscribe_only), BadgeTone.INFO,
                        actionLabel = stringResource(R.string.view_plans), onAction = { navigate(Routes.SUBSCRIPTION) },
                    )
                    else -> TtBanner(stringResource(R.string.access_not_for_sale), BadgeTone.NEUTRAL)
                }
                return
            }
            Text(stringResource(R.string.how_to_get), style = TtTypeA.tileTitle, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(TtSpacing.s2))
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                options.forEachIndexed { i, o -> PurchaseOptionCard(o, selected = o == choice) { onSelect(i) } }
            }
            if (demo) {
                Spacer(Modifier.height(TtSpacing.s3))
                TtDemoBanner(text = id.temantumbuh.app.data.demo.SANDBOX_PAYMENT_BANNER.asString())
            }
        }
    }
}

@Composable
private fun SimulatedAccessPanel(kind: MaterialAccessKind) {
    val c = TtTheme.colors
    Surface(shape = MaterialTheme.shapes.medium, color = c.successContainer, contentColor = c.onSuccessContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(TtSpacing.s3), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(TtIconSize.md))
                Spacer(Modifier.width(TtSpacing.s2))
                Text(
                    stringResource(if (kind == MaterialAccessKind.SIMULATED_OWNED) R.string.sim_access_owned else R.string.sim_access_subscription),
                    style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f),
                )
                TtSimulatedTag()
            }
            Text(
                if (kind == MaterialAccessKind.SIMULATED_OWNED) DEMO_NO_SERVER_DOWNLOAD.asString()
                else stringResource(R.string.sim_access_no_download),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** One radio option ("Beli materi ini" / "Langganan Bulanan"); selected = 2dp primary outline. */
@Composable
private fun PurchaseOptionCard(o: PurchaseOption, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) cs.secondaryContainer else cs.surface,
        contentColor = if (selected) cs.onSecondaryContainer else cs.onSurface,
        border = BorderStroke(if (selected) TtBorderWidth.strong else TtBorderWidth.hairline, if (selected) cs.primary else TtTheme.colors.borderStrong),
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Row(Modifier.padding(TtSpacing.s3).heightIn(min = TtSize.minTouch), verticalAlignment = Alignment.Top) {
            RadioButton(selected = selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = cs.primary, unselectedColor = TtTheme.colors.borderStrong))
            Spacer(Modifier.width(TtSpacing.s2))
            Column(Modifier.weight(1f)) {
                Row {
                    Text(o.title.asString(), style = TtTypeA.rowTitle, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(TtSpacing.s2))
                    Text(formatRupiah(o.price), style = TtTypeA.rowTitle)
                }
                Text(o.description.asString(), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
            }
        }
    }
}

@Composable
private fun DetailActionBar(m: Material, kind: MaterialAccessKind, choice: PurchaseOption?, downloading: Boolean, demo: Boolean, onAction: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val label: String? = when {
                kind.canDownload -> stringResource(R.string.action_download_open)
                kind == MaterialAccessKind.SIMULATED_OWNED -> stringResource(R.string.view_in_my_materials)
                kind == MaterialAccessKind.SIMULATED_SUBSCRIPTION -> stringResource(R.string.order_target_subscription)
                choice != null -> stringResource(R.string.continue_to_payment)
                detailCta(m) == DetailCta.SUBSCRIBE_ONLY -> stringResource(R.string.view_plans)
                else -> null
            }
            Column(Modifier.weight(1f)) {
                if (choice != null) {
                    Text(stringResource(R.string.total_label), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                    Text(formatRupiah(choice.price), style = TtTypeA.tileTitle)
                } else {
                    Text(priceLabel(m).asString(), style = TtTypeA.tileTitle)
                    accessTagLabel(kind)?.let { Text(it.asString(), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText) }
                }
            }
            if (label != null) {
                Spacer(Modifier.width(TtSpacing.s3))
                TtPrimaryButton(
                    label, onClick = onAction, loading = downloading,
                    leadingIcon = if (kind.canDownload) ImageVector.vectorResource(R.drawable.ic_tt_download) else null,
                )
            }
        }
    }
}

@Composable
private fun DetailSkeleton() {
    val loading = stringResource(R.string.a11y_loading)
    Column(
        Modifier.fillMaxSize().padding(TtSpacing.screen).semantics(mergeDescendants = true) { contentDescription = loading },
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
    ) {
        Box(Modifier.fillMaxWidth().height(StoreSize.cover).background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.large))
        SkeletonBlock(Modifier.fillMaxWidth(0.8f), height = TtSpacing.s6)
        SkeletonBlock(Modifier.fillMaxWidth(0.4f))
        SkeletonBlock(Modifier.fillMaxWidth(0.3f), height = TtSpacing.s6)
        SkeletonBlock(Modifier.fillMaxWidth())
        SkeletonBlock(Modifier.fillMaxWidth(0.9f))
    }
}

// ---------------------------------------------------------------- Materi Saya (A-09)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(container: AppContainer, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel { LibraryViewModel(ContainerCommercePort(container)) }
    val s by vm.state.collectAsStateWithLifecycle()
    var downloading by remember { mutableStateOf<String?>(null) }
    var openError by remember { mutableStateOf<UiText?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var first by remember { mutableStateOf(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (first) first = false else vm.load() }
    val f = s.filters
    val rows = remember(s.items, f) { visibleLibrary(s.items, f) }
    val types = remember(s.items, f.tab) { libraryTypes(s.items, f.tab) }
    val bought = remember(s.items) { s.items.count { libraryTab(it) == LIBRARY_TAB_BOUGHT } }
    val viaSub = s.items.size - bought

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.library_title), onBack = onBack)
        when {
            s.loading -> SkeletonList()
            s.error != null -> ErrorView(s.error!!.asString(), s.offline, vm::load)
            else -> {
                TtTabRow(listOf(stringResource(R.string.library_tab_bought, bought), stringResource(R.string.library_tab_subscription, viaSub)), f.tab, vm::setTab)
                if (s.serverFailed) {
                    Box(Modifier.padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s2)) {
                        TtBanner(
                            stringResource(if (s.offline) R.string.library_offline_simulated else R.string.library_server_failed),
                            BadgeTone.WARNING, actionLabel = stringResource(R.string.action_retry), onAction = vm::load, live = true,
                        )
                    }
                }
                openError?.let { Box(Modifier.padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s2)) { ErrorBanner(it, onDismiss = { openError = null }) } }
                // TT-027 S5: the "Langganan" tab shows the current subscription state (a simulated one with
                // its Simulasi tag). Display only: it adds no materials to the list.
                val sub = s.subscription
                if (f.tab == LIBRARY_TAB_SUBSCRIPTION && sub != null) {
                    Box(Modifier.padding(start = TtSpacing.screen, end = TtSpacing.screen, top = TtSpacing.s3)) {
                        LibrarySubscriptionRow(sub, onClick = { navigate(Routes.SUBSCRIPTION) })
                    }
                }
                if (rows.isEmpty()) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        if (f.tab == LIBRARY_TAB_BOUGHT) {
                            EmptyView(
                                stringResource(R.string.library_empty_bought),
                                description = stringResource(R.string.library_empty_bought_body),
                                actionLabel = stringResource(R.string.explore_store), onAction = { navigate(Routes.MARKETPLACE) },
                            )
                        } else if (sub?.isSimulated == true) {
                            EmptyView(
                                stringResource(R.string.library_sim_subscription),
                                description = stringResource(R.string.library_sim_subscription_body),
                                actionLabel = stringResource(R.string.explore_store), onAction = { navigate(Routes.MARKETPLACE) },
                            )
                        } else {
                            EmptyView(
                                stringResource(R.string.library_empty_subscription),
                                description = stringResource(R.string.library_empty_subscription_body),
                                actionLabel = stringResource(R.string.view_monthly_subscription), onAction = { navigate(Routes.SUBSCRIPTION) },
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = TtSpacing.screen, end = TtSpacing.screen, top = TtSpacing.s3, bottom = TtSpacing.s8),
                        verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
                    ) {
                        item(key = "filters") {
                            Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                                if (types.size > 1) {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                                        TtFilterChip(stringResource(R.string.filter_all), selected = f.type == null, onClick = { vm.setType(null) })
                                        types.forEach { t -> TtFilterChip(materialTypeLabel(t).asString(), selected = f.type.equals(t, ignoreCase = true), onClick = { vm.setType(t) }) }
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        stringResource(if (f.tab == LIBRARY_TAB_BOUGHT) R.string.library_permanent else R.string.library_while_active),
                                        style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText, modifier = Modifier.weight(1f),
                                    )
                                    TtSortMenu(
                                        listOf(TtOption(LibrarySort.RECENT, stringResource(R.string.library_sort_recent)), TtOption(LibrarySort.TITLE, stringResource(R.string.library_sort_title))),
                                        selected = f.sort, onSelect = vm::setSort,
                                    )
                                }
                                if (rows.any { it.isSimulated }) {
                                    Text(
                                        stringResource(R.string.library_simulated_note),
                                        style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText,
                                    )
                                }
                            }
                        }
                        item(key = "list") {
                            TtRowGroup {
                                rows.forEachIndexed { i, item ->
                                    if (i > 0) TtListDivider()
                                    LibraryRow(
                                        item,
                                        downloading = downloading == item.item.material.id,
                                        enabled = downloading == null,
                                        onDetail = { navigate(Routes.material(item.item.material.id)) },
                                        onOpen = {
                                            downloading = item.item.material.id; openError = null
                                            scope.launch {
                                                openError = downloadAndOpen(container, context, item.item.material.id, item.item.material.title, item.item.material.coverUrl, navigate)
                                                downloading = null
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Subscription state row of the "Langganan" tab: plan, end date, and the Simulasi tag or the server status. */
@Composable
private fun LibrarySubscriptionRow(cur: MergedSubscription, onClick: () -> Unit) {
    val sub = cur.subscription
    TtRowGroup {
        TtCompactRow(
            title = sub.plan.name,
            meta = stringResource(R.string.subscription_valid_until, formatDate(sub.endsAt)).let {
                if (cur.isSimulated) stringResource(R.string.library_sub_device_only, it) else it
            },
            onClick = onClick,
            clickLabel = stringResource(R.string.view_subscription),
            trailing = { if (cur.isSimulated) TtSimulatedTag() else StatusBadge(sub.status) },
        )
    }
}

@Composable
private fun LibraryRow(item: MergedLibraryItem, downloading: Boolean, enabled: Boolean, onDetail: () -> Unit, onOpen: () -> Unit) {
    val m = item.item.material
    val meta = listOfNotNull(m.teacher?.name, item.item.grantedAt?.let { stringResource(R.string.library_granted, formatDate(it)) }).joinToString(" · ")
    TtCompactRow(
        title = m.title,
        meta = meta.ifBlank { null },
        onClick = onDetail,
        clickLabel = stringResource(R.string.view_material_detail),
        showChevron = false,
        leading = { MaterialThumb(m, StoreSize.libraryThumb, showType = false) },
        trailing = {
            if (item.canDownloadFromServer) {
                TtTextButton(
                    stringResource(R.string.action_download), onClick = onOpen, loading = downloading, enabled = enabled || downloading,
                    leadingIcon = ImageVector.vectorResource(R.drawable.ic_tt_download),
                )
            } else {
                TtSimulatedTag()
            }
        },
    )
}

/**
 * Ownership for the store (TT-030): `GET /me/library` ids (PURCHASE or SUBSCRIPTION; demo mode adds local simulated
 * purchases) and whether the current subscription is ACTIVE (demo mode: a running simulated period counts too).
 */
class ContainerOwnershipSource(private val c: AppContainer) : OwnershipSource {
    override suspend fun ownership(): Result<Ownership> {
        val lib = c.demo.library.items()
        val err = lib.serverError
        if (err != null && lib.items.isEmpty()) return Result.failure(err)
        val sub = c.demo.commerce.currentSubscription().getOrNull()
        return Result.success(
            Ownership(
                ownedIds = lib.items.map { it.item.material.id }.toSet(),
                subscriptionActive = sub?.subscription?.let { it.status == "ACTIVE" && it.plan.opensMaterials } == true,
            ),
        )
    }
}

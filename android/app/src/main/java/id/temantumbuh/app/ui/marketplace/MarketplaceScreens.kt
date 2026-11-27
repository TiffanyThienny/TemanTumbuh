package id.temantumbuh.app.ui.marketplace

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.R
import id.temantumbuh.app.data.api.userMessage
import id.temantumbuh.app.domain.formatDate
import id.temantumbuh.app.domain.model.Category
import id.temantumbuh.app.domain.model.LibraryItem
import id.temantumbuh.app.domain.model.Material
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.ui.common.LoaderViewModel
import id.temantumbuh.app.ui.common.NO_APP_FOR_LINK
import id.temantumbuh.app.ui.common.startActivitySafely
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.adaptiveColumns
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.theme.*
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- list

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarketplaceScreen(container: AppContainer, navigate: (String) -> Unit) {
    val vm = viewModel { MarketplaceViewModel(container.catalogRepository) }
    val s by vm.state.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val chips = remember(s.filters, s.categories) { activeFilterChips(s.filters, s.categories) }

    Column(Modifier.fillMaxSize()) {
        TtTopBar("Marketplace", actions = {
            TtTextButton("Materi Saya", onClick = { navigate(Routes.LIBRARY) })
        })
        Column(Modifier.padding(horizontal = TtSpacing.screen), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            TtSearchField(s.query, vm::onQuery, "Cari materi", onSearch = { keyboard?.hide(); vm.searchNow() })
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2),
                verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
            ) {
                FilterButton(s.filters.activeCount, onClick = vm::openFilters)
                chips.forEach { chip -> TtRemovableChip(chip.label, onRemove = { vm.removeFilter(chip.key) }) }
            }
            Spacer(Modifier.height(TtSpacing.s1))
        }
        if (s.offline) OfflineBanner()
        MarketplaceResults(s, vm, navigate, Modifier.weight(1f))
    }

    s.draft?.let { draft -> FilterSheet(draft, s.categories, s.categoriesFailed, vm) }
}

@Composable
private fun FilterButton(activeCount: Int, onClick: () -> Unit) {
    val label = if (activeCount > 0) "Filter ($activeCount)" else "Filter"
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.heightIn(min = TtSize.minTouch).semantics {
            contentDescription = if (activeCount > 0) "Filter, $activeCount aktif" else "Filter, tidak ada yang aktif"
        },
        shape = MaterialTheme.shapes.medium,
        border = androidx.compose.foundation.BorderStroke(
            if (activeCount > 0) TtBorderWidth.strong else TtBorderWidth.hairline,
            if (activeCount > 0) MaterialTheme.colorScheme.primary else TtTheme.colors.borderStrong,
        ),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (activeCount > 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            contentColor = if (activeCount > 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
        ),
        contentPadding = PaddingValues(horizontal = TtSpacing.s4, vertical = TtSpacing.s2),
    ) {
        Icon(painterResource(R.drawable.ic_tt_tune), contentDescription = null, modifier = Modifier.size(TtIconSize.md))
        Spacer(Modifier.width(TtSpacing.s2))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun MarketplaceResults(s: MarketState, vm: MarketplaceViewModel, navigate: (String) -> Unit, modifier: Modifier) {
    val gridState = rememberLazyGridState()
    val nearEnd by remember {
        derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
            last >= gridState.layoutInfo.totalItemsCount - 4
        }
    }
    // Keyed on the item count too: if the list is still near its end after a page arrives (wide screens,
    // large font scale), the next page is requested instead of the pagination stalling.
    LaunchedEffect(nearEnd, s.items.size) { if (nearEnd) vm.loadMore() }
    // New search / filters: back to the top of the list.
    LaunchedEffect(s.query, s.filters) { if (gridState.firstVisibleItemIndex > 0) gridState.scrollToItem(0) }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale
        val columns = adaptiveColumns(
            (maxWidth - TtSpacing.screen * 2).value, TtSize.productCardMinWidth.value, TtSpacing.cardGap.value, fontScale,
        )
        val grid: @Composable (content: androidx.compose.foundation.lazy.grid.LazyGridScope.() -> Unit) -> Unit = { content ->
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                contentPadding = PaddingValues(TtSpacing.screen),
                horizontalArrangement = Arrangement.spacedBy(TtSpacing.cardGap),
                verticalArrangement = Arrangement.spacedBy(TtSpacing.cardGap),
                modifier = Modifier.fillMaxSize(),
                content = content,
            )
        }
        when {
            s.items.isEmpty() && s.loading -> Box(Modifier.semantics(mergeDescendants = true) { contentDescription = "Memuat materi" }) {
                grid { items(columns * 2) { ProductCardSkeleton() } }
            }
            s.items.isEmpty() && s.error != null -> ErrorView(s.error, s.offline, vm::retry)
            s.isEmpty -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                if (s.hasCriteria) {
                    EmptyView(
                        "Materi tidak ditemukan",
                        description = "Coba kata kunci lain atau longgarkan filternya.",
                        actionLabel = "Reset filter", onAction = vm::resetAll, icon = Icons.Filled.Search,
                    )
                } else {
                    EmptyView("Belum ada materi", description = "Materi dari para guru akan tampil di sini.")
                }
            }
            else -> grid {
                items(s.items, key = { it.id }) { m -> MaterialCard(m) { navigate(Routes.material(m.id)) } }
                if (s.loading) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(TtSpacing.s4).semantics { contentDescription = "Memuat materi berikutnya" }, contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }
                s.error?.let { msg ->
                    item(span = { GridItemSpan(maxLineSpan) }, key = "error") {
                        TtBanner(msg, BadgeTone.ERROR, actionLabel = "Coba Lagi", onAction = vm::retry, live = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterSheet(draft: FilterDraft, categories: List<Category>, categoriesFailed: Boolean, vm: MarketplaceViewModel) {
    val focus = LocalFocusManager.current
    TtBottomSheet(
        title = "Filter materi",
        onDismiss = vm::closeFilters,
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3), verticalAlignment = Alignment.CenterVertically) {
                TtSecondaryButton("Reset filter", onClick = vm::resetDraft, modifier = Modifier.weight(1f), enabled = draft != FilterDraft())
                TtPrimaryButton(
                    if (draft.activeCount > 0) "Terapkan (${draft.activeCount})" else "Terapkan",
                    onClick = vm::applyDraft, modifier = Modifier.weight(1f), enabled = draft.priceError == null,
                )
            }
        },
    ) {
        FilterSection("Kategori")
        when {
            categoriesFailed -> TtBanner("Kategori belum termuat.", BadgeTone.WARNING, actionLabel = "Coba Lagi", onAction = vm::loadCategories, live = true)
            categories.isEmpty() -> Text("Memuat kategori…", color = TtTheme.colors.mutedText, modifier = Modifier.padding(vertical = TtSpacing.s2))
            else -> Column(Modifier.selectableGroup()) {
                TtRadioRow("Semua kategori", selected = draft.categoryId == null, onClick = { vm.editDraft { it.copy(categoryId = null) } })
                categories.forEach { c ->
                    TtRadioRow(c.name, selected = draft.categoryId == c.id, onClick = { vm.editDraft { it.copy(categoryId = c.id) } })
                }
            }
        }
        FilterSection("Urutkan")
        Column(Modifier.selectableGroup()) {
            SORT_OPTIONS.forEach { o ->
                TtRadioRow(o.label, selected = draft.sort == o.value, onClick = { vm.editDraft { it.copy(sort = o.value) } })
            }
        }
        FilterSection("Rentang harga")
        Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            TtTextField(
                draft.minText, { v -> vm.editDraft { it.copy(minText = sanitizePriceInput(v)) } }, "Harga minimum (Rp)",
                helper = "Kosongkan jika tidak dibatasi",
                keyboardType = KeyboardType.Number, imeAction = ImeAction.Next,
                keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
            )
            TtTextField(
                draft.maxText, { v -> vm.editDraft { it.copy(maxText = sanitizePriceInput(v)) } }, "Harga maksimum (Rp)",
                helper = "Kosongkan jika tidak dibatasi", error = draft.priceError,
                keyboardType = KeyboardType.Number, imeAction = ImeAction.Done,
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            )
        }
        FilterSection("Akses")
        TtSwitchRow(
            "Bisa diakses dengan langganan",
            checked = draft.subscriptionOnly,
            onCheckedChange = { on -> vm.editDraft { it.copy(subscriptionOnly = on) } },
            description = "Tampilkan hanya materi yang termasuk paket langganan.",
        )
        Spacer(Modifier.height(TtSpacing.s4))
    }
}

@Composable
private fun FilterSection(title: String) {
    Text(
        title, style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = TtSpacing.s4, bottom = TtSpacing.s1).semantics { heading() },
    )
}

/** Product card for a material: placeholder cover, server price and ownership (`access`). */
@Composable
fun MaterialCard(m: Material, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TtProductCard(
        title = m.title,
        priceText = priceLabel(m),
        onClick = onClick,
        modifier = modifier,
        subtitle = m.teacher?.name,
        meta = materialMeta(m),
        ownership = ownershipOf(m.access),
        placeholderKey = m.category?.id ?: m.id,
    )
}

/** Downloads the MAIN file and opens it; returns a user message on failure (null on success). */
suspend fun downloadAndOpen(container: AppContainer, context: Context, materialId: String, title: String): String? =
    container.materialDownloader.download(materialId, title).fold(
        onSuccess = { file -> container.materialDownloader.open(context, file) },
        onFailure = { e -> e.userMessage },
    )

// ---------------------------------------------------------------- detail

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MaterialDetailScreen(container: AppContainer, id: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel(key = "material-$id") { LoaderViewModel { container.catalogRepository.material(id) } }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    var downloadError by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        TtTopBar("Detail Materi", onBack = onBack)
        when (val st = state) {
            UiState.Loading -> DetailSkeleton()
            is UiState.Error -> ErrorView(st.message, st.offline, { vm.reload() })
            is UiState.Success -> {
                val m = st.data
                val cta = detailCta(m)
                if (st.offline) OfflineBanner()
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    ContentWidth(Modifier.padding(TtSpacing.screen)) {
                        CoverPlaceholder(m.title, m.category?.id ?: m.id)
                        Spacer(Modifier.height(TtSpacing.s4))
                        Text(m.title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                        m.teacher?.let { t ->
                            Spacer(Modifier.height(TtSpacing.s1))
                            Surface(
                                onClick = { navigate(Routes.teacher(t.id)) },
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.background,
                                modifier = Modifier.heightIn(min = TtSize.minTouch).semantics { contentDescription = "Guru: ${t.name}. Buka profil guru" },
                            ) {
                                Row(Modifier.padding(vertical = TtSpacing.s2), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(TtIconSize.md))
                                    Spacer(Modifier.width(TtSpacing.s2))
                                    Text("oleh ${t.name}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        Spacer(Modifier.height(TtSpacing.s2))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                            m.category?.name?.let { TtBadge(it) }
                            TtBadge(materialTypeLabel(m.materialType))
                            TtBadge(languageLabel(m.language))
                            accessStatusLabel(cta)?.let { TtBadge(it, BadgeTone.SUCCESS, icon = Icons.Filled.CheckCircle) }
                        }
                        Spacer(Modifier.height(TtSpacing.s4))
                        Text("Harga", style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
                        Text(priceLabel(m), style = MaterialTheme.typography.titleLarge)
                        when (cta) {
                            DetailCta.BUY_OR_SUBSCRIBE -> {
                                Spacer(Modifier.height(TtSpacing.s3))
                                TtBanner(
                                    "Materi ini termasuk paket langganan. Pelanggan aktif bisa membukanya tanpa membeli.",
                                    BadgeTone.INFO, actionLabel = "Lihat paket", onAction = { navigate(Routes.SUBSCRIPTION) },
                                )
                            }
                            DetailCta.SUBSCRIBE_ONLY -> {
                                Spacer(Modifier.height(TtSpacing.s3))
                                TtBanner("Materi ini hanya tersedia melalui paket langganan.", BadgeTone.INFO)
                            }
                            DetailCta.NOT_FOR_SALE -> {
                                Spacer(Modifier.height(TtSpacing.s3))
                                TtBanner("Materi ini belum tersedia untuk dibeli.", BadgeTone.NEUTRAL)
                            }
                            else -> Unit
                        }
                        SectionTitle("Tentang materi", Modifier.padding(top = TtSpacing.s4))
                        Text(
                            m.description.ifBlank { "Guru belum menambahkan deskripsi." },
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (m.description.isBlank()) TtTheme.colors.mutedText else MaterialTheme.colorScheme.onSurface,
                        )
                        if (m.hasPreview) {
                            Spacer(Modifier.height(TtSpacing.s4))
                            TtSecondaryButton(
                                "Lihat contoh", leadingIcon = Icons.Filled.PlayArrow,
                                onClick = {
                                    val opened = context.startActivitySafely(Intent(Intent.ACTION_VIEW, Uri.parse(container.apiRoot + "materials/${m.id}/preview")))
                                    downloadError = if (opened) null else NO_APP_FOR_LINK
                                },
                            )
                        }
                    }
                }
                // Download/open failure sits right above the sticky action bar that triggered it, so it is
                // visible without scrolling (it used to render at the end of the scrollable description).
                downloadError?.let {
                    Box(Modifier.fillMaxWidth().padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s2)) {
                        ErrorBanner(it, onDismiss = { downloadError = null })
                    }
                }
                // Sticky action bar (above the system navigation bar: the root Scaffold applies those insets).
                DetailActionBar(m, cta, downloading) {
                    when {
                        cta.canOpen -> {
                            downloading = true; downloadError = null
                            scope.launch {
                                downloadError = downloadAndOpen(container, context, m.id, m.title)
                                downloading = false
                            }
                        }
                        cta == DetailCta.SUBSCRIBE_ONLY -> navigate(Routes.SUBSCRIPTION)
                        cta == DetailCta.BUY || cta == DetailCta.BUY_OR_SUBSCRIBE -> navigate(Routes.checkout("MATERIAL", m.id))
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailActionBar(m: Material, cta: DetailCta, downloading: Boolean, onAction: () -> Unit) {
    Surface(shadowElevation = TtElevation.level2, color = MaterialTheme.colorScheme.surface, tonalElevation = TtElevation.level0) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(priceLabel(m), style = MaterialTheme.typography.titleMedium)
                accessStatusLabel(cta)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText) }
            }
            Spacer(Modifier.width(TtSpacing.s3))
            val label = when (cta) {
                DetailCta.OPEN_OWNED, DetailCta.OPEN_SUBSCRIPTION, DetailCta.OPEN_ACCESS -> "Unduh & Buka"
                DetailCta.BUY, DetailCta.BUY_OR_SUBSCRIBE -> "Beli"
                DetailCta.SUBSCRIBE_ONLY -> "Lihat paket"
                DetailCta.NOT_FOR_SALE -> null
            }
            if (label != null) {
                TtPrimaryButton(
                    label, onClick = onAction, loading = downloading,
                    leadingIcon = if (cta.canOpen) ImageVector.vectorResource(R.drawable.ic_tt_download) else null,
                )
            }
        }
    }
}

@Composable
private fun DetailSkeleton() {
    Column(
        Modifier.fillMaxSize().padding(TtSpacing.screen).semantics(mergeDescendants = true) { contentDescription = "Memuat" },
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.large))
        SkeletonBlock(Modifier.fillMaxWidth(0.8f), height = TtSpacing.s6)
        SkeletonBlock(Modifier.fillMaxWidth(0.4f))
        SkeletonBlock(Modifier.fillMaxWidth(0.3f), height = TtSpacing.s6)
        SkeletonBlock(Modifier.fillMaxWidth())
        SkeletonBlock(Modifier.fillMaxWidth(0.9f))
    }
}

// ---------------------------------------------------------------- library

private const val SOURCE_PURCHASE = "PURCHASE"
private const val SOURCE_SUBSCRIPTION = "SUBSCRIPTION"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(container: AppContainer, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel { LoaderViewModel { container.commerceRepository.library() } }
    val state by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var downloading by remember { mutableStateOf<String?>(null) }
    var openError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    Column(Modifier.fillMaxSize()) {
        TtTopBar("Materi Saya", onBack = onBack)
        when (val st = state) {
            UiState.Loading -> SkeletonList()
            is UiState.Error -> ErrorView(st.message, st.offline, { vm.reload() })
            is UiState.Success -> {
                val purchased = st.data.filter { it.source == SOURCE_PURCHASE }
                val viaSub = st.data.filter { it.source == SOURCE_SUBSCRIPTION }
                if (st.offline) OfflineBanner()
                TtTabRow(listOf("Dibeli (${purchased.size})", "Langganan (${viaSub.size})"), tab, { tab = it })
                openError?.let { Box(Modifier.padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s2)) { ErrorBanner(it, onDismiss = { openError = null }) } }
                val list = if (tab == 0) purchased else viaSub
                // Exactly one of empty view or list (the list used to render under the empty view).
                if (list.isEmpty()) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        if (tab == 0) {
                            EmptyView(
                                "Belum ada materi yang dibeli",
                                description = "Materi yang kamu beli tersimpan di sini dan bisa dibuka kapan saja.",
                                actionLabel = "Jelajahi Marketplace", onAction = { navigate(Routes.MARKETPLACE) },
                            )
                        } else {
                            EmptyView(
                                "Belum ada materi dari langganan",
                                description = "Saat langganan aktif, materi yang termasuk paket tampil di sini.",
                                actionLabel = "Lihat paket langganan", onAction = { navigate(Routes.SUBSCRIPTION) },
                            )
                        }
                    }
                } else {
                    LazyColumn(contentPadding = PaddingValues(TtSpacing.screen), verticalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
                        items(list, key = { it.material.id }) { item ->
                            LibraryCard(
                                item,
                                downloading = downloading == item.material.id,
                                enabled = downloading == null,
                                onDetail = { navigate(Routes.material(item.material.id)) },
                                onOpen = {
                                    downloading = item.material.id; openError = null
                                    scope.launch {
                                        openError = downloadAndOpen(container, context, item.material.id, item.material.title)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryCard(item: LibraryItem, downloading: Boolean, enabled: Boolean, onDetail: () -> Unit, onOpen: () -> Unit) {
    val m = item.material
    TtCard {
        Text(m.title, style = MaterialTheme.typography.titleMedium)
        m.teacher?.name?.let { Text(it, color = TtTheme.colors.mutedText, style = MaterialTheme.typography.bodyMedium) }
        Spacer(Modifier.height(TtSpacing.s2))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            TtBadge(materialTypeLabel(m.materialType))
            if (item.source == SOURCE_SUBSCRIPTION) TtBadge("Dari langganan", BadgeTone.INFO) else TtBadge("Dibeli", BadgeTone.SUCCESS, icon = Icons.Filled.CheckCircle)
        }
        item.grantedAt?.let {
            Spacer(Modifier.height(TtSpacing.s1))
            Text("Didapat ${formatDate(it)}", style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
        }
        Spacer(Modifier.height(TtSpacing.s3))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            TtSecondaryButton("Detail", onClick = onDetail)
            TtPrimaryButton(
                "Unduh & Buka", onClick = onOpen, loading = downloading, enabled = enabled || downloading,
                leadingIcon = ImageVector.vectorResource(R.drawable.ic_tt_download),
            )
        }
    }
}

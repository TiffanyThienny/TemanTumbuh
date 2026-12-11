package id.temantumbuh.app.ui.simulation

import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.clickable
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.R
import id.temantumbuh.app.data.myobjects.MyObject
import id.temantumbuh.app.data.myobjects.MyObjectException
import id.temantumbuh.app.data.myobjects.MyObjectStore
import id.temantumbuh.app.ui.access.LocalActiveChildId
import id.temantumbuh.app.ui.access.ChildGate
import id.temantumbuh.app.data.myobjects.newestFirst
import id.temantumbuh.app.domain.AppLocale
import id.temantumbuh.app.domain.detection.MyObjectRules
import id.temantumbuh.app.domain.detection.ObjectMatch
import id.temantumbuh.app.domain.detection.ObjectPrototype
import id.temantumbuh.app.domain.detection.StableMatchAnnouncement
import id.temantumbuh.app.domain.detection.matchObject
import id.temantumbuh.app.domain.detection.myObjectAnnouncement
import id.temantumbuh.app.domain.tts.TtsDecision
import id.temantumbuh.app.ui.common.asString
import id.temantumbuh.app.ui.components.BadgeTone
import id.temantumbuh.app.ui.components.ContentWidth
import id.temantumbuh.app.ui.components.TtBanner
import id.temantumbuh.app.ui.components.TtCard
import id.temantumbuh.app.ui.components.TtConfirmDialog
import id.temantumbuh.app.ui.components.TtIconButton
import id.temantumbuh.app.ui.components.TtPrimaryButton
import id.temantumbuh.app.ui.components.TtSecondaryButton
import id.temantumbuh.app.ui.components.TtSwitchRow
import id.temantumbuh.app.ui.components.TtTextButton
import id.temantumbuh.app.ui.components.TtTextField
import id.temantumbuh.app.ui.components.TtTopBar
import id.temantumbuh.app.ui.learning.TtsController
import id.temantumbuh.app.ui.theme.TtSize
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

// "Benda Kesayanganku" (TT-035, ADR 0021): a separate camera feature next to "Tebak Benda". The parent teaches
// objects with a few photos; recognition runs on the device with a pre-trained image embedder.

// ================================================================ list

/** The "Benda Kesayanganku" store of the child the open screen belongs to ([ChildGate]). */
@Composable
private fun rememberChildObjectStore(): MyObjectStore {
    val context = LocalContext.current
    val childId = LocalActiveChildId.current ?: NO_CHILD
    return remember(context, childId) { MyObjectStore.forChild(context, childId) }
}

/** Never reached in practice: every route of these screens sits inside [ChildGate]. */
private const val NO_CHILD = "no-child"

@Composable
fun MyObjectsScreen(onBack: () -> Unit, onAdd: () -> Unit, onEdit: (String) -> Unit, onPlay: () -> Unit) {
    val context = LocalContext.current
    val store = rememberChildObjectStore()
    val stored by store.objects.collectAsStateWithLifecycle()
    // Newest added first (the store keeps the oldest first; equal times keep the newer one first).
    val objects = remember(stored) { newestFirst(stored) }
    var loaded by remember { mutableStateOf(false) }
    var galleryOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(store) { store.load(); loaded = true }
    val ready = objects.count { it.ready }
    val canAdd = objects.size < MyObjectRules.MAX_OBJECTS

    if (galleryOpen) {
        BackHandler { galleryOpen = false }
        FullGallery(store, objects, canAdd, onBack = { galleryOpen = false }, onAdd = onAdd, onEdit = onEdit)
        return
    }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.my_objects_title), onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            ContentWidth {
                Column(
                    Modifier.fillMaxWidth().padding(TtSpacing.learningScreen),
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.s4),
                ) {
                    MyObjectsHeader(objects.size, ready)
                    if (loaded && objects.isEmpty()) {
                        EmptyObjects(onAdd)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.my_objects_recent_title), style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).semantics { heading() },
                            )
                            if (canAdd) TtTextButton(stringResource(R.string.my_objects_add_short), onClick = onAdd, leadingIcon = Icons.Filled.Add)
                        }
                        objects.take(GALLERY_PREVIEW).chunked(2).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                                row.forEach { o -> ObjectTile(store, o, Modifier.weight(1f)) { onEdit(o.id) } }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                        if (objects.size > GALLERY_PREVIEW) {
                            TtSecondaryButton(stringResource(R.string.my_objects_see_all, objects.size), { galleryOpen = true }, Modifier.fillMaxWidth())
                        }
                        if (!canAdd) Text(stringResource(R.string.my_objects_limit, MyObjectRules.MAX_OBJECTS), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                    }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s3)) {
                TtPrimaryButton(stringResource(R.string.my_objects_play), onPlay, Modifier.fillMaxWidth(), enabled = ready > 0, leadingIcon = Icons.Filled.PlayArrow)
                if (ready == 0) {
                    Text(
                        stringResource(R.string.my_objects_play_hint, MyObjectRules.MIN_PHOTOS), style = MaterialTheme.typography.bodySmall,
                        color = TtTheme.colors.mutedText, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = TtSpacing.s1),
                    )
                }
            }
        }
    }
}

private const val GALLERY_PREVIEW = 4

/** The big gallery: every object, newest first, in a grid of square photos. */
@Composable
private fun FullGallery(store: MyObjectStore, objects: List<MyObject>, canAdd: Boolean, onBack: () -> Unit, onAdd: () -> Unit, onEdit: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.my_objects_gallery_all, objects.size), onBack = onBack)
        ContentWidth {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(104.dp),
                contentPadding = PaddingValues(TtSpacing.s4),
                horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3),
                verticalArrangement = Arrangement.spacedBy(TtSpacing.s4),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (canAdd) {
                    item(key = "add") { AddTile(onAdd) }
                }
                items(objects, key = { it.id }) { o -> ObjectTile(store, o, Modifier) { onEdit(o.id) } }
            }
        }
    }
}

/** "Tambah" as the first square of the big gallery. */
@Composable
private fun AddTile(onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
        Surface(
            onClick = onClick,
            shape = MaterialTheme.shapes.large,
            color = cs.secondaryContainer,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Add, contentDescription = null, tint = cs.onSecondaryContainer, modifier = Modifier.size(28.dp))
            }
        }
        Text(stringResource(R.string.my_objects_add_short), style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** Slim header: a title, the counts and the privacy line. */
@Composable
private fun MyObjectsHeader(total: Int, ready: Int) {
    val muted = TtTheme.colors.mutedText
    Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
        Text(stringResource(R.string.my_objects_header_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.my_objects_counts, total, ready), style = MaterialTheme.typography.bodyMedium, color = muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Lock, contentDescription = null, tint = muted, modifier = Modifier.size(14.dp))
            Text(stringResource(R.string.my_objects_privacy_short), style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(start = TtSpacing.s1))
        }
    }
}

@Composable
private fun EmptyObjects(onAdd: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(TtSpacing.s5), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            Box(Modifier.size(88.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
            }
            Text(stringResource(R.string.my_objects_empty), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            TtPrimaryButton(stringResource(R.string.my_objects_add), onAdd, Modifier.fillMaxWidth(), leadingIcon = Icons.Filled.Add)
        }
    }
}

/** Minimal gallery tile: one square photo, the name, and a small badge only while photos are missing. */
@Composable
private fun ObjectTile(store: MyObjectStore, o: MyObject, modifier: Modifier, onClick: () -> Unit) {
    val missing = MyObjectRules.MIN_PHOTOS - o.photoIds.size
    val status = if (missing > 0) pluralStringResource(R.plurals.my_object_needs_more, missing, missing) else stringResource(R.string.my_object_ready)
    val photos = pluralStringResource(R.plurals.my_object_photos, o.photoIds.size, o.photoIds.size)
    val cd = "${o.name}, $photos, $status"
    Column(
        modifier.clip(MaterialTheme.shapes.large).clickable(role = Role.Button, onClick = onClick).clearAndSetSemantics { contentDescription = cd; role = Role.Button },
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s1),
    ) {
        Box {
            PhotoThumb(o.photoIds.firstOrNull()?.let { store.photoFile(o.id, it) }, Modifier.fillMaxWidth().aspectRatio(1f), MaterialTheme.shapes.large)
            if (missing > 0) {
                Text(
                    stringResource(R.string.my_object_badge_more, missing),
                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.align(Alignment.TopStart).padding(TtSpacing.s2)
                        .background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape)
                        .padding(horizontal = TtSpacing.s2, vertical = 2.dp),
                )
            }
        }
        Text(o.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 2.dp))
    }
}

/** A stored thumbnail, decoded off the main thread; a sage square while loading or when missing. */
@Composable
private fun PhotoThumb(file: File?, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.medium) {
    val bitmap by produceState<Bitmap?>(null, file?.path) {
        value = file?.let { f -> withContext(Dispatchers.IO) { BitmapFactory.decodeFile(f.path) } }
    }
    Box(modifier.clip(shape).background(MaterialTheme.colorScheme.secondaryContainer, shape)) {
        bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

// ================================================================ add / edit

private data class EditState(
    val id: String? = null,
    val name: String = "",
    val savedName: String = "",
    val photos: List<String> = emptyList(),
    val busy: Boolean = false,
    @StringRes val message: Int? = null,
    val messageArg: Int? = null,
    val messageIsError: Boolean = false,
    val deleted: Boolean = false,
    /** The photo saved last, highlighted in the photo slots. */
    val lastSaved: String? = null,
)

private class MyObjectEditViewModel(
    private val store: MyObjectStore,
    private val engine: ImageEmbedderEngine,
    initialId: String?,
) : ViewModel() {
    private val _state = MutableStateFlow(EditState(id = initialId))
    val state: StateFlow<EditState> = _state

    init {
        viewModelScope.launch {
            store.load()
            refresh()
        }
    }

    private fun refresh() {
        val id = _state.value.id ?: return
        val o = store.objects.value.firstOrNull { it.id == id }
        if (o == null) _state.update { it.copy(deleted = true) }
        else _state.update { s -> s.copy(name = if (s.name.isEmpty() && s.savedName.isEmpty()) o.name else s.name, savedName = o.name, photos = o.photoIds) }
    }

    fun setName(v: String) = _state.update { it.copy(name = v.take(MyObjectRules.NAME_MAX + 5), message = null) }

    fun saveName() = run { ensureObject(showSaved = true) }

    /** Creates the object or renames it to the typed name; returns its id, or null after an error. */
    private suspend fun ensureId(): String? {
        val s = _state.value
        return try {
            val id = s.id ?: store.create(s.name)
            if (s.id != null && s.name.trim() != s.savedName) store.rename(id, s.name)
            _state.update { it.copy(id = id) }
            refresh()
            id
        } catch (e: MyObjectException) {
            fail(e); null
        }
    }

    private fun ensureObject(showSaved: Boolean) = launchBusy {
        if (ensureId() != null && showSaved) _state.update { it.copy(message = R.string.my_object_name_saved, messageIsError = false) }
    }

    fun addPhoto(bitmap: Bitmap?, onSaved: () -> Unit = {}) = launchBusy {
        if (bitmap == null) { _state.update { it.copy(message = R.string.my_object_no_frame, messageIsError = true) }; return@launchBusy }
        if (_state.value.photos.size >= MyObjectRules.MAX_PHOTOS) {
            _state.update { it.copy(message = R.string.my_object_max_photos, messageArg = MyObjectRules.MAX_PHOTOS, messageIsError = true) }
            return@launchBusy
        }
        val id = ensureId() ?: return@launchBusy
        try {
            val (embedding, thumb) = withContext(Dispatchers.Default) {
                engine.embed(bitmap) to scaledThumbnail(bitmap)
            }
            if (embedding == null) return@launchBusy
            store.addPhoto(id, thumb, embedding)
            refresh()
            _state.update { it.copy(message = R.string.my_object_photo_saved_n, messageArg = it.photos.size, messageIsError = false, lastSaved = it.photos.lastOrNull()) }
            onSaved()
        } catch (e: MyObjectException) {
            fail(e)
        } catch (e: Exception) {
            _state.update { it.copy(message = R.string.my_object_photo_error, messageIsError = true) }
        } catch (e: LinkageError) {
            _state.update { it.copy(message = R.string.detection_failed, messageIsError = true) }
        }
    }

    fun deletePhoto(photoId: String) = launchBusy {
        val id = _state.value.id ?: return@launchBusy
        store.deletePhoto(id, photoId)
        refresh()
    }

    fun deleteObject() = launchBusy {
        _state.value.id?.let { store.deleteObject(it) }
        _state.update { it.copy(deleted = true) }
    }

    private fun fail(e: MyObjectException) {
        val (msg, arg) = when (e.reason) {
            MyObjectException.Reason.NAME_EMPTY -> R.string.my_object_name_empty to null
            MyObjectException.Reason.NAME_TOO_LONG -> R.string.my_object_name_long to MyObjectRules.NAME_MAX
            MyObjectException.Reason.NAME_DUPLICATE -> R.string.my_object_name_duplicate to null
            MyObjectException.Reason.TOO_MANY_OBJECTS -> R.string.my_objects_limit to MyObjectRules.MAX_OBJECTS
            MyObjectException.Reason.TOO_MANY_PHOTOS -> R.string.my_object_max_photos to MyObjectRules.MAX_PHOTOS
            MyObjectException.Reason.NOT_FOUND, MyObjectException.Reason.STORAGE -> R.string.my_object_photo_error to null
        }
        _state.update { it.copy(message = msg, messageArg = arg, messageIsError = true) }
    }

    private fun launchBusy(block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try { block() } finally { _state.update { it.copy(busy = false) } }
        }
    }

    override fun onCleared() = engine.close()
}

@Composable
fun MyObjectEditScreen(objectId: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    val store = rememberChildObjectStore()
    val vm = viewModel(key = "my-object-${objectId ?: "new"}") { MyObjectEditViewModel(store, ImageEmbedderEngine(context), objectId) }
    val s by vm.state.collectAsStateWithLifecycle()
    val latestFrame = remember { AtomicReference<Bitmap?>(null) }
    var cameraError by remember { mutableStateOf<ObjectCameraError?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var confirmDelete by remember { mutableStateOf(false) }
    // A photo taken or picked waits here until the parent taps "Simpan foto" (or "Ulangi").
    var pending by remember { mutableStateOf<Bitmap?>(null) }
    val scope = rememberCoroutineScope()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val resumed = lifecycle == Lifecycle.State.RESUMED
    val noFrame = stringResource(R.string.my_object_no_frame)
    var localNote by remember { mutableStateOf<String?>(null) }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val bitmap = withContext(Dispatchers.IO) { runCatching { decodeGallerySquare(context, uri) }.getOrNull() }
            if (bitmap != null) { pending = bitmap; localNote = null } else localNote = context.getString(R.string.my_object_photo_error)
        }
    }
    LaunchedEffect(s.deleted) { if (s.deleted) onBack() }

    val count = s.photos.size
    val min = MyObjectRules.MIN_PHOTOS
    val max = MyObjectRules.MAX_PHOTOS
    val full = count >= max
    val ready = count >= min
    val named = s.id != null && s.name.trim() == s.savedName

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(if (objectId == null && s.id == null) R.string.my_object_new_title else R.string.my_object_edit_title), onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ContentWidth {
                Column(
                    Modifier.fillMaxWidth().padding(TtSpacing.learningScreen),
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.s4),
                ) {
                    StepTracker(named = named || s.name.isNotBlank(), photosDone = ready, ready = ready)

                    // ---- Step 1: name
                    StepCard(1, stringResource(R.string.my_object_step_name), done = named) {
                        TtTextField(
                            s.name, vm::setName, stringResource(R.string.my_object_name), required = true,
                            helper = stringResource(if (s.id == null) R.string.my_object_name_helper_new else R.string.my_object_name_helper),
                        )
                        if (s.id != null && s.name.trim() != s.savedName) {
                            TtSecondaryButton(stringResource(R.string.my_object_save_name), vm::saveName, Modifier.fillMaxWidth(), enabled = !s.busy)
                        }
                    }

                    // ---- Step 2: photos
                    StepCard(2, stringResource(R.string.my_object_step_photos, min, max), done = ready) {
                        Text(
                            stringResource(if (pending != null) R.string.my_object_preview_hint else R.string.my_object_photo_hint),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        CameraPreviewWithPermission(Modifier.align(Alignment.CenterHorizontally), simulated = false) {
                            val err = cameraError
                            Box(Modifier.fillMaxSize()) {
                                when {
                                    err != null -> CenterMessage(
                                        stringResource(if (err == ObjectCameraError.CAMERA) R.string.camera_open_failed else R.string.detection_failed),
                                        stringResource(R.string.action_retry),
                                    ) { cameraError = null; attempt++ }
                                    resumed && !full -> key(attempt) {
                                        CenterCropCamera(
                                            onFrame = { bitmap, _ -> latestFrame.set(bitmap) },
                                            onError = { cameraError = it },
                                            modifier = Modifier.fillMaxSize(),
                                            intervalMs = 200,
                                        )
                                    }
                                    full -> CenterMessage(stringResource(R.string.my_object_max_photos, max))
                                }
                                pending?.let { bmp ->
                                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                                        Image(
                                            bmp.asImageBitmap(), contentDescription = stringResource(R.string.my_object_preview_cd),
                                            contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(TtSpacing.s3).clip(MaterialTheme.shapes.large),
                                        )
                                        Text(
                                            stringResource(R.string.my_object_preview_badge),
                                            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.align(Alignment.TopCenter).padding(TtSpacing.s3)
                                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                                                .padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s1),
                                        )
                                    }
                                }
                            }
                        }
                        if (pending != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                                TtSecondaryButton(
                                    stringResource(R.string.my_object_retake), { pending = null }, Modifier.weight(1f),
                                    enabled = !s.busy, leadingIcon = Icons.Filled.Refresh,
                                )
                                TtPrimaryButton(
                                    stringResource(R.string.my_object_save_photo), { vm.addPhoto(pending) { pending = null } }, Modifier.weight(1f),
                                    loading = s.busy, leadingIcon = Icons.Filled.Check,
                                )
                            }
                        } else if (!full) {
                            TtPrimaryButton(
                                stringResource(R.string.my_object_take_photo_n, count + 1),
                                {
                                    val frame = latestFrame.get()
                                    if (frame == null) localNote = noFrame else { pending = frame; localNote = null }
                                },
                                Modifier.fillMaxWidth(),
                                enabled = cameraError == null && !s.busy,
                            )
                            TtTextButton(
                                stringResource(R.string.my_object_from_gallery),
                                onClick = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                modifier = Modifier.fillMaxWidth(), enabled = !s.busy,
                            )
                        }
                        localNote?.let { TtBanner(it, BadgeTone.WARNING, live = true) }
                        s.message?.let { m ->
                            val text = if (s.messageArg != null) stringResource(m, s.messageArg!!) else stringResource(m)
                            TtBanner(text, if (s.messageIsError) BadgeTone.WARNING else BadgeTone.SUCCESS, live = true)
                        }
                        PhotoSlots(store, s, onDelete = vm::deletePhoto)
                    }

                    // ---- Step 3: ready
                    StepCard(3, stringResource(R.string.my_object_step_ready), done = ready) {
                        if (ready) {
                            TtBanner(stringResource(R.string.my_object_ready_long, s.savedName.ifBlank { s.name }), BadgeTone.SUCCESS)
                            TtPrimaryButton(stringResource(R.string.my_object_done), onBack, Modifier.fillMaxWidth())
                        } else {
                            Text(
                                pluralStringResource(R.plurals.my_object_needs_more, min - count, min - count),
                                style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText,
                            )
                        }
                    }

                    if (s.id != null) {
                        TtTextButton(stringResource(R.string.my_object_delete), onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth(), enabled = !s.busy)
                    }
                }
            }
        }
    }
    if (confirmDelete) {
        TtConfirmDialog(
            title = stringResource(R.string.my_object_delete_title),
            body = stringResource(R.string.my_object_delete_body),
            confirmLabel = stringResource(R.string.my_object_delete),
            onConfirm = { confirmDelete = false; vm.deleteObject() },
            onDismiss = { confirmDelete = false },
            destructive = true,
        )
    }
}

/** "1 Nama — 2 Foto — 3 Siap": where the parent is in the flow. */
@Composable
private fun StepTracker(named: Boolean, photosDone: Boolean, ready: Boolean) {
    val labels = listOf(R.string.my_object_tracker_name, R.string.my_object_tracker_photos, R.string.my_object_tracker_ready)
    val done = listOf(named, photosDone, ready)
    val current = done.indexOfFirst { !it }.let { if (it < 0) 2 else it }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { i, label ->
            val isDone = done[i]
            val isCurrent = i == current && !isDone
            val stepCd = stringResource(if (isDone) R.string.my_object_tracker_done_cd else R.string.my_object_tracker_todo_cd, i + 1, stringResource(label))
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = stepCd }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(36.dp).background(
                        when { isDone -> TtTheme.colors.success; isCurrent -> MaterialTheme.colorScheme.primary; else -> MaterialTheme.colorScheme.surfaceVariant },
                        CircleShape,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isDone) Icon(Icons.Filled.Check, null, tint = TtTheme.colors.onSuccess, modifier = Modifier.size(20.dp))
                    else Text("${i + 1}", fontWeight = FontWeight.Bold, color = if (isCurrent) MaterialTheme.colorScheme.onPrimary else TtTheme.colors.mutedText)
                }
                Text(
                    stringResource(label), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    color = if (isDone || isCurrent) MaterialTheme.colorScheme.onSurface else TtTheme.colors.mutedText,
                    modifier = Modifier.padding(top = TtSpacing.s1),
                )
            }
        }
    }
}

@Composable
private fun StepCard(number: Int, title: String, done: Boolean, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (done) 2.dp else 1.dp, if (done) TtTheme.colors.success else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(TtSpacing.s4), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2), modifier = Modifier.semantics(mergeDescendants = true) { heading() }) {
                Box(
                    Modifier.size(28.dp).background(if (done) TtTheme.colors.success else MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) Icon(Icons.Filled.Check, null, tint = TtTheme.colors.onSuccess, modifier = Modifier.size(18.dp))
                    else Text("$number", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            }
            content()
        }
    }
}

/** 10 photo slots: the first 5 are required (green tint), saved photos show with a delete button. */
@Composable
private fun PhotoSlots(store: MyObjectStore, s: EditState, onDelete: (String) -> Unit) {
    val id = s.id
    Text(
        stringResource(R.string.my_object_photos_progress, s.photos.size, MyObjectRules.MAX_PHOTOS),
        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
    )
    LinearProgressIndicator(
        progress = { (s.photos.size.toFloat() / MyObjectRules.MIN_PHOTOS).coerceAtMost(1f) },
        modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).clearAndSetSemantics { },
        color = TtTheme.colors.success,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
    )
    Text(stringResource(R.string.my_object_slots_hint, MyObjectRules.MIN_PHOTOS), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
    (0 until MyObjectRules.MAX_PHOTOS).chunked(5).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            row.forEach { i ->
                val photoId = s.photos.getOrNull(i)
                val required = i < MyObjectRules.MIN_PHOTOS
                val fresh = photoId != null && photoId == s.lastSaved
                Box(
                    Modifier.weight(1f).aspectRatio(1f).clip(MaterialTheme.shapes.medium)
                        .background(if (required) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                        .border(if (fresh) 3.dp else 0.dp, if (fresh) MaterialTheme.colorScheme.primary else Color.Transparent, MaterialTheme.shapes.medium),
                    contentAlignment = Alignment.Center,
                ) {
                    if (id != null && photoId != null) {
                        PhotoThumb(store.photoFile(id, photoId), Modifier.fillMaxSize())
                        TtIconButton(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.my_object_delete_photo, i + 1),
                            onClick = { onDelete(photoId) },
                            modifier = Modifier.align(Alignment.TopEnd),
                            enabled = !s.busy,
                        )
                    } else {
                        Text("${i + 1}", style = MaterialTheme.typography.titleSmall, color = TtTheme.colors.mutedText, modifier = Modifier.clearAndSetSemantics { })
                    }
                }
            }
        }
    }
}

/** Gallery photo: upright (EXIF applied), software ARGB_8888, at most ~1024 px, centre square. */
private fun decodeGallerySquare(context: Context, uri: Uri): Bitmap {
    val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > 1024) {
                val scale = 1024f / longest
                decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
            }
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1024) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        checkNotNull(context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) })
    }
    val argb = if (decoded.config == Bitmap.Config.ARGB_8888) decoded else decoded.copy(Bitmap.Config.ARGB_8888, false)
    return centerSquare(argb, 0.9f)
}

// ================================================================ guess (live recognition)

@Composable
fun MyObjectsPlayScreen(onBack: () -> Unit, onManage: () -> Unit) {
    var started by remember { mutableStateOf(false) }
    var sound by rememberSaveable { mutableStateOf(true) }
    var attempt by remember { mutableIntStateOf(0) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val resumed = lifecycle == Lifecycle.State.RESUMED
    val context = LocalContext.current
    val store = rememberChildObjectStore()
    val objects by store.objects.collectAsStateWithLifecycle()
    // Reloaded on every return to this screen (objects may have changed in "Atur benda").
    val prototypes by produceState<List<ObjectPrototype>?>(null, store, resumed) { if (resumed) { store.load(); value = store.prototypes() } }

    BackHandler(enabled = started) { started = false; onBack() }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.my_objects_play_title), onBack = { started = false; onBack() })
        val protos = prototypes
        if (started && protos != null && protos.isNotEmpty()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                ContentWidth {
                    Column(Modifier.fillMaxWidth().padding(TtSpacing.learningScreen), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                        key(attempt) {
                            RecognitionSession(protos, resumed, sound, { sound = it }, Modifier.align(Alignment.CenterHorizontally)) { attempt++ }
                        }
                        TtSecondaryButton(stringResource(R.string.detection_stop), { started = false }, Modifier.fillMaxWidth())
                    }
                }
            }
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                ContentWidth {
                    Column(Modifier.fillMaxWidth().padding(TtSpacing.learningScreen), verticalArrangement = Arrangement.spacedBy(TtSpacing.s4)) {
                        val readyObjects = objects.filter { it.ready }
                        PlayHero(store, readyObjects)
                        PictureSteps(
                            listOf(
                                Icons.Filled.Search to stringResource(R.string.my_objects_step_1),
                                Icons.Filled.CheckCircle to stringResource(R.string.my_objects_step_2),
                                Icons.Filled.Face to stringResource(R.string.my_objects_step_3),
                            ),
                        )
                        if (protos != null && protos.isEmpty()) {
                            TtBanner(stringResource(R.string.my_objects_none_ready), BadgeTone.INFO)
                        }
                        Text(stringResource(R.string.my_objects_play_limit), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                        TtTextButton(stringResource(R.string.my_objects_manage), onClick = onManage, modifier = Modifier.fillMaxWidth(), leadingIcon = Icons.Filled.Edit)
                    }
                }
            }
            CameraStartBar(sound, { sound = it }, stringResource(R.string.detection_start), enabled = !protos.isNullOrEmpty()) { started = true }
        }
    }
}

/** Header with the photos of the objects that can be guessed. */
@Composable
private fun PlayHero(store: MyObjectStore, ready: List<MyObject>) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.extraLarge, color = cs.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(TtSpacing.s4), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            Text(
                stringResource(R.string.my_objects_play_headline), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                color = cs.onPrimaryContainer, modifier = Modifier.semantics { heading() },
            )
            Text(pluralStringResource(R.plurals.my_objects_ready_count, ready.size, ready.size), style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer)
            if (ready.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                    ready.take(5).forEach { o ->
                        Column(Modifier.width(60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            PhotoThumb(o.photoIds.firstOrNull()?.let { store.photoFile(o.id, it) }, Modifier.size(56.dp).clip(CircleShape))
                            Text(o.name, style = MaterialTheme.typography.labelSmall, color = cs.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (ready.size > 5) {
                        Box(Modifier.size(56.dp).background(cs.surface, CircleShape), contentAlignment = Alignment.Center) {
                            Text("+${ready.size - 5}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecognitionSession(
    prototypes: List<ObjectPrototype>,
    resumed: Boolean,
    sound: Boolean,
    onSoundChange: (Boolean) -> Unit,
    cameraModifier: Modifier,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    val language = AppLocale.language
    val controller = if (resumed) remember(context) { TtsController(context) } else null
    val engine = remember(context) { ImageEmbedderEngine(context) }
    val speech = remember(controller) { StableMatchAnnouncement() }
    var match by remember(controller) { mutableStateOf<ObjectMatch?>(null) }
    var speechFailed by remember(controller) { mutableStateOf(false) }
    var error by remember(controller) { mutableStateOf<ObjectCameraError?>(null) }
    val availability = if (controller != null) controller.availability.collectAsStateWithLifecycle().value else null
    val main = remember(context) { ContextCompat.getMainExecutor(context) }

    fun announce() {
        val id = speech.pending ?: return
        val name = prototypes.firstOrNull { it.id == id }?.name ?: return
        if (!resumed || error != null || !sound || speechFailed || controller == null ||
            !TtsDecision.canSpeak(controller.availability.value)
        ) return
        if (controller.speak(myObjectAnnouncement(name, language))) speech.spoken(id) else speechFailed = true
    }

    DisposableEffect(engine) { onDispose { engine.close() } }
    DisposableEffect(controller) { onDispose { controller?.shutdown() } }
    LaunchedEffect(controller, language) { controller?.setLanguage(language) }
    LaunchedEffect(controller, availability, sound) { if (sound) announce() else controller?.stop() }

    CameraPreviewWithPermission(modifier = cameraModifier, simulated = false) {
        val cameraError = error
        when {
            cameraError != null -> CenterMessage(
                stringResource(if (cameraError == ObjectCameraError.CAMERA) R.string.camera_open_failed else R.string.detection_failed),
                stringResource(R.string.action_retry), onRetry,
            )
            resumed -> CenterCropCamera(
                // Runs on the camera worker thread: embed and match there, publish on the main thread.
                onFrame = { bitmap, time ->
                    val embedding = engine.embed(bitmap)
                    if (embedding != null) {
                        val result = matchObject(embedding, prototypes)
                        main.execute {
                            match = result
                            speech.observe(result.id, time)
                            announce()
                        }
                    }
                },
                onError = {
                    controller?.stop()
                    match = null
                    error = it
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
    TtSwitchRow(
        stringResource(R.string.detection_sound), sound, { enabled ->
            if (!enabled) controller?.stop()
            speechFailed = false
            onSoundChange(enabled)
        },
    )
    if (sound) {
        val notice = if (speechFailed) stringResource(R.string.tts_engine_unavailable)
        else availability?.let { TtsDecision.notice(it)?.asString() }
        if (notice != null) TtBanner(notice, BadgeTone.WARNING, live = true)
    }
    match?.let { m ->
        TtCard {
            Column(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(TtSpacing.s1),
            ) {
                if (m.name != null) {
                    Text(m.name, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        stringResource(R.string.my_objects_confidence, (m.score.coerceIn(0f, 1f) * 100).roundToInt()),
                        style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText,
                    )
                } else {
                    Text(stringResource(R.string.my_objects_unknown), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

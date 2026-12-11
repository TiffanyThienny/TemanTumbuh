package id.temantumbuh.app.data.myobjects

import android.content.Context
import android.graphics.Bitmap
import id.temantumbuh.app.domain.detection.MyObjectRules
import id.temantumbuh.app.domain.detection.ObjectPrototype
import id.temantumbuh.app.domain.detection.prototypeOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Local store of "Benda Kesayanganku" (TT-035, ADR 0021): app-private files only, never sent to a server, one
 * store per child learning profile. `library.json` holds names and photo embeddings; `<objectId>/<photoId>.jpg`
 * holds a small thumbnail (≤ 256 px) per photo. Deleting an object deletes its folder.
 */
class MyObjectStore private constructor(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()
    private var library: StoredLibrary? = null
    private val _objects = MutableStateFlow<List<MyObject>>(emptyList())

    /** Current objects (after [load] or any write), oldest first. */
    val objects: StateFlow<List<MyObject>> = _objects

    suspend fun load() = edit { it }

    suspend fun create(name: String): String {
        var newId = ""
        edit { lib ->
            if (lib.objects.size >= MyObjectRules.MAX_OBJECTS) throw MyObjectException(MyObjectException.Reason.TOO_MANY_OBJECTS)
            checkName(name, lib.objects.map { it.name })
            newId = UUID.randomUUID().toString()
            lib.copy(objects = lib.objects + StoredObject(newId, name.trim(), System.currentTimeMillis()))
        }
        return newId
    }

    suspend fun rename(id: String, name: String) = edit { lib ->
        find(lib, id)
        checkName(name, lib.objects.filter { it.id != id }.map { it.name })
        lib.copy(objects = lib.objects.map { if (it.id == id) it.copy(name = name.trim()) else it })
    }

    /** Stores the thumbnail and the embedding of one photo; returns the photo id. */
    suspend fun addPhoto(id: String, thumbnail: Bitmap, embedding: FloatArray): String {
        val photoId = UUID.randomUUID().toString()
        edit { lib ->
            val obj = find(lib, id)
            if (obj.photos.size >= MyObjectRules.MAX_PHOTOS) throw MyObjectException(MyObjectException.Reason.TOO_MANY_PHOTOS)
            val file = photoFile(id, photoId)
            file.parentFile?.mkdirs()
            file.outputStream().use { thumbnail.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            val photo = StoredPhoto(photoId, embedding.toList())
            lib.copy(objects = lib.objects.map { if (it.id == id) it.copy(photos = it.photos + photo) else it })
        }
        return photoId
    }

    suspend fun deletePhoto(id: String, photoId: String) = edit { lib ->
        photoFile(id, photoId).delete()
        lib.copy(objects = lib.objects.map { o -> if (o.id == id) o.copy(photos = o.photos.filter { it.id != photoId }) else o })
    }

    suspend fun deleteObject(id: String) = edit { lib ->
        File(dir, id).deleteRecursively()
        lib.copy(objects = lib.objects.filter { it.id != id })
    }

    /** Prototypes of the objects that have enough photos (ADR 0021). */
    suspend fun prototypes(): List<ObjectPrototype> = mutex.withLock {
        withContext(Dispatchers.IO) {
            read().objects.filter { it.photos.size >= MyObjectRules.MIN_PHOTOS }.mapNotNull { o ->
                prototypeOf(o.photos.map { it.embedding.toFloatArray() })?.let { ObjectPrototype(o.id, o.name, it) }
            }
        }
    }

    fun photoFile(objectId: String, photoId: String): File = File(File(dir, objectId), "$photoId.jpg")

    // ---------------------------------------------------------------- internals

    private suspend fun edit(change: (StoredLibrary) -> StoredLibrary) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val before = read()
            val after = change(before)
            if (after !== before) write(after)
            library = after
            _objects.value = after.objects.map { o -> MyObject(o.id, o.name, o.photos.map { it.id }, o.createdAt) }
        }
    }

    private fun read(): StoredLibrary = library ?: run {
        val file = File(dir, LIBRARY)
        val loaded = if (file.exists()) runCatching { json.decodeFromString<StoredLibrary>(file.readText()) }.getOrNull() else null
        (loaded ?: StoredLibrary()).also { library = it }
    }

    /** Write to a temp file, then replace, so a crash never leaves a half-written library. */
    private fun write(lib: StoredLibrary) {
        dir.mkdirs()
        val tmp = File(dir, "$LIBRARY.tmp")
        tmp.writeText(json.encodeToString(StoredLibrary.serializer(), lib))
        val target = File(dir, LIBRARY)
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) throw MyObjectException(MyObjectException.Reason.STORAGE)
        }
    }

    private fun find(lib: StoredLibrary, id: String): StoredObject =
        lib.objects.firstOrNull { it.id == id } ?: throw MyObjectException(MyObjectException.Reason.NOT_FOUND)

    private fun checkName(name: String, others: List<String>) {
        when (MyObjectRules.nameError(name, others)) {
            MyObjectRules.NameError.EMPTY -> throw MyObjectException(MyObjectException.Reason.NAME_EMPTY)
            MyObjectRules.NameError.TOO_LONG -> throw MyObjectException(MyObjectException.Reason.NAME_TOO_LONG)
            MyObjectRules.NameError.DUPLICATE -> throw MyObjectException(MyObjectException.Reason.NAME_DUPLICATE)
            null -> Unit
        }
    }

    companion object {
        private const val LIBRARY = "library.json"
        private const val ROOT = "my_objects"
        private const val CHILDREN = "children"
        private val instances = HashMap<String, MyObjectStore>()
        @Volatile private var legacyChecked = false

        /**
         * The store of one child learning profile (human request 2026-12-10: every child has their own
         * objects, so another account or another child never sees them): `files/my_objects/children/<childId>/`.
         */
        fun forChild(context: Context, childId: String): MyObjectStore = synchronized(this) {
            val root = File(context.applicationContext.filesDir, ROOT)
            if (!legacyChecked) { purgeLegacy(root); legacyChecked = true }
            val key = LocalChildKey.of(childId)
            instances.getOrPut(key) { MyObjectStore(File(File(root, CHILDREN), key)) }
        }

        /** Deletes the objects and photos of a child whose profile was deleted. */
        fun deleteChild(context: Context, childId: String) = synchronized(this) {
            val key = LocalChildKey.of(childId)
            instances.remove(key)
            File(File(File(context.applicationContext.filesDir, ROOT), CHILDREN), key).deleteRecursively()
        }

        /**
         * Before 2026-12-10 one library was shared by every account on the phone. Its owner is unknown, so it
         * is deleted instead of being shown to whoever signs in next.
         */
        private fun purgeLegacy(root: File) {
            root.listFiles()?.filter { it.name != CHILDREN }?.forEach { it.deleteRecursively() }
        }
    }
}

/** Newest added first; [objects] are oldest first, so equal times keep the later-added one first. */
fun newestFirst(objects: List<MyObject>): List<MyObject> = objects.asReversed().sortedByDescending { it.createdAt }

/** An object as the UI sees it; [ready] once it has enough photos to be recognised. */
data class MyObject(val id: String, val name: String, val photoIds: List<String>, val createdAt: Long = 0L) {
    val ready: Boolean get() = photoIds.size >= MyObjectRules.MIN_PHOTOS
}

class MyObjectException(val reason: Reason) : Exception(reason.name) {
    enum class Reason { NAME_EMPTY, NAME_TOO_LONG, NAME_DUPLICATE, TOO_MANY_OBJECTS, TOO_MANY_PHOTOS, NOT_FOUND, STORAGE }
}

@Serializable
private data class StoredPhoto(val id: String, val embedding: List<Float>)

@Serializable
private data class StoredObject(val id: String, val name: String, val createdAt: Long, val photos: List<StoredPhoto> = emptyList())

@Serializable
private data class StoredLibrary(val version: Int = 1, val objects: List<StoredObject> = emptyList())

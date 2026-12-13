package cn.router.dh.roadbook

import android.content.Context
import androidx.core.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface SavedRoadbookEntry {
    data class Available(val roadbook: Roadbook) : SavedRoadbookEntry
    data class Corrupt(val id: String, val cause: String) : SavedRoadbookEntry
}

interface SavedRoadbookRepository {
    suspend fun list(): List<SavedRoadbookEntry>
    suspend fun load(id: String): Roadbook
    suspend fun save(roadbook: Roadbook): Roadbook
    suspend fun rename(id: String, name: String): Roadbook
    suspend fun delete(id: String)
}

/** Keeps the unfinished F003 draft outside Android backup. */
class AtomicDraftRoadbookRepository(context: Context) : DraftRoadbookRepository {
    private val atomicFile = AtomicFile(File(context.applicationContext.noBackupFilesDir, DRAFT_FILE_NAME))
    private val mutex = Mutex()

    override suspend fun load(): Roadbook? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!atomicFile.baseFile.exists() && !atomicFile.backupFile.exists()) return@withLock null
            atomicFile.openRead().use { input ->
                RoadbookBinaryCodec.decode(input.readBoundedBytes())
            }
        }
    }

    override suspend fun save(roadbook: Roadbook) = withContext(Dispatchers.IO) {
        require(roadbook.status == RoadbookStatus.BUILDING)
        mutex.withLock { atomicWrite(atomicFile, RoadbookBinaryCodec.encode(roadbook)) }
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock { atomicFile.delete() }
    }

    private companion object {
        const val DRAFT_FILE_NAME = "unfinished-roadbook.bin"
    }
}

/** User-saved roadbooks live in filesDir and are therefore covered by Android app backup. */
class AtomicSavedRoadbookRepository(context: Context) : SavedRoadbookRepository {
    private val directory = File(context.applicationContext.filesDir, SAVED_DIRECTORY_NAME)
    private val mutex = Mutex()

    override suspend fun list(): List<SavedRoadbookEntry> = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!directory.exists() && !directory.mkdirs()) {
                throw IOException("Could not create the saved roadbook directory")
            }
            directory.listFiles()
                .orEmpty()
                .asSequence()
                .filter(File::isFile)
                .mapNotNull { file ->
                    when {
                        file.name.endsWith(FILE_EXTENSION) -> file.name.removeSuffix(FILE_EXTENSION)
                        file.name.endsWith("$FILE_EXTENSION.bak") ->
                            file.name.removeSuffix("$FILE_EXTENSION.bak")
                        else -> null
                    }
                }
                .distinct()
                .map { id ->
                    runCatching {
                        readRoadbook(id).let(SavedRoadbookEntry::Available)
                    }.getOrElse { error ->
                        SavedRoadbookEntry.Corrupt(id, error.message ?: "无法读取此路书")
                    }
                }
                .sortedByDescending { entry ->
                    when (entry) {
                        is SavedRoadbookEntry.Available -> entry.roadbook.updatedAtEpochMillis
                        is SavedRoadbookEntry.Corrupt -> atomicFileFor(entry.id).baseFile.lastModified()
                    }
                }
                .toList()
        }
    }

    override suspend fun load(id: String): Roadbook = withContext(Dispatchers.IO) {
        mutex.withLock { readRoadbook(id) }
    }

    override suspend fun save(roadbook: Roadbook): Roadbook = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureDirectory()
            val normalized = roadbook.copy(
                name = roadbook.name?.trim()?.takeIf(String::isNotEmpty) ?: defaultName(roadbook),
                updatedAtEpochMillis = System.currentTimeMillis().coerceAtLeast(roadbook.createdAtEpochMillis),
            )
            writeRoadbook(normalized)
            normalized
        }
    }

    override suspend fun rename(id: String, name: String): Roadbook = withContext(Dispatchers.IO) {
        mutex.withLock {
            val existing = readRoadbook(id)
            val normalizedName = name.trim().takeIf(String::isNotEmpty)
                ?: throw IllegalArgumentException("路书名称不能为空")
            val renamed = existing.rename(normalizedName, System.currentTimeMillis())
            writeRoadbook(renamed)
            renamed
        }
    }

    override suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val atomicFile = atomicFileFor(id)
            if (!atomicFile.baseFile.exists() && !atomicFile.backupFile.exists()) {
                throw IOException("路书不存在")
            }
            atomicFile.delete()
        }
    }

    private fun readRoadbook(id: String): Roadbook {
        val roadbook = atomicFileFor(id).openRead().use { input ->
            RoadbookBinaryCodec.decode(input.readBoundedBytes())
        }
        if (roadbook.id != id) throw IOException("路书文件标识不匹配")
        return roadbook
    }

    private fun writeRoadbook(roadbook: Roadbook) {
        ensureDirectory()
        require(roadbook.id.isNotBlank())
        atomicWrite(atomicFileFor(roadbook.id), RoadbookBinaryCodec.encode(roadbook))
    }

    private fun atomicFileFor(id: String): AtomicFile {
        require(id.matches(ID_PATTERN)) { "Invalid roadbook ID" }
        return AtomicFile(File(directory, id + FILE_EXTENSION))
    }

    private fun ensureDirectory() {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create the saved roadbook directory")
        }
    }

    private fun defaultName(roadbook: Roadbook): String {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            .format(Date(roadbook.createdAtEpochMillis))
        return "${roadbook.destination.name} · $date"
    }

    private companion object {
        const val SAVED_DIRECTORY_NAME = "roadbooks"
        const val FILE_EXTENSION = ".dhbook"
        val ID_PATTERN = Regex("[A-Za-z0-9_-]{1,128}")
    }
}

private val AtomicFile.backupFile: File
    get() = File("${baseFile.absolutePath}.bak")

private fun atomicWrite(atomicFile: AtomicFile, bytes: ByteArray) {
    val output = atomicFile.startWrite()
    try {
        output.write(bytes)
        atomicFile.finishWrite(output)
    } catch (error: Throwable) {
        atomicFile.failWrite(output)
        throw error
    }
}

private fun java.io.InputStream.readBoundedBytes(maxBytes: Int = MAX_ROADBOOK_FILE_BYTES): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    var total = 0
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        total += count
        if (total > maxBytes) throw IOException("路书文件过大")
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}

private const val MAX_ROADBOOK_FILE_BYTES = 32 * 1024 * 1024

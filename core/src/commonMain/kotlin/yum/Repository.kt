package yum

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path.Companion.toPath

interface Disk {
    fun read(): String?

    fun write(data: String)
}

class PrivateFile(directory: String) : Disk {
    private val fs = FileSystem.SYSTEM
    private val path = directory.toPath() / "yumemo-v1.json"

    override fun read() = if (fs.exists(path)) fs.read(path) { readUtf8() } else null

    override fun write(data: String) {
        val temp = path.parent!! / "yumemo-v1.tmp"
        fs.write(temp) { writeUtf8(data) }
        fs.atomicMove(temp, path)
    }
}

class Repository(
    private val disk: Disk,
    private val source: ProductSource? = null,
    private val diskDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : AutoCloseable {
    val provider = source?.name
    private val requests = MutableStateFlow<Map<String, LookupState>>(emptyMap())
    val lookups = requests.asStateFlow()
    private val slots = Semaphore(2)

    private val lock = Mutex()
    private val current = MutableStateFlow(Stock())
    val stock = current.asStateFlow()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun load() =
        lock.withLock {
            current.value =
                withContext(diskDispatcher) {
                    disk.read()?.let { json.decodeFromString<Stock>(it) } ?: Stock()
                }
        }

    suspend fun update(change: (Stock) -> Stock) =
        lock.withLock {
            val before = current.value
            val after = change(before)
            save(after)
            // An explicit edit, commit, removal or change of consent retires the request.
            // Scanning another frame only adds local evidence and uses the separate path below.
            requests.update { active ->
                active.filterKeys { id ->
                    after.lookupProvider == provider && after.find(id) === before.find(id)
                }
            }
        }

    suspend fun scan(
        mark: Mark,
        day: LocalDate,
        sample: List<Int> = emptyList(),
        suggestions: List<LocalDate> = emptyList(),
    ) {
        val id = mark.id
        val loading = LookupState.Loading()
        val client =
            lock.withLock {
                val before = current.value
                save(before.scan(mark, day, sample, suggestions))
                if (
                    before.find(id) != null ||
                        source == null ||
                        before.lookupProvider != source.name
                )
                    return
                requests.update { it + (id to loading) }
                source
            }
        // No network I/O under the disk lock, no durable retry queue containing serials.
        try {
            val result =
                slots.withPermit {
                    if (requests.value[id] !== loading) return
                    fetch(client, mark.code)
                }
            lock.withLock {
                if (requests.value[id] !== loading) return
                val state =
                    when (result) {
                        is LookupResult.Found -> {
                            save(current.value.edit(id) { it.enrichedBy(client.name, result) })
                            if (result.expiry == null) LookupState.NoExpiry else null
                        }
                        LookupResult.NotFound -> LookupState.NotFound
                        LookupResult.Offline -> LookupState.Offline
                        LookupResult.Unavailable -> LookupState.Unavailable
                    }
                requests.update { if (state == null) it - id else it + (id to state) }
            }
        } finally {
            requests.update { if (it[id] === loading) it - id else it }
        }
    }

    private suspend fun fetch(client: ProductSource, code: String): LookupResult =
        try {
            withTimeoutOrNull(8_000) { client.lookup(code) } ?: LookupResult.Unavailable
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            LookupResult.Unavailable
        }

    private suspend fun save(next: Stock) {
        if (next == current.value) return
        withContext(diskDispatcher) { disk.write(json.encodeToString(Stock.serializer(), next)) }
        current.value = next
    }

    override fun close() {
        source?.close()
    }
}

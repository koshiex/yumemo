package yum.network

import io.ktor.client.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.*
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate
import kotlinx.io.readByteArray
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import yum.LookupResult
import yum.ProductSource

private const val ENDPOINT = "https://markznak.ru/api/check-code"
private const val MAX_RESPONSE = 128 * 1024L

/** Adapter for the public form. No images, receipts or sale status enter the inventory. */
class MarkZnakSource internal constructor(createClient: () -> HttpClient) : ProductSource {
    constructor() : this(::platformClient)

    override val name = "MarkZnak"
    private val client = lazy(createClient)
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun lookup(code: String): LookupResult =
        try {
            client.value
                .preparePost(ENDPOINT) {
                    contentType(ContentType.Application.Json)
                    setBody(json.encodeToString(mapOf("code" to code)))
                }
                .execute { response ->
                    if (response.status != HttpStatusCode.OK)
                        return@execute LookupResult.Unavailable
                    val bytes =
                        response.bodyAsChannel().readRemaining(MAX_RESPONSE + 1).readByteArray()
                    if (bytes.size > MAX_RESPONSE) return@execute LookupResult.Unavailable
                    val reply = json.decodeFromString<Reply>(bytes.decodeToString())
                    reply.toResult(code.substring(2, 16))
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.isOffline()) LookupResult.Offline else LookupResult.Unavailable
        }

    override fun close() {
        if (client.isInitialized()) client.value.close()
    }
}

@Serializable
private data class Reply(
    val ok: Boolean,
    val found: Boolean,
    val gtin: String? = null,
    val product: Product? = null,
) {
    fun toResult(expected: String): LookupResult {
        if (!ok) return LookupResult.Unavailable
        if (!found) return LookupResult.NotFound
        if (gtin != null && gtin.padStart(14, '0') != expected) return LookupResult.Unavailable
        val p = product ?: return LookupResult.Unavailable
        val date =
            p.expiration
                ?.takeIf { it.length == 10 }
                ?.let {
                    LocalDate.Formats.ISO.parseOrNull(it)?.takeIf { day -> day.year in 1900..9999 }
                }
        return LookupResult.Found(p.name.clean(), p.brand.clean(), date)
    }

    private fun String?.clean() = this?.trim()?.takeIf { it.isNotEmpty() }?.take(256)
}

@Serializable
private data class Product(
    val name: String? = null,
    val brand: String? = null,
    val expiration: String? = null,
)

internal expect fun platformClient(): HttpClient

internal expect fun Exception.isOffline(): Boolean

internal fun HttpClientConfig<*>.configureLookup() {
    followRedirects = false
    install(HttpTimeout) {
        connectTimeoutMillis = 3_000
        requestTimeoutMillis = 7_500
    }
}

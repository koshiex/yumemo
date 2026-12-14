package yum.network

import io.ktor.client.*
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlin.test.*
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.*
import yum.LookupResult

class MarkZnakTest {
    private val code = "010460123456789321A'\"\\BC\u001d93AZ91"

    private suspend fun query(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ): LookupResult {
        val source = MarkZnakSource {
            HttpClient(MockEngine) {
                configureLookup()
                engine {
                    addHandler { request ->
                        assertEquals(HttpMethod.Post, request.method)
                        assertEquals("https://markznak.ru/api/check-code", request.url.toString())
                        assertTrue(
                            request.body.contentType?.match(ContentType.Application.Json) == true
                        )
                        val payload =
                            Json.parseToJsonElement(request.body.toByteArray().decodeToString())
                        assertEquals(buildJsonObject { put("code", code) }, payload)
                        respond(
                            body,
                            status,
                            headersOf(HttpHeaders.Location, "https://example.invalid/"),
                        )
                    }
                }
            }
        }
        return source.use { it.lookup(code) }
    }

    @Test
    fun readsPackageDateEvenForSoldProductsAndIgnoresUnrelatedFields() = runTest {
        val json =
            """{"ok":true,"found":true,"gtin":"04601234567893","status":"item_sold_remote",
            "expiration":10,"sold_info":{"date":"2025-04-01"},
            "product":{"name":" Молоко ","brand":"Ферма","category":"milk","expiration":"2027-04-13"}}"""
        assertEquals(LookupResult.Found("Молоко", "Ферма", LocalDate(2027, 4, 13)), query(json))
        assertEquals(
            LookupResult.Unavailable,
            query(json.replace("04601234567893", "04601234567894")),
        )
    }

    @Test
    fun invalidOrMissingDateStillReturnsTitle() = runTest {
        for (date in listOf("null", "\"2027-02-31\"", "\"2027-01-16T00:00Z\"", "\"\"")) {
            assertEquals(
                LookupResult.Found("Вода", null, null),
                query(
                    """{"ok":true,"found":true,"product":{"name":"Вода","brand":" ","expiration":$date}}"""
                ),
            )
        }
    }

    @Test
    fun notFoundIsDistinctFromBrokenOrBlockedService() = runTest {
        assertEquals(LookupResult.NotFound, query("""{"ok":true,"found":false}"""))
        for (bad in
            listOf("bad", "{}", """{"ok":false,"found":false}""", """{"ok":true,"found":true}""")) {
            assertEquals(LookupResult.Unavailable, query(bad))
        }
        for (status in listOf(307, 403, 429, 503)) {
            assertEquals(
                LookupResult.Unavailable,
                query("""{"ok":true,"found":false}""", HttpStatusCode.fromValue(status)),
            )
        }
    }
}

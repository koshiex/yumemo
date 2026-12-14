package yum.network

import kotlin.test.*
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import yum.*

/** Opt-in only: supply the public demo from the provider's page, never a private scan. */
class PublicDemoTest {
    @Test
    fun publicFormResponds() {
        val example = System.getenv("MARKZNAK_PUBLIC_SAMPLE").orEmpty()
        assumeTrue(example.isNotEmpty())
        runBlocking {
            MarkZnakSource().use { source ->
                val result = source.lookup(example)
                assertTrue(result is LookupResult.Found || result == LookupResult.NotFound)
                println(
                    "found=${result is LookupResult.Found}, name=${(result as? LookupResult.Found)?.name != null}, date=${(result as? LookupResult.Found)?.expiry != null}"
                )
            }
        }
    }
}

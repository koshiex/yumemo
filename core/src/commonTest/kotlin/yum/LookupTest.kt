package yum

import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import kotlinx.datetime.*

class LookupTest {
    private val day = LocalDate(2027, 1, 15)
    private val tomorrow = LocalDate(2027, 1, 16)
    private val code = "010460123456789321TEST01\u001d93AZ91"
    private val first = parseMark("]d2\u001d$code")!!
    private val second = parseMark(code.replace("TEST01", "TEST02"))!!
    private val milk = LookupResult.Found("Молоко", "Ферма", tomorrow)

    private class Fake(
        override val name: String = "Test",
        val respond: suspend (String) -> LookupResult,
    ) : ProductSource {
        val inputs = mutableListOf<String>()

        override suspend fun lookup(code: String): LookupResult {
            inputs += code
            return respond(code)
        }
    }

    private suspend fun TestScope.enabled(
        source: ProductSource,
        disk: Disk = RulesTest.MemoryDisk(),
    ) =
        Repository(disk, source, StandardTestDispatcher(testScheduler)).also { repo ->
            repo.update { it.copy(lookupProvider = source.name) }
        }

    @Test
    fun onlyNewPackagesWithProviderSpecificConsentLeaveDevice() = runTest {
        val disk = RulesTest.MemoryDisk()
        val source = Fake { milk }
        val repo = Repository(disk, source)
        repo.scan(first, day)
        repo.update { it.copy(lookupProvider = "") }
        repo.scan(second, day)
        assertTrue(source.inputs.isEmpty())
        repo.update { it.discard().copy(lookupProvider = source.name) }
        val other = Fake("Other") { milk }
        val swapped = Repository(disk, other)
        swapped.load()
        swapped.scan(first, day)
        assertTrue(other.inputs.isEmpty())
        swapped.update { it.discard().copy(lookupProvider = other.name) }
        swapped.scan(first, day)
        swapped.scan(first, day)
        swapped.update { it.commit(day) }
        swapped.scan(first, tomorrow)
        assertEquals(listOf(code), other.inputs)
        val reloaded = Repository(disk).also { it.load() }.stock.value.items.single()
        assertEquals("Молоко", reloaded.name)
        assertEquals("Ферма", reloaded.brand)
        assertEquals(tomorrow, reloaded.expiry)
        assertEquals(Origin.Online, reloaded.source)
        assertEquals("Other", reloaded.online?.provider)
        assertNull(reloaded.purchased)
        for (secret in listOf("TEST01", "AZ91")) {
            assertFalse(secret in disk.content!!)
            assertFalse(secret in first.toString())
        }
    }

    @Test
    fun slowResponseDoesNotBlockDiskOrMixSameGtinPackages() = runTest {
        val release = CompletableDeferred<Unit>()
        val source = Fake {
            if (it == code) {
                release.await()
                milk
            } else milk.copy(expiry = day)
        }
        val repo = enabled(source)
        val pending = launch { repo.scan(first, day) }
        repo.stock.first { it.draft.isNotEmpty() }
        assertIs<LookupState.Loading>(repo.lookups.value[first.id])
        repo.scan(first, day, suggestions = listOf(day))
        repo.scan(second, day)
        assertEquals(2, repo.stock.value.draft.size)
        assertEquals(day, repo.stock.value.find(second.id)?.expiry)
        assertIs<LookupState.Loading>(repo.lookups.value[first.id])
        release.complete(Unit)
        pending.join()
        val conflict = repo.stock.value.find(first.id)!!
        assertNull(conflict.expiry)
        assertEquals(listOf(day), conflict.suggestions)
        assertEquals(tomorrow, conflict.online?.date)
        assertEquals(2, source.inputs.size)
    }

    @Test
    fun conflictsDoNotScheduleRemindersInEitherArrivalOrder() = runTest {
        val repo = enabled(Fake { milk })
        val dated = parseMark("$code\u001d17270115")!!
        repo.scan(dated, day)
        repo.scan(second, day)
        repo.scan(second, day, suggestions = listOf(day))
        val draft = repo.stock.value.draft
        assertEquals(day, draft.first().codeExpiry)
        assertEquals(listOf(day), draft.last().suggestions)
        assertTrue(draft.all { it.expiry == null && it.online?.date == tomorrow })
        repo.update { it.copy(rules = Rules(enabled = true)).commit(day) }
        assertTrue(repo.stock.value.notices(day.atTime(8, 0)).isEmpty())
        assertTrue(repo.lookups.value.isEmpty())
    }

    @Test
    fun matchingEvidenceAndKnownNamesArePreserved() = runTest {
        val repo = enabled(Fake { milk })
        repo.scan(first, day, suggestions = listOf(tomorrow))
        assertEquals(tomorrow, repo.stock.value.draft.single().expiry)
        repo.update { it.edit(first.id) { row -> row.copy(name = "Любимое") }.commit(day) }
        repo.scan(second, day)
        assertEquals("Любимое", repo.stock.value.draft.single().name)
    }

    @Test
    fun staleResponseCannotUndoEditDeletionCommitOrRevocation() = runTest {
        val mutations =
            listOf<(Stock) -> Stock>(
                {
                    it.edit(first.id) { row ->
                        row.copy(name = "Моё", expiry = day, source = Origin.Manual)
                    }
                },
                { it.remove(first.id) },
                { it.commit(day) },
                { it.copy(lookupProvider = "") },
            )
        for (mutate in mutations) {
            val gate = CompletableDeferred<Unit>()
            val repo =
                enabled(
                    Fake {
                        gate.await()
                        milk
                    }
                )
            val pending = launch { repo.scan(first, day) }
            repo.stock.first { it.draft.isNotEmpty() }
            repo.update(mutate)
            val before = repo.stock.value
            gate.complete(Unit)
            pending.join()
            assertEquals(before, repo.stock.value)
            assertTrue(repo.lookups.value.isEmpty())
        }
    }

    @Test
    fun discardAndRescanOfSameCodeCannotAdoptFirstResponse() = runTest {
        val gate = CompletableDeferred<Unit>()
        var count = 0
        val repo =
            enabled(
                Fake {
                    if (++count == 1) {
                        gate.await()
                        milk
                    } else LookupResult.NotFound
                }
            )
        val pending = launch { repo.scan(first, day) }
        repo.stock.first { it.draft.isNotEmpty() }
        repo.update { it.discard() }
        repo.scan(first, day)
        gate.complete(Unit)
        pending.join()
        assertNull(repo.stock.value.draft.single().expiry)
        assertEquals(LookupState.NotFound, repo.lookups.value[first.id])
    }

    @Test
    fun timeoutIsNotADiskErrorAndCancellationDoesNotLeaveLoading() = runTest {
        val repo = enabled(Fake { awaitCancellation() })
        repo.scan(first, day)
        assertEquals(LookupState.Unavailable, repo.lookups.value[first.id])
        val pending = launch { repo.scan(second, day) }
        repo.stock.first { it.draft.size == 2 }
        pending.cancelAndJoin()
        assertNull(repo.lookups.value[second.id])
        assertEquals(2, repo.stock.value.draft.size)
    }

    @Test
    fun previousInventoryHasNoImplicitConsent() = runTest {
        val disk =
            RulesTest.MemoryDisk().apply {
                content =
                    """{"records":[{"id":"old","gtin":"123","place":1,"name":"Сыр","added":"2026-12-13","anchor":"2026-12-13","expiry":"2027-01-16","source":"Manual"}]}"""
            }
        val source = Fake { milk }
        val repo = Repository(disk, source)
        repo.load()
        repo.scan(first, day)
        assertNull(repo.stock.value.lookupProvider)
        assertEquals(tomorrow, repo.stock.value.items.single().expiry)
        assertTrue(source.inputs.isEmpty())
    }

    @Test
    fun revokedConsentStopsTheQueueAndIgnoresAlreadySentReplies() = runTest {
        val gate = CompletableDeferred<Unit>()
        val source = Fake {
            gate.await()
            milk
        }
        val repo = enabled(source)
        val jobs =
            (1..4).map { n ->
                val mark = parseMark(code.replace("TEST01", "TEST0$n"))!!
                launch { repo.scan(mark, day) }
            }
        repo.stock.first { it.draft.size == 4 }
        assertEquals(2, source.inputs.size)
        repo.update { it.copy(lookupProvider = "") }
        gate.complete(Unit)
        jobs.joinAll()
        assertEquals(2, source.inputs.size)
        assertTrue(repo.stock.value.draft.all { it.expiry == null })
        assertTrue(repo.lookups.value.isEmpty())
    }

    @Test
    fun labelsInOpenEditorCannotSilentlyConflictWithALateReply() = runTest {
        val repo = enabled(Fake { milk })
        repo.scan(first, day)
        val item = repo.stock.value.draft.single()
        assertNull(item.proposedExpiry(listOf(day)))
        assertEquals(tomorrow, item.proposedExpiry(listOf(tomorrow)))
        assertEquals(tomorrow, item.copy(reviewed = true).proposedExpiry(listOf(day)))
    }

    @Test
    fun partialAndFailedLookupsRetainLocalEvidenceAndSupportingFields() = runTest {
        val cases =
            listOf<Pair<LookupResult, LookupState>>(
                milk.copy(expiry = null) to LookupState.NoExpiry,
                LookupResult.NotFound to LookupState.NotFound,
                LookupResult.Offline to LookupState.Offline,
                LookupResult.Unavailable to LookupState.Unavailable,
            )
        for ((response, state) in cases) {
            val repo = enabled(Fake { response })
            repo.scan(first, day, suggestions = listOf(day))
            val item = repo.stock.value.draft.single()
            if (state == LookupState.NoExpiry) assertEquals("Молоко", item.name)
            assertNull(item.expiry)
            assertEquals(listOf(day), item.suggestions)
            assertEquals(state, repo.lookups.value[first.id])
        }
    }
}

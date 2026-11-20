package com.dansplugins.factionsystem.faction

import com.dansplugins.factionsystem.MedievalFactions
import com.dansplugins.factionsystem.anyArg
import com.dansplugins.factionsystem.api.event.FactionDisbandAttemptEvent
import com.dansplugins.factionsystem.area.MfBlockPosition
import com.dansplugins.factionsystem.claim.MfClaimService
import com.dansplugins.factionsystem.claim.MfEmbassyService
import com.dansplugins.factionsystem.event.faction.FactionCreateEvent
import com.dansplugins.factionsystem.event.faction.FactionDeletedEvent
import com.dansplugins.factionsystem.event.faction.FactionDescriptionChangeEvent
import com.dansplugins.factionsystem.event.faction.FactionDisbandEvent
import com.dansplugins.factionsystem.event.faction.FactionJoinEvent
import com.dansplugins.factionsystem.event.faction.FactionLeaveEvent
import com.dansplugins.factionsystem.event.faction.FactionPrefixChangeEvent
import com.dansplugins.factionsystem.event.faction.FactionRenameEvent
import com.dansplugins.factionsystem.exception.EventCancelledException
import com.dansplugins.factionsystem.faction.field.MfFactionField
import com.dansplugins.factionsystem.faction.flag.MfFlagValues
import com.dansplugins.factionsystem.faction.flag.MfFlags
import com.dansplugins.factionsystem.faction.permission.MfFactionPermissions
import com.dansplugins.factionsystem.faction.role.MfFactionRole
import com.dansplugins.factionsystem.faction.role.MfFactionRoleId
import com.dansplugins.factionsystem.faction.role.MfFactionRoles
import com.dansplugins.factionsystem.failure.OptimisticLockingFailureException
import com.dansplugins.factionsystem.failure.ServiceFailure
import com.dansplugins.factionsystem.failure.ServiceFailureType.CONFLICT
import com.dansplugins.factionsystem.failure.ServiceFailureType.GENERAL
import com.dansplugins.factionsystem.failure.ServiceFailureType.NOT_FOUND
import com.dansplugins.factionsystem.gate.MfGateService
import com.dansplugins.factionsystem.lang.Language
import com.dansplugins.factionsystem.locks.MfLockService
import com.dansplugins.factionsystem.locks.MfLockedBlock
import com.dansplugins.factionsystem.map.MapService
import com.dansplugins.factionsystem.player.MfPlayer
import com.dansplugins.factionsystem.player.MfPlayerId
import com.dansplugins.factionsystem.relationship.MfFactionRelationshipService
import com.dansplugins.factionsystem.service.Services
import dev.forkhandles.result4k.Failure
import dev.forkhandles.result4k.Result4k
import dev.forkhandles.result4k.Success
import org.bukkit.Server
import org.bukkit.configuration.file.FileConfiguration
import org.bukkit.event.Cancellable
import org.bukkit.event.Event
import org.bukkit.plugin.PluginManager
import org.bukkit.scheduler.BukkitScheduler
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import java.util.UUID
import java.util.logging.Logger
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Characterises MfFactionService: what the in-memory cache holds, which events a save raises, what a cancelled event
 * or a failed write leaves behind, and what is removed with a faction.
 */
class MfFactionServiceTest {

    /** Stands in for storage: a write returns the next version, as both real repositories do. */
    private inner class FakeRepository(vararg stored: MfFaction) : MfFactionRepository {
        val factions = stored.associateBy(MfFaction::id).toMutableMap()
        val upserted = mutableListOf<MfFaction>()
        val deleted = mutableListOf<MfFactionId>()
        val ownedLocks = mutableListOf<MfLockedBlock>()
        val removedLockOwners = mutableListOf<Set<MfPlayerId>>()
        var failure: Exception? = null

        /** When set, a write whose version is not the stored one is refused, as both real repositories refuse it. */
        var checkVersions = false

        override fun getFaction(id: MfFactionId) = factions[id]
        override fun getFaction(name: String) = factions.values.firstOrNull { it.name == name }
        override fun getFaction(playerId: MfPlayerId) = factions.values.firstOrNull { faction ->
            faction.members.any { it.playerId == playerId }
        }
        override fun getFactions() = factions.values.toList()

        override fun upsert(faction: MfFaction): MfFaction {
            failure?.let { throw it }
            val stored = factions[faction.id]
            if (checkVersions && stored != null && stored.version != faction.version) {
                throw OptimisticLockingFailureException("Invalid version: ${faction.version}")
            }
            upserted += faction
            val saved = faction.copy(version = faction.version + 1)
            factions[saved.id] = saved
            return saved
        }

        override fun upsertAll(factions: List<MfFaction>, departedLockOwners: Set<MfPlayerId>): List<MfFaction> {
            require(factions.size == 1) { "This fixture exercises single-faction transactions" }
            // A rejected write cannot remove locks; successful cleanup shares the repository commit.
            val saved = upsert(factions.single())
            ownedLocks.removeAll { it.playerId in departedLockOwners }
            removedLockOwners += departedLockOwners.toSet()
            return listOf(saved)
        }

        override fun delete(factionId: MfFactionId) {
            failure?.let { throw it }
            deleted += factionId
            factions.remove(factionId)
        }
    }

    private lateinit var plugin: MedievalFactions
    private lateinit var config: FileConfiguration
    private lateinit var server: Server
    private lateinit var scheduler: BukkitScheduler
    private lateinit var services: Services
    private lateinit var lockService: MfLockService
    private lateinit var claimService: MfClaimService
    private lateinit var gateService: MfGateService
    private lateinit var embassyService: MfEmbassyService
    private lateinit var relationshipService: MfFactionRelationshipService
    private lateinit var flags: MfFlags
    private lateinit var memberRole: MfFactionRole

    private val raisedEvents = mutableListOf<Event>()
    private var cancelWhen: (Event) -> Boolean = { false }

    private val factionId = MfFactionId("faction")
    private val owner = MfPlayerId(UUID.randomUUID().toString())
    private val member = MfPlayerId(UUID.randomUUID().toString())

    @BeforeTest
    fun setUp() {
        raisedEvents.clear()
        cancelWhen = { false }

        plugin = mock(MedievalFactions::class.java)
        `when`(plugin.logger).thenReturn(mock(Logger::class.java))
        val language = mock(Language::class.java) { invocation -> invocation.arguments.firstOrNull() as? String ?: "" }
        `when`(plugin.language).thenReturn(language)

        config = mock(FileConfiguration::class.java)
        `when`(config.getBoolean("factions.allowNeutrality")).thenReturn(true)
        `when`(config.getBoolean("factions.allowLeaderlessFactions")).thenReturn(true)
        `when`(plugin.config).thenReturn(config)

        val permissions = MfFactionPermissions(plugin)
        `when`(plugin.factionPermissions).thenReturn(permissions)
        flags = MfFlags(plugin)
        `when`(plugin.flags).thenReturn(flags)

        server = mock(Server::class.java)
        scheduler = mock(BukkitScheduler::class.java)
        val pluginManager = mock(PluginManager::class.java)
        `when`(plugin.server).thenReturn(server)
        `when`(server.scheduler).thenReturn(scheduler)
        `when`(server.pluginManager).thenReturn(pluginManager)
        doAnswer { invocation ->
            val event = invocation.getArgument<Event>(0)
            raisedEvents += event
            if (cancelWhen(event)) (event as Cancellable).isCancelled = true
            null
        }.`when`(pluginManager).callEvent(any())

        lockService = mock(MfLockService::class.java)
        doAnswer { invocation -> invocation.getArgument<() -> Any?>(0).invoke() }
            .`when`(lockService).withMutationLock<Any?>(anyArg())
        claimService = mock(MfClaimService::class.java)
        gateService = mock(MfGateService::class.java)
        embassyService = mock(MfEmbassyService::class.java)
        relationshipService = mock(MfFactionRelationshipService::class.java)

        services = mock(Services::class.java)
        `when`(services.lockService).thenReturn(lockService)
        `when`(services.claimService).thenReturn(claimService)
        `when`(services.gateService).thenReturn(gateService)
        `when`(services.embassyService).thenReturn(embassyService)
        `when`(services.factionRelationshipService).thenReturn(relationshipService)
        `when`(plugin.services).thenReturn(services)
        `when`(plugin.servicesOrNull).thenReturn(services)

        memberRole = MfFactionRole(plugin, id = MfFactionRoleId("role"), name = "Member")
    }

    private fun faction(
        id: MfFactionId = factionId,
        name: String = "Avalon",
        members: List<MfPlayerId> = listOf(owner, member),
        flagValues: Map<String, Any?> = emptyMap(),
        applications: List<MfFactionApplication> = emptyList()
    ) = MfFaction(
        plugin,
        id = id,
        name = name,
        description = "A faction",
        prefix = "AV",
        members = members.map { MfFactionMember(it, memberRole) },
        flags = MfFlagValues(plugin, flagValues),
        roles = MfFactionRoles(memberRole.id, listOf(memberRole)),
        defaultPermissionsByName = emptyMap(),
        applications = applications,
        primaryOwnerId = members.firstOrNull()
    )

    private fun lockedBy(playerId: MfPlayerId, x: Int): MfLockedBlock {
        val position = MfBlockPosition(UUID.randomUUID(), x, 64, 0)
        return MfLockedBlock(block = position, chunkX = 0, chunkZ = 0, playerId = playerId, accessors = emptyList())
    }

    private fun <T> failureOf(result: Result4k<T, ServiceFailure>): ServiceFailure = when (result) {
        is Failure -> result.reason
        is Success -> fail("expected a failure but was $result")
    }

    private fun <T> valueOf(result: Result4k<T, ServiceFailure>): T = when (result) {
        is Success -> result.value
        is Failure -> fail("expected a success but was ${result.reason}")
    }

    // Loading

    @Test
    fun loadsStoredFactionsIntoTheCache() {
        val stored = faction()
        val service = MfFactionService(plugin, FakeRepository(stored))

        assertEquals(listOf(stored.id), service.factions.map(MfFaction::id))
        assertSame(stored, service.getFaction(stored.id))
    }

    @Test
    fun neutralFactionsAreLeftAloneWhileNeutralityIsAllowed() {
        val repository = FakeRepository(faction(flagValues = mapOf("neutral" to true)))

        MfFactionService(plugin, repository)

        assertTrue(repository.upserted.isEmpty())
    }

    @Test
    fun onlyNeutralFactionsAreRewrittenWhenNeutralityIsNotAllowed() {
        `when`(config.getBoolean("factions.allowNeutrality")).thenReturn(false)
        val neutral = faction(flagValues = mapOf("neutral" to true))
        val other = faction(id = MfFactionId("other"), name = "Other", members = emptyList())
        val repository = FakeRepository(neutral, other)

        val service = MfFactionService(plugin, repository)

        assertEquals(listOf(neutral.id), repository.upserted.map(MfFaction::id))
        val updated = assertNotNull(service.getFaction(neutral.id))
        assertFalse(updated.flags[flags.isNeutral])
        assertEquals(neutral.version + 1, updated.version)
    }

    // Startup builds this service before plugin.services is assigned, so clearing the flag must not read it (#2147).
    @Test
    fun startupClearsEveryNeutralFactionBeforeServicesAreAssigned() {
        `when`(config.getBoolean("factions.allowNeutrality")).thenReturn(false)
        `when`(plugin.services).thenThrow(UninitializedPropertyAccessException("services"))
        val first = faction(flagValues = mapOf("neutral" to true))
        val second = faction(id = MfFactionId("second"), name = "Second", members = emptyList(), flagValues = mapOf("neutral" to true))
        val repository = FakeRepository(first, second)

        val service = MfFactionService(plugin, repository)

        assertEquals(setOf(first.id, second.id), repository.upserted.map(MfFaction::id).toSet())
        assertFalse(assertNotNull(service.getFaction(first.id)).flags[flags.isNeutral])
        assertFalse(assertNotNull(service.getFaction(second.id)).flags[flags.isNeutral])
        assertEquals(first.version + 1, service.getFaction(first.id)?.version)
    }

    @Test
    fun aRefusedNeutralityWriteStopsStartup() {
        `when`(config.getBoolean("factions.allowNeutrality")).thenReturn(false)
        val repository = FakeRepository(faction(flagValues = mapOf("neutral" to true)))
        repository.failure = OptimisticLockingFailureException("stale")

        assertFailsWith<OptimisticLockingFailureException> { MfFactionService(plugin, repository) }
    }

    // Lookups

    @Test
    fun aNameLookupIsCaseSensitive() {
        val service = MfFactionService(plugin, FakeRepository(faction()))

        assertNotNull(service.getFaction("Avalon"))
        assertNull(service.getFaction("avalon"))
    }

    @Test
    fun aNameSharedByTwoFactionsFindsNeither() {
        val service = MfFactionService(
            plugin,
            FakeRepository(faction(), faction(id = MfFactionId("twin"), members = emptyList()))
        )

        assertNull(service.getFaction("Avalon"))
    }

    @Test
    fun aPlayerLookupFindsTheFactionTheyBelongTo() {
        val service = MfFactionService(plugin, FakeRepository(faction()))

        assertEquals(factionId, service.getFaction(member)?.id)
        assertNull(service.getFaction(MfPlayerId("stranger")))
    }

    @Test
    fun aPlayerInTwoFactionsFindsNeither() {
        val service = MfFactionService(
            plugin,
            FakeRepository(faction(), faction(id = MfFactionId("twin"), name = "Twin", members = listOf(member)))
        )

        assertNull(service.getFaction(member))
    }

    // Saving a new faction

    @Test
    fun savingANewFactionRaisesCreateAndCachesTheStoredVersion() {
        val repository = FakeRepository()
        val service = MfFactionService(plugin, repository)

        val saved = valueOf(service.save(faction()))

        assertEquals(1, saved.version)
        assertIs<FactionCreateEvent>(raisedEvents.single())
        assertEquals(1, service.getFaction(factionId)?.version)
    }

    @Test
    fun aCreateListenerCanReplaceTheFactionThatIsStored() {
        val repository = FakeRepository()
        val service = MfFactionService(plugin, repository)
        val replacement = faction(name = "Replaced")
        cancelWhen = { event ->
            (event as? FactionCreateEvent)?.faction = replacement
            false
        }

        val saved = valueOf(service.save(faction()))

        assertEquals("Replaced", saved.name)
        assertEquals("Replaced", repository.upserted.single().name)
    }

    @Test
    fun aCancelledCreateStoresNothing() {
        val repository = FakeRepository()
        val service = MfFactionService(plugin, repository)
        cancelWhen = { it is FactionCreateEvent }

        val failure = failureOf(service.save(faction()))

        assertEquals(GENERAL, failure.type)
        assertIs<EventCancelledException>(failure.cause)
        assertTrue(repository.upserted.isEmpty())
        assertNull(service.getFaction(factionId))
    }

    @Test
    fun aNewFactionsEventIsAsyncOnlyOffTheMainThread() {
        val service = MfFactionService(plugin, FakeRepository())

        `when`(server.isPrimaryThread).thenReturn(false)
        service.save(faction())
        `when`(server.isPrimaryThread).thenReturn(true)
        service.save(faction(id = MfFactionId("other"), members = emptyList()))

        assertEquals(listOf(true, false), raisedEvents.map(Event::isAsynchronous))
    }

    @Test
    fun createFactionFillsInDefaultsAndSaves() {
        val repository = FakeRepository()
        val service = MfFactionService(plugin, repository)

        val created = valueOf(service.createFaction("Avalon", id = factionId.value))

        assertEquals(factionId, created.id)
        assertEquals("Avalon", created.name)
        assertEquals("", created.description)
        assertTrue(created.members.isEmpty())
        // The default colour is random, so the names are compared rather than the values.
        assertEquals(flags.defaults().valuesByName.keys, created.flags.valuesByName.keys)
        assertEquals(3, created.roles.size)
        assertEquals(1, repository.upserted.size)
    }

    // Saving an existing faction

    @Test
    fun savingAnUnchangedFactionRaisesNoEvent() {
        val stored = faction()
        val repository = FakeRepository(stored)

        valueOf(MfFactionService(plugin, repository).save(stored))

        assertTrue(raisedEvents.isEmpty())
        assertEquals(1, repository.upserted.size)
    }

    @Test
    fun eachChangedFieldRaisesItsOwnEvent() {
        val stored = faction()
        val service = MfFactionService(plugin, FakeRepository(stored))

        valueOf(service.save(stored.copy(name = "Renamed", description = "Changed", prefix = "RN")))

        assertEquals(
            listOf(FactionRenameEvent::class, FactionDescriptionChangeEvent::class, FactionPrefixChangeEvent::class),
            raisedEvents.map { it::class }
        )
    }

    @Test
    fun aCancelledFieldChangeLeavesTheStoredFactionAsItWas() {
        val stored = faction()
        listOf<Pair<(Event) -> Boolean, MfFaction>>(
            { event: Event -> event is FactionRenameEvent } to stored.copy(name = "Renamed"),
            { event: Event -> event is FactionDescriptionChangeEvent } to stored.copy(description = "Changed"),
            { event: Event -> event is FactionPrefixChangeEvent } to stored.copy(prefix = "RN"),
            { event: Event -> event is FactionJoinEvent } to stored.copy(members = stored.members + MfFactionMember(MfPlayerId("new"), memberRole)),
            { event: Event -> event is FactionLeaveEvent } to stored.copy(members = stored.members.take(1))
        ).forEach { (cancel, change) ->
            val repository = FakeRepository(stored)
            val service = MfFactionService(plugin, repository)
            cancelWhen = cancel

            val failure = failureOf(service.save(change))

            assertEquals(GENERAL, failure.type)
            assertIs<EventCancelledException>(failure.cause)
            assertTrue(repository.upserted.isEmpty())
            assertSame(stored, service.getFaction(factionId))
        }
    }

    @Test
    fun aNewMemberRaisesOneJoinForThatPlayer() {
        val stored = faction()
        val joining = MfPlayerId("joining")
        val service = MfFactionService(plugin, FakeRepository(stored))

        valueOf(service.save(stored.copy(members = stored.members + MfFactionMember(joining, memberRole))))

        assertEquals(joining, assertIs<FactionJoinEvent>(raisedEvents.single()).playerId)
    }

    @Test
    fun aLeavingMemberRaisesLeaveAndLosesOnlyTheirOwnLocks() {
        val stored = faction()
        val theirs = lockedBy(member, 1)
        val alsoTheirs = lockedBy(member, 2)
        val ownersLock = lockedBy(owner, 3)
        val repository = FakeRepository(stored).apply { ownedLocks += listOf(theirs, alsoTheirs, ownersLock) }
        val service = MfFactionService(plugin, repository)

        valueOf(service.save(stored.copy(members = stored.members.filter { it.playerId == owner })))

        assertEquals(member, assertIs<FactionLeaveEvent>(raisedEvents.single()).playerId)
        assertEquals(listOf(ownersLock), repository.ownedLocks)
        assertEquals(listOf(setOf(member)), repository.removedLockOwners)
        verify(lockService).unloadLockedBlocks(setOf(member))
    }

    @Test
    fun aCancelledLeaveKeepsTheLeaversLocks() {
        val stored = faction()
        val theirs = lockedBy(member, 1)
        val repository = FakeRepository(stored).apply { ownedLocks += theirs }
        val service = MfFactionService(plugin, repository)
        cancelWhen = { it is FactionLeaveEvent }

        failureOf(service.save(stored.copy(members = stored.members.take(1))))

        assertEquals(listOf(theirs), repository.ownedLocks)
        assertTrue(repository.removedLockOwners.isEmpty())
        verify(lockService, never()).unloadLockedBlocks(anyArg<Set<MfPlayerId>>())
    }

    @Test
    fun aFailedLockCleanupTransactionKeepsTheFactionAndAllLocks() {
        val stored = faction()
        val stuck = lockedBy(member, 1)
        val nextLock = lockedBy(member, 2)
        val cause = RuntimeException("lock storage")
        val repository = FakeRepository(stored).apply {
            ownedLocks += listOf(stuck, nextLock)
            failure = cause
        }
        val service = MfFactionService(plugin, repository)

        val failure = failureOf(service.save(stored.copy(members = stored.members.take(1))))

        assertEquals(GENERAL, failure.type)
        assertSame(cause, failure.cause.cause)
        assertSame(stored, service.getFaction(factionId))
        assertSame(stored, repository.factions[factionId])
        assertEquals(listOf(stuck, nextLock), repository.ownedLocks)
        assertTrue(repository.upserted.isEmpty())
        verify(lockService, never()).unloadLockedBlocks(anyArg<Set<MfPlayerId>>())
        verifyNoInteractions(scheduler)
    }

    @Test
    fun theLeaversLockCacheIsEvictedOnlyAfterTheAtomicWrite() {
        val stored = faction()
        val theirs = lockedBy(member, 1)
        val repository = FakeRepository(stored).apply { ownedLocks += theirs }
        val service = MfFactionService(plugin, repository)
        var writesBeforeEviction = -1
        doAnswer {
            writesBeforeEviction = repository.upserted.size
            assertTrue(repository.ownedLocks.isEmpty())
            assertEquals(listOf(owner), service.getFaction(factionId)?.members?.map(MfFactionMember::playerId))
            Unit
        }.`when`(lockService).unloadLockedBlocks(setOf(member))

        valueOf(service.save(stored.copy(members = stored.members.take(1))))

        assertEquals(1, writesBeforeEviction)
    }

    @Test
    fun aRefusedWriteKeepsTheLeaversLocks() {
        val stored = faction()
        val theirs = lockedBy(member, 1)
        val repository = FakeRepository(stored).apply { ownedLocks += theirs }
        val service = MfFactionService(plugin, repository)
        repository.failure = OptimisticLockingFailureException("stale")

        val failure = failureOf(service.save(stored.copy(members = stored.members.take(1))))

        assertEquals(CONFLICT, failure.type)
        assertTrue(service.getFaction(factionId)!!.members.any { it.playerId == member })
        assertEquals(listOf(theirs), repository.ownedLocks)
        verify(lockService, never()).unloadLockedBlocks(anyArg<Set<MfPlayerId>>())
    }

    @Test
    fun aCancelledSecondLeaveKeepsTheFirstLeaversLocks() {
        val second = MfPlayerId(UUID.randomUUID().toString())
        val stored = faction(members = listOf(owner, member, second))
        val theirs = lockedBy(member, 1)
        val repository = FakeRepository(stored).apply { ownedLocks += theirs }
        val service = MfFactionService(plugin, repository)
        cancelWhen = { it is FactionLeaveEvent && it.playerId == second }

        failureOf(service.save(stored.copy(members = stored.members.take(1))))

        assertTrue(repository.upserted.isEmpty())
        assertEquals(listOf(theirs), repository.ownedLocks)
        verify(lockService, never()).unloadLockedBlocks(anyArg<Set<MfPlayerId>>())
    }

    @Test
    fun anOptimisticLockingFailureIsAConflictAndKeepsTheCachedFaction() {
        val stored = faction()
        val repository = FakeRepository(stored)
        val service = MfFactionService(plugin, repository)
        repository.failure = OptimisticLockingFailureException("stale")

        val failure = failureOf(service.save(stored.copy(bonusPower = 5.0)))

        assertEquals(CONFLICT, failure.type)
        assertSame(stored, service.getFaction(factionId))
    }

    @Test
    fun anyOtherWriteFailureIsGeneral() {
        val stored = faction()
        val repository = FakeRepository(stored)
        val service = MfFactionService(plugin, repository)
        repository.failure = IllegalStateException("disk")

        assertEquals(GENERAL, failureOf(service.save(stored)).type)
    }

    @Test
    fun aSaveCachesTheStoredVersionForTheNextReader() {
        val stored = faction()
        val service = MfFactionService(plugin, FakeRepository(stored))

        valueOf(service.save(assertNotNull(service.getFaction(factionId)).copy(bonusPower = 5.0)))
        assertEquals(stored.version + 1, service.getFaction(factionId)?.version)

        // Commands read the faction from the cache, so this is the version their next save is built on.
        valueOf(service.save(assertNotNull(service.getFaction(factionId)).copy(description = "Changed")))
        assertEquals(stored.version + 2, service.getFaction(factionId)?.version)
        assertEquals(5.0, service.getFaction(factionId)?.bonusPower)
    }

    // Map updates

    private fun capturedMapTask(): Runnable {
        val task = ArgumentCaptor.forClass(Runnable::class.java)
        verify(scheduler).runTask(eq(plugin), task.capture())
        return task.value
    }

    @Test
    fun aSaveRefreshesTheMapOnTheMainThreadWithTheStoredFaction() {
        val mapService = mock(MapService::class.java)
        `when`(services.mapService).thenReturn(mapService)
        val stored = faction()
        val service = MfFactionService(plugin, FakeRepository(stored))

        val saved = valueOf(service.save(stored))

        verifyNoInteractions(mapService)
        capturedMapTask().run()
        verify(mapService).scheduleUpdateClaims(saved)
    }

    @Test
    fun noMapUpdateIsScheduledWhenTerritoriesRenderOnlyAtStartup() {
        `when`(services.mapService).thenReturn(mock(MapService::class.java))
        `when`(config.getBoolean("dynmap.onlyRenderTerritoriesUponStartup")).thenReturn(true)
        val stored = faction()

        valueOf(MfFactionService(plugin, FakeRepository(stored)).save(stored))

        verifyNoInteractions(scheduler)
    }

    @Test
    fun noMapUpdateIsScheduledWithoutAMapService() {
        val stored = faction()

        valueOf(MfFactionService(plugin, FakeRepository(stored)).save(stored))

        verifyNoInteractions(scheduler)
    }

    // Deleting

    @Test
    fun deletingAFactionCommitsItsCascadeBeforeEvictingChildCaches() {
        val repository = FakeRepository(faction())
        val service = MfFactionService(plugin, repository)
        doAnswer {
            assertEquals(listOf(factionId), repository.deleted)
            assertNull(service.getFaction(factionId))
            Unit
        }.`when`(claimService).evictAllClaims(factionId)

        valueOf(service.delete(factionId))

        assertEquals(
            listOf(FactionDisbandAttemptEvent::class, FactionDisbandEvent::class, FactionDeletedEvent::class),
            raisedEvents.map { it::class }
        )
        verify(claimService).evictAllClaims(factionId)
        verify(gateService).evictAllGates(factionId)
        verify(relationshipService).evictForDeletedFaction(factionId, emptyList())
        verify(claimService, never()).deleteAllClaims(factionId)
        verify(gateService, never()).deleteAllGates(factionId)
        verify(claimService).unblockFactionDeletion(factionId)
        verify(embassyService).unblockFactionDeletion(factionId)
        verify(gateService).unblockFactionDeletion(factionId)
        verify(relationshipService).unblockFactionDeletion(factionId)
        assertEquals(listOf(factionId), repository.deleted)
        assertNull(service.getFaction(factionId))
    }

    @Test
    fun aCancelledDisbandRemovesNothing() {
        val stored = faction()
        val repository = FakeRepository(stored)
        val service = MfFactionService(plugin, repository)
        cancelWhen = { it is FactionDisbandEvent }

        val failure = failureOf(service.delete(factionId))

        assertIs<EventCancelledException>(failure.cause)
        verifyNoInteractions(claimService, embassyService, gateService, relationshipService)
        assertTrue(repository.deleted.isEmpty())
        assertSame(stored, service.getFaction(factionId))
    }

    @Test
    fun aClaimFenceFailureStopsTheDeleteBeforeOtherFencesOrStorage() {
        val cause = RuntimeException("claims")
        doThrow(cause).`when`(claimService).blockFactionDeletion(factionId)
        val stored = faction()
        val repository = FakeRepository(stored)
        val service = MfFactionService(plugin, repository)

        val failure = failureOf(service.delete(factionId))

        assertSame(cause, failure.cause)
        verifyNoInteractions(embassyService, gateService, relationshipService)
        verify(claimService, never()).evictAllClaims(factionId)
        assertTrue(repository.deleted.isEmpty())
        assertSame(stored, service.getFaction(factionId))
    }

    @Test
    fun aGateFenceFailureKeepsTheRecordAndReleasesEarlierFences() {
        val cause = RuntimeException("gates")
        doThrow(cause).`when`(gateService).blockFactionDeletion(factionId)
        val stored = faction()
        val repository = FakeRepository(stored)
        val service = MfFactionService(plugin, repository)

        assertSame(cause, failureOf(service.delete(factionId)).cause)
        assertTrue(repository.deleted.isEmpty())
        assertSame(stored, service.getFaction(factionId))
        verify(claimService).unblockFactionDeletion(factionId)
        verify(embassyService).unblockFactionDeletion(factionId)
        verify(claimService, never()).evictAllClaims(factionId)
        verify(gateService, never()).evictAllGates(factionId)
        verifyNoInteractions(relationshipService)
    }

    @Test
    fun aRefusedDeleteIsAConflictAndKeepsAllCachesWhileReleasingFences() {
        val stored = faction()
        val repository = FakeRepository(stored)
        val service = MfFactionService(plugin, repository)
        repository.failure = OptimisticLockingFailureException("stale")

        assertEquals(CONFLICT, failureOf(service.delete(factionId)).type)
        assertSame(stored, service.getFaction(factionId))
        assertSame(stored, repository.factions[factionId])
        verify(claimService, never()).evictAllClaims(factionId)
        verify(gateService, never()).evictAllGates(factionId)
        verify(relationshipService, never()).evictForDeletedFaction(factionId, emptyList())
        verify(claimService).unblockFactionDeletion(factionId)
        verify(embassyService).unblockFactionDeletion(factionId)
        verify(gateService).unblockFactionDeletion(factionId)
        verify(relationshipService).unblockFactionDeletion(factionId)
    }

    // Applications and fields

    @Test
    fun cancellingApplicationsRemovesOnlyThatPlayersEverywhere() {
        val applicant = MfPlayer(MfPlayerId("applicant"), name = "Applicant")
        val otherApplicant = MfPlayerId("other-applicant")
        val otherId = MfFactionId("other")
        val first = faction(
            applications = listOf(MfFactionApplication(factionId, applicant.id), MfFactionApplication(factionId, otherApplicant))
        )
        val second = faction(
            id = otherId,
            name = "Other",
            members = emptyList(),
            applications = listOf(MfFactionApplication(otherId, applicant.id))
        )
        val service = MfFactionService(plugin, FakeRepository(first, second))

        service.cancelAllApplicationsForPlayer(applicant)

        assertEquals(listOf(otherApplicant), service.getFaction(factionId)?.applications?.map(MfFactionApplication::applicantId))
        assertEquals(emptyList(), service.getFaction(otherId)?.applications)
    }

    @Test
    fun cancellingApplicationsWritesEveryFactionEvenWithNoApplication() {
        val repository = FakeRepository(
            faction(),
            faction(id = MfFactionId("other"), name = "Other", members = emptyList())
        )
        val service = MfFactionService(plugin, repository)

        service.cancelAllApplicationsForPlayer(MfPlayer(MfPlayerId("applicant"), name = "Applicant"))

        assertEquals(2, repository.upserted.size)
    }

    @Test
    fun aFailedApplicationWriteIsRethrown() {
        val repository = FakeRepository(faction())
        val service = MfFactionService(plugin, repository)
        repository.failure = OptimisticLockingFailureException("stale")

        assertFailsWith<OptimisticLockingFailureException> {
            service.cancelAllApplicationsForPlayer(MfPlayer(MfPlayerId("applicant"), name = "Applicant"))
        }
    }

    // Updating (#2121)

    @Test
    fun updateAppliesTheChangeToTheCachedFaction() {
        val stored = faction()
        val repository = FakeRepository(stored).apply { checkVersions = true }
        val service = MfFactionService(plugin, repository)

        val updated = valueOf(service.update(factionId) { it.copy(bonusPower = 5.0) })

        assertEquals(5.0, updated.bonusPower)
        assertEquals(stored.version + 1, updated.version)
        assertEquals(1, repository.upserted.size)
        assertSame(updated, service.getFaction(factionId))
    }

    @Test
    fun updateRetriesAgainstThePublishedFactionWhenAnotherServiceWriteLandedFirst() {
        val stored = faction()
        val repository = FakeRepository(stored).apply { checkVersions = true }
        val service = MfFactionService(plugin, repository)
        var attempts = 0

        val updated = valueOf(
            service.update(factionId) { current ->
                if (++attempts == 1) {
                    // A concurrent command commits and publishes after this update read its snapshot.
                    valueOf(service.save(current.copy(bonusPower = 7.0)))
                }
                current.copy(prefix = "NEW")
            }
        )

        assertEquals(2, attempts)
        assertEquals("NEW", updated.prefix)
        assertEquals(7.0, updated.bonusPower, "the other committed write is kept")
        assertEquals(stored.version + 2, updated.version)
        assertEquals(updated, service.getFaction(factionId))
    }

    @Test
    fun updateNeverPublishesAnUnreconciledRepositorySnapshot() {
        val stored = faction()
        val repository = FakeRepository(stored).apply { checkVersions = true }
        val service = MfFactionService(plugin, repository)
        repository.factions[factionId] = stored.copy(bonusPower = 7.0, version = stored.version + 1)

        val failure = failureOf(service.update(factionId) { it.copy(prefix = "NEW") })

        assertEquals(CONFLICT, failure.type)
        assertSame(stored, service.getFaction(factionId))
        assertTrue(repository.upserted.isEmpty())
    }

    @Test
    fun updateReportsAConflictAfterTheLastAttempt() {
        val repository = FakeRepository(faction())
        val service = MfFactionService(plugin, repository)
        repository.failure = OptimisticLockingFailureException("stale")
        var attempts = 0

        val failure = failureOf(
            service.update(factionId) {
                attempts++
                it.copy(bonusPower = 5.0)
            }
        )

        assertEquals(CONFLICT, failure.type)
        assertEquals(MfFactionService.MAX_UPDATE_ATTEMPTS, attempts)
    }

    @Test
    fun updateDoesNotRetryAFailureOtherThanAConflict() {
        val repository = FakeRepository(faction())
        val service = MfFactionService(plugin, repository)
        repository.failure = IllegalStateException("disk full")
        var attempts = 0

        val failure = failureOf(
            service.update(factionId) {
                attempts++
                it
            }
        )

        assertEquals(GENERAL, failure.type)
        assertEquals(1, attempts)
    }

    @Test
    fun updatingAnUnknownFactionFailsWithoutWriting() {
        val repository = FakeRepository()
        val service = MfFactionService(plugin, repository)

        val failure = failureOf(service.update(factionId) { fail("no faction to change") })

        assertEquals(NOT_FOUND, failure.type)
        assertTrue(repository.upserted.isEmpty())
    }

    @Test
    fun anOlderVersionNeverReplacesANewerOneInTheCache() {
        val stored = faction().copy(version = 5)
        val repository = FakeRepository(stored)
        val service = MfFactionService(plugin, repository)

        // A stale snapshot is refused before storage, so it cannot replace durable or cached state.
        assertEquals(CONFLICT, failureOf(service.save(stored.copy(version = 1))).type)

        assertSame(stored, service.getFaction(factionId))
        assertTrue(repository.upserted.isEmpty())
    }

    @Test
    fun updateIsCallableFromJava() {
        val method = MfFactionService::class.java.getMethod(
            "updateFactionByFactionId",
            String::class.java,
            Function1::class.java
        )

        assertEquals(Result4k::class.java, method.returnType)
    }

    @Test
    fun addedFieldsAreListedInOrder() {
        val service = MfFactionService(plugin, FakeRepository())
        val first = mock(MfFactionField::class.java)
        val second = mock(MfFactionField::class.java)

        service.addField(first)
        service.addField(second)

        assertEquals(listOf(first, second), service.fields)
    }
}

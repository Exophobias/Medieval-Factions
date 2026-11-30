package com.dansplugins.factionsystem.claim

import com.dansplugins.factionsystem.MedievalFactions
import com.dansplugins.factionsystem.anyArg
import com.dansplugins.factionsystem.area.MfPosition
import com.dansplugins.factionsystem.faction.MfFaction
import com.dansplugins.factionsystem.faction.MfFactionId
import com.dansplugins.factionsystem.faction.MfFactionRepository
import com.dansplugins.factionsystem.faction.MfFactionService
import com.dansplugins.factionsystem.faction.flag.MfFlagValues
import com.dansplugins.factionsystem.faction.role.MfFactionRole
import com.dansplugins.factionsystem.faction.role.MfFactionRoles
import com.dansplugins.factionsystem.lang.Language
import com.dansplugins.factionsystem.locks.MfLockRepository
import com.dansplugins.factionsystem.locks.MfLockService
import com.dansplugins.factionsystem.service.Services
import dev.forkhandles.result4k.Failure
import dev.forkhandles.result4k.Success
import org.bukkit.Server
import org.bukkit.configuration.file.FileConfiguration
import org.bukkit.event.Event
import org.bukkit.plugin.PluginManager
import org.bukkit.scheduler.BukkitScheduler
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.UUID
import java.util.logging.Logger

/** Covers `factions.clearHomeOnChunkLoss`: a faction's home goes when the faction stops holding its chunk. */
class MfClaimServiceClearHomeTest {
    private val worldId = UUID.randomUUID()
    private val otherWorldId = UUID.randomUUID()

    private lateinit var plugin: MedievalFactions
    private lateinit var config: FileConfiguration
    private lateinit var repository: MfClaimedChunkRepository
    private lateinit var factionRepository: MfFactionRepository
    private lateinit var factionService: MfFactionService
    private val saved = mutableListOf<MfFaction>()

    private lateinit var owner: MfFaction
    private lateinit var conqueror: MfFaction

    // Home at block (40.5, 64, -20.5): chunk (2, -2).
    private val homeChunk get() = MfClaimedChunk(worldId, 2, -2, owner.id)

    @BeforeEach
    fun setUp() {
        plugin = mock(MedievalFactions::class.java)
        config = mock(FileConfiguration::class.java)
        repository = mock(MfClaimedChunkRepository::class.java)
        `when`(plugin.config).thenReturn(config)
        `when`(config.getBoolean("factions.allowNeutrality")).thenReturn(true)
        `when`(plugin.logger).thenReturn(mock(Logger::class.java))
        val server = mock(Server::class.java)
        `when`(plugin.server).thenReturn(server)
        `when`(server.scheduler).thenReturn(mock(BukkitScheduler::class.java))
        `when`(server.pluginManager).thenReturn(mock(PluginManager::class.java))
        val language = mock(Language::class.java)
        `when`(language["FactionHomeClearedOnChunkLossNotificationTitle"]).thenReturn("Faction home lost")
        `when`(language["FactionHomeClearedOnChunkLossNotificationBody"]).thenReturn("Your faction's home was removed.")
        `when`(plugin.language).thenReturn(language)

        owner = faction("Owner", MfPosition(worldId, 40.5, 64.0, -20.5, 0f, 0f))
        conqueror = faction("Conqueror", null)
        factionRepository = mock(MfFactionRepository::class.java)
        `when`(factionRepository.getFactions()).thenReturn(listOf(owner, conqueror))
        doAnswer { call ->
            val proposed = call.getArgument<MfFaction>(0)
            val persisted = proposed.copy(version = proposed.version + 1)
            saved += persisted
            persisted
        }.`when`(factionRepository).upsert(anyArg())
        factionService = MfFactionService(plugin, factionRepository)
        val services = mock(Services::class.java)
        `when`(plugin.services).thenReturn(services)
        `when`(services.factionService).thenReturn(factionService)
        val lockService = MfLockService(plugin, mock(MfLockRepository::class.java))
        val embassyService = MfEmbassyService(plugin, mock(MfEmbassyRepository::class.java))
        `when`(services.lockService).thenReturn(lockService)
        `when`(services.embassyService).thenReturn(embassyService)
    }

    private fun faction(name: String, home: MfPosition?): MfFaction {
        val role = MfFactionRole(plugin, name = "Member")
        val faction = MfFaction(
            plugin = plugin,
            name = name,
            flags = MfFlagValues(plugin, emptyMap()),
            roles = MfFactionRoles(role.id, listOf(role)),
            defaultPermissionsByName = emptyMap(),
            home = home
        )
        return faction
    }

    private fun service(vararg claims: MfClaimedChunk): MfClaimService {
        `when`(repository.getClaims()).thenReturn(claims.toList())
        return MfClaimService(plugin, repository)
    }

    private fun optionOn() {
        `when`(config.getBoolean("factions.clearHomeOnChunkLoss", false)).thenReturn(true)
    }

    private fun ownerHome() = factionService.getFaction(owner.id)?.home

    @Test
    fun `option off - unclaiming the home chunk keeps the home`() {
        assertTrue(service(homeChunk).delete(homeChunk) is Success)

        assertEquals(owner.home, ownerHome())
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `option on - unclaiming the home chunk clears the home`() {
        optionOn()

        assertTrue(service(homeChunk).delete(homeChunk) is Success)

        assertNull(ownerHome())
        assertEquals(1, saved.size)
    }

    @Test
    fun `option on - another faction taking the home chunk clears the home`() {
        optionOn()
        val taken = homeChunk.copy(factionId = conqueror.id)
        `when`(repository.upsert(taken)).thenReturn(taken)

        assertTrue(service(homeChunk).save(taken) is Success)

        assertNull(ownerHome())
        assertNull(factionService.getFaction(conqueror.id)?.home)
    }

    @Test
    fun `option on - re-saving the home chunk for the same faction keeps the home`() {
        optionOn()
        `when`(repository.upsert(homeChunk)).thenReturn(homeChunk)

        assertTrue(service(homeChunk).save(homeChunk) is Success)

        assertEquals(owner.home, ownerHome())
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `option on - unclaiming every chunk clears the home`() {
        optionOn()
        val other = MfClaimedChunk(worldId, 5, 5, owner.id)

        assertTrue(service(homeChunk, other).deleteAllClaims(owner.id) is Success)

        assertNull(ownerHome())
    }

    @Test
    fun `option on - post-disband cache eviction does not save the faction`() {
        optionOn()

        service(homeChunk).evictAllClaims(owner.id)

        assertTrue(saved.isEmpty())
    }

    @Test
    fun `option on - losing a chunk without the home keeps the home`() {
        optionOn()
        val other = MfClaimedChunk(worldId, 3, -2, owner.id)

        assertTrue(service(homeChunk, other).delete(other) is Success)

        assertEquals(owner.home, ownerHome())
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `option on - same chunk coordinates in another world keep the home`() {
        optionOn()
        val elsewhere = MfClaimedChunk(otherWorldId, 2, -2, owner.id)

        assertTrue(service(homeChunk, elsewhere).delete(elsewhere) is Success)

        assertEquals(owner.home, ownerHome())
    }

    @Test
    fun `option on - negative block coordinates map to the right chunk`() {
        optionOn()
        // Block z -20.5 lies in chunk -2, not -1 (integer division would give -1).
        val wrongChunk = MfClaimedChunk(worldId, 2, -1, owner.id)

        assertTrue(service(homeChunk, wrongChunk).delete(wrongChunk) is Success)

        assertEquals(owner.home, ownerHome())
    }

    @Test
    fun `cancelled unclaim preserves the home and the claim`() {
        optionOn()
        val service = service(homeChunk)
        val pluginManager = plugin.server.pluginManager
        doAnswer { call ->
            val event = call.getArgument<Event>(0)
            if (event is com.dansplugins.factionsystem.api.event.FactionUnclaimAttemptEvent) {
                event.isCancelled = true
            }
            null
        }.`when`(pluginManager).callEvent(any(Event::class.java))

        assertTrue(service.delete(homeChunk) is Failure)
        assertEquals(homeChunk, service.getClaim(worldId, homeChunk.x, homeChunk.z))
        assertEquals(owner.home, ownerHome())
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `home write failure preserves the already committed unclaim outcome`() {
        optionOn()
        val service = service(homeChunk)
        doAnswer { throw IllegalStateException("Home write denied") }
            .`when`(factionRepository).upsert(anyArg())

        assertTrue(service.delete(homeChunk) is Success)
        assertNull(service.getClaim(worldId, homeChunk.x, homeChunk.z))
        assertEquals(owner.home, ownerHome())
    }
}

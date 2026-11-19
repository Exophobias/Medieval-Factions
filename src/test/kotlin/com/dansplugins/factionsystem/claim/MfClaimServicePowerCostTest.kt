package com.dansplugins.factionsystem.claim

import com.dansplugins.factionsystem.MedievalFactions
import com.dansplugins.factionsystem.area.MfChunkPosition
import com.dansplugins.factionsystem.faction.MfFactionId
import org.bukkit.Server
import org.bukkit.World
import org.bukkit.configuration.ConfigurationSection
import org.bukkit.configuration.file.FileConfiguration
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.UUID
import java.util.logging.Logger

class MfClaimServicePowerCostTest {
    private val overworldId = UUID.randomUUID()
    private val netherId = UUID.randomUUID()
    private val factionId = MfFactionId.generate()

    private lateinit var config: FileConfiguration
    private lateinit var uut: MfClaimService

    @BeforeEach
    fun setUp() {
        val plugin = mock(MedievalFactions::class.java)
        config = mock(FileConfiguration::class.java)
        `when`(plugin.config).thenReturn(config)
        `when`(plugin.logger).thenReturn(mock(Logger::class.java))
        val server = mock(Server::class.java)
        `when`(plugin.server).thenReturn(server)
        val overworld = mock(World::class.java)
        `when`(overworld.name).thenReturn("world")
        `when`(server.getWorld(overworldId)).thenReturn(overworld)
        val nether = mock(World::class.java)
        `when`(nether.name).thenReturn("world_nether")
        `when`(server.getWorld(netherId)).thenReturn(nether)
        `when`(config.getDouble("factions.claimPowerCost", 1.0)).thenReturn(1.0)
        val repository = mock(MfClaimedChunkRepository::class.java)
        `when`(repository.getClaims()).thenReturn(
            listOf(
                MfClaimedChunk(overworldId, 0, 0, factionId),
                MfClaimedChunk(overworldId, 0, 1, factionId),
                MfClaimedChunk(netherId, 0, 0, factionId)
            )
        )
        uut = MfClaimService(plugin, repository)
    }

    private fun stubWorldCosts(costs: Map<String, Any>) {
        val section = mock(ConfigurationSection::class.java)
        `when`(section.getValues(false)).thenReturn(costs)
        `when`(config.getConfigurationSection("factions.claimPowerCostByWorld")).thenReturn(section)
    }

    @Test
    fun defaultCostIsOnePowerPerChunk() {
        assertEquals(1.0, uut.getClaimPowerCost(overworldId))
        assertEquals(3.0, uut.getClaimPowerUsed(factionId))
    }

    @Test
    fun defaultClaimLimitIsThePowerRoundedDown() {
        assertEquals(7.0, uut.getClaimLimit(factionId, 7.9, overworldId))
    }

    @Test
    fun claimLimitWithoutAWorldUsesTheDefaultCost() {
        // /f power from the console and map popups for a faction with no land pass no world
        assertEquals(7.0, uut.getClaimLimit(factionId, 7.9, null))
        stubWorldCosts(mapOf("world_nether" to 4.0))
        `when`(config.getDouble("factions.claimPowerCost", 1.0)).thenReturn(2.0)
        // 10 power, 2 overworld chunks at 2 + 1 nether chunk at 4 = 8 used: 2 left buys 1 more at the default cost
        assertEquals(4.0, uut.getClaimLimit(factionId, 10.0, null))
    }

    @Test
    fun globalCostAppliesToEveryWorld() {
        `when`(config.getDouble("factions.claimPowerCost", 1.0)).thenReturn(2.0)

        assertEquals(6.0, uut.getClaimPowerUsed(factionId))
        assertEquals(4.0, uut.getClaimPowerCost(listOf(MfChunkPosition(overworldId, 5, 5), MfChunkPosition(netherId, 5, 5))))
    }

    @Test
    fun worldOverrideAppliesOnlyToThatWorld() {
        stubWorldCosts(mapOf("world_nether" to 4))

        assertEquals(1.0, uut.getClaimPowerCost(overworldId))
        assertEquals(4.0, uut.getClaimPowerCost(netherId))
        assertEquals(6.0, uut.getClaimPowerUsed(factionId))
    }

    @Test
    fun claimLimitCountsRemainingPowerAtTheWorldsCost() {
        stubWorldCosts(mapOf("world_nether" to 4.0))

        // 10 power, 6 used: 4 left buys 4 overworld chunks (7 in all) or 1 nether chunk (4 in all)
        assertEquals(7.0, uut.getClaimLimit(factionId, 10.0, overworldId))
        assertEquals(4.0, uut.getClaimLimit(factionId, 10.0, netherId))
    }

    @Test
    fun negativeCostIsTreatedAsFree() {
        `when`(config.getDouble("factions.claimPowerCost", 1.0)).thenReturn(-3.0)

        assertEquals(0.0, uut.getClaimPowerUsed(factionId))
    }
    @Test
    fun weightedClaimsRetainFractionalDemesneBoundaries() {
        `when`(config.getBoolean("factions.demesneCurve.enabled", false)).thenReturn(true)
        `when`(config.getInt("factions.demesneCurve.freeChunks", 64)).thenReturn(1)
        `when`(config.getInt("factions.demesneCurve.step", 32)).thenReturn(1)
        `when`(config.getDouble("factions.demesneCurve.increment", 0.25)).thenReturn(1.0)
        `when`(config.getDouble("factions.claimPowerCost", 1.0)).thenReturn(0.6)
        val wanted = listOf(MfChunkPosition(overworldId, 5, 5))
        // Three held chunks use 1.8 units; one more needs 2.4. The curved cost of 2 is3,
        // and of3 is6: preserving the fraction admits at4.2 power, not only at6.
        assertEquals(2.4, uut.getClaimAllowance(4.2), 0.000001)
        assertFalse(uut.canAllocateClaims(factionId, 4.19, wanted))
        assertTrue(uut.canAllocateClaims(factionId, 4.21, wanted))
        assertEquals(4.0, uut.getClaimLimit(factionId, 4.21, overworldId))
        assertFalse(uut.isOverClaimAllowance(factionId, 2.61))
        assertTrue(uut.isOverClaimAllowance(factionId, 2.59))
    }

    @Test
    fun configuredFreeClaimsHaveNoFiniteDisplayLimit() {
        `when`(config.getDouble("factions.claimPowerCost", 1.0)).thenReturn(0.0)
        assertEquals(Double.POSITIVE_INFINITY, uut.getClaimLimit(factionId, 1.0, overworldId))
        assertTrue(uut.canAllocateClaims(factionId, 0.0, listOf(MfChunkPosition(overworldId, 9, 9))))
    }

}

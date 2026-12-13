package com.dansplugins.factionsystem.placeholder

import com.dansplugins.factionsystem.MedievalFactions
import com.dansplugins.factionsystem.claim.MfClaimService
import com.dansplugins.factionsystem.claim.MfClaimedChunk
import com.dansplugins.factionsystem.faction.MfFaction
import com.dansplugins.factionsystem.faction.MfFactionId
import com.dansplugins.factionsystem.faction.MfFactionMember
import com.dansplugins.factionsystem.faction.MfFactionService
import com.dansplugins.factionsystem.faction.flag.MfFlag
import com.dansplugins.factionsystem.faction.flag.MfFlagValues
import com.dansplugins.factionsystem.faction.flag.MfFlags
import com.dansplugins.factionsystem.faction.role.MfFactionRole
import com.dansplugins.factionsystem.gate.MfGate
import com.dansplugins.factionsystem.gate.MfGateService
import com.dansplugins.factionsystem.lang.Language
import com.dansplugins.factionsystem.player.MfPlayer
import com.dansplugins.factionsystem.player.MfPlayerId
import com.dansplugins.factionsystem.player.MfPlayerService
import com.dansplugins.factionsystem.relationship.MfFactionRelationship
import com.dansplugins.factionsystem.relationship.MfFactionRelationshipService
import com.dansplugins.factionsystem.relationship.MfFactionRelationshipType
import com.dansplugins.factionsystem.service.Services
import org.bukkit.Location
import org.bukkit.OfflinePlayer
import org.bukkit.configuration.file.FileConfiguration
import org.bukkit.entity.Player
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.*

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MedievalFactionsPlaceholderExpansionTest {

    private lateinit var fixture: PlaceholderExpansionTestFixture
    private lateinit var plugin: MedievalFactions
    private lateinit var factionService: MfFactionService
    private lateinit var playerService: MfPlayerService
    private lateinit var gateService: MfGateService
    private lateinit var claimService: MfClaimService
    private lateinit var relationshipService: MfFactionRelationshipService
    private lateinit var language: Language
    private lateinit var flags: MfFlags
    private lateinit var uut: MedievalFactionsPlaceholderExpansion

    @BeforeEach
    fun setUp() {
        fixture = createFixture()
        plugin = mock(MedievalFactions::class.java)
        `when`(plugin.name).thenReturn("MedievalFactions")
        val config = mock(FileConfiguration::class.java)
        `when`(config.getString("factions.factionlessFactionName")).thenReturn("Factionless")
        `when`(plugin.config).thenReturn(config)
        mockServices()
        mockLanguageSystem()
        mockFlags()
        uut = MedievalFactionsPlaceholderExpansion(plugin)
    }

    @Test
    fun testGetIdentifier() {
        val identifier = uut.identifier
        assertEquals("MedievalFactions", identifier)
    }

    @Test
    fun testFactionName() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(faction.name).thenReturn("TestFaction")
        `when`(faction.displayName).thenReturn("People of Olzhar")

        val result = uut.onRequest(player, "faction_name")
        assertEquals("People of Olzhar", result)

        assertEquals("TestFaction", uut.onRequest(player, "faction_canonical_name"))
    }

    @Test
    fun testFactionPrefix() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(faction.prefix).thenReturn("TestPrefix")

        val result = uut.onRequest(player, "faction_prefix")
        assertEquals("TestPrefix", result)
    }

    @Test
    fun testFactionTotalClaimedChunks_ZeroChunks() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(claimService.getClaimCount(faction.id)).thenReturn(0)

        val result = uut.onRequest(player, "faction_total_claimed_chunks")
        assertEquals("0", result)
    }

    @Test
    fun testFactionTotalClaimedChunks_NonZeroChunks() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(claimService.getClaimCount(faction.id)).thenReturn(1)

        val result = uut.onRequest(player, "faction_total_claimed_chunks")
        assertEquals("1", result)
    }

    @Test
    fun testFactionCumulativePower() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(faction.power).thenReturn(100.0)

        val result = uut.onRequest(player, "faction_cumulative_power")
        assertEquals("100", result)
    }

    @Test
    fun testFactionAllyCount_ZeroAllies() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(factionService.factions).thenReturn(listOf(faction))
        `when`(relationshipService.getRelationships(faction.id, faction.id)).thenReturn(listOf())

        val result = uut.onRequest(player, "faction_ally_count")
        assertEquals("0", result)
    }

    @Test
    fun testFactionAllyCount_NonZeroAllies() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(factionService.factions).thenReturn(listOf(faction))
        val allyRelationship = mock(MfFactionRelationship::class.java)
        `when`(allyRelationship.type).thenReturn(MfFactionRelationshipType.ALLY)
        `when`(relationshipService.getRelationships(faction.id, faction.id)).thenReturn(listOf(allyRelationship))

        val result = uut.onRequest(player, "faction_ally_count")
        assertEquals("1", result)
    }

    @Test
    fun testFactionFlag_CamelCaseFlagNameMatchesLowercasedParams() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        val flag = com.dansplugins.factionsystem.faction.flag.MfFlag.string("alliesCanInteractWithLand", "default")
        val flagValues = mock(com.dansplugins.factionsystem.faction.flag.MfFlagValues::class.java)
        `when`(flagValues.get(flag)).thenReturn("true")
        `when`(faction.flags).thenReturn(flagValues)
        val flags = mock(com.dansplugins.factionsystem.faction.flag.MfFlags::class.java)
        `when`(flags.size).thenReturn(1)
        `when`(flags[0]).thenReturn(flag)
        `when`(flags.iterator()).thenAnswer { mutableListOf<com.dansplugins.factionsystem.faction.flag.MfFlag<out Any>>(flag).iterator() }
        `when`(plugin.flags).thenReturn(flags)
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(factionService.factions).thenReturn(listOf(faction))

        val result = uut.onRequest(player, "faction_flag_alliesCanInteractWithLand")
        assertEquals("true", result)
    }

    @Test
    fun testFactionEnemyCount_ZeroEnemies() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(factionService.factions).thenReturn(listOf(faction))
        `when`(relationshipService.getRelationships(faction.id, faction.id)).thenReturn(listOf())

        val result = uut.onRequest(player, "faction_enemy_count")
        assertEquals("0", result)
    }

    @Test
    fun testFactionEnemyCount_NonZeroEnemies() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(factionService.factions).thenReturn(listOf(faction))
        val enemyRelationship = mock(MfFactionRelationship::class.java)
        `when`(enemyRelationship.type).thenReturn(MfFactionRelationshipType.AT_WAR)
        `when`(relationshipService.getRelationships(faction.id, faction.id)).thenReturn(listOf(enemyRelationship))

        val result = uut.onRequest(player, "faction_enemy_count")
        assertEquals("1", result)
    }

    @Test
    fun testFactionVassalCount_ZeroVassals() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(factionService.factions).thenReturn(listOf(faction))
        `when`(relationshipService.getRelationships(faction.id, faction.id)).thenReturn(listOf())

        val result = uut.onRequest(player, "faction_vassal_count")
        assertEquals("0", result)
    }

    @Test
    fun testFactionVassalCount_NonZeroVassals() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(factionService.factions).thenReturn(listOf(faction))
        val vassalRelationship = mock(MfFactionRelationship::class.java)
        `when`(vassalRelationship.type).thenReturn(MfFactionRelationshipType.VASSAL)
        `when`(relationshipService.getRelationships(faction.id, faction.id)).thenReturn(listOf(vassalRelationship))

        val result = uut.onRequest(player, "faction_vassal_count")
        assertEquals("0", result)
    }

    @Test
    fun testFactionGateCount_ZeroGates() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(gateService.getGatesByFaction(faction.id)).thenReturn(listOf())

        val result = uut.onRequest(player, "faction_gate_count")
        assertEquals("0", result)
    }

    @Test
    fun testFactionGateCount_NonZeroGates() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        val gate = mock(MfGate::class.java)
        `when`(gateService.getGatesByFaction(faction.id)).thenReturn(listOf(gate))

        val result = uut.onRequest(player, "faction_gate_count")
        assertEquals("1", result)
    }

    @Test
    fun testFactionLiege() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(relationshipService.getRelationships(faction.id, MfFactionRelationshipType.LIEGE)).thenReturn(listOf())

        val result = uut.onRequest(player, "faction_liege")
        assertEquals("N/A", result)
    }

    @Test
    fun testFactionPopulation_ZeroPop() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(faction.members).thenReturn(listOf())

        val result = uut.onRequest(player, "faction_population")
        assertEquals("0", result)
    }

    @Test
    fun testFactionPopulation_NonZeroPop() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        val factionMember = mock(MfFactionMember::class.java)
        `when`(faction.members).thenReturn(listOf(factionMember))

        val result = uut.onRequest(player, "faction_population")
        assertEquals("1", result)
    }

    @Test
    fun testFactionRank() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(faction.getRole(mfPlayer.id)).thenReturn(null)

        val result = uut.onRequest(player, "faction_rank")
        assertEquals("N/A", result)
    }

    @Test
    fun testFactionPlayerPower() {
        val player = fixture.player
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(mfPlayer.power).thenReturn(10.0)

        val result = uut.onRequest(player, "faction_player_power")
        assertEquals("10", result)
    }

    @Test
    fun testPlayerPowerPlaceholdersUseCustomMaximumAndPreserveSurplus() {
        val player = fixture.player
        val snapshot = MfPlayer(MfPlayerId(UUID.randomUUID().toString()), power = 40.0, maxPowerOverride = 50.0)
        `when`(playerService.getPlayer(player)).thenReturn(snapshot)
        `when`(plugin.config.getDouble("players.maxPower")).thenReturn(20.0)

        assertEquals("40", uut.onRequest(player, "faction_player_power"))
        assertEquals("50", uut.onRequest(player, "faction_player_max_power"))
        assertEquals("40/50", uut.onRequest(player, "faction_player_power_full"))
    }

    @Test
    fun testPlayerMaximumPlaceholderFallsBackForLegacyAndMissingPlayers() {
        val player = fixture.player
        `when`(plugin.config.getDouble("players.maxPower")).thenReturn(20.0)
        `when`(playerService.getPlayer(player)).thenReturn(MfPlayer(MfPlayerId(UUID.randomUUID().toString()), power = 40.0))

        assertEquals("20", uut.onRequest(player, "faction_player_max_power"))
        assertEquals("40/20", uut.onRequest(player, "faction_player_power_full"))

        `when`(playerService.getPlayer(player)).thenReturn(null)
        assertEquals("20", uut.onRequest(player, "faction_player_max_power"))
    }

    @Test
    fun testPlayerLocation() {
        val player = fixture.player
        val onlinePlayer = mock(Player::class.java)
        val location = mock(Location::class.java)

        `when`(player.player).thenReturn(onlinePlayer)
        `when`(onlinePlayer.location).thenReturn(location)
        `when`(location.blockX).thenReturn(0)
        `when`(location.blockY).thenReturn(0)
        `when`(location.blockZ).thenReturn(0)

        val result = uut.onRequest(player, "player_location")
        assertEquals("0:0:0", result)
    }

    /**
     * The two flags MedievalFactions ships with a capital in their names were unreachable through
     * PlaceholderAPI. params arrives lowercased and the registered flag name did not, so
     * faction_flag_alliesCanInteractWithLand could never match anything.
     *
     * Asserted against the real [MfFlags] rather than a fixture flag, because the bug was in the
     * shipped flag list: a fixture that invented its own camelCase flag would pass while the two
     * flags players actually have stayed broken.
     */
    @Test
    fun testFactionFlagWithACapitalInItsName() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(faction.flags).thenReturn(MfFlagValues(plugin, mapOf("alliesCanInteractWithLand" to true)))

        assertEquals("true", uut.onRequest(player, "faction_flag_alliesCanInteractWithLand"))
        assertEquals("true", uut.onRequest(player, "faction_flag_alliescaninteractwithland"))
    }

    /** The other direction, so lowercasing the registered name cannot break a name that had none. */
    @Test
    fun testFactionFlagWithNoCapitalsInItsName() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(faction.flags).thenReturn(MfFlagValues(plugin, mapOf("neutral" to true)))

        assertEquals("true", uut.onRequest(player, "faction_flag_neutral"))
    }

    /**
     * The payoff of registering coatofarms under an all-lowercase name: a scoreboard or nameplate can
     * read a House's arms code straight out of MF with no help from any other plugin.
     */
    @Test
    fun testFactionCoatOfArmsFlag() {
        val player = fixture.player
        val faction = fixture.faction
        val mfPlayer = fixture.mfPlayer
        `when`(playerService.getPlayer(player)).thenReturn(mfPlayer)
        `when`(factionService.getFaction(mfPlayer.id)).thenReturn(faction)
        `when`(faction.flags).thenReturn(MfFlagValues(plugin, mapOf("coatofarms" to "2CJW-634K-M")))

        assertEquals("2CJW-634K-M", uut.onRequest(player, "faction_flag_coatofarms"))
    }

    /** An unregistered flag is not a placeholder at all, so PlaceholderAPI leaves the text alone. */
    @Test
    fun testUnknownFactionFlagIsNotAPlaceholder() {
        assertNull(uut.onRequest(fixture.player, "faction_flag_thereisnosuchflag"))
    }

    // Relational placeholders. The mocked ids are all equal (null), so the stubs below are consecutive answers
    // given in call order: the first answer is for (one -> two), the second for (two -> one).

    private fun relationOf(type: MfFactionRelationshipType) = MfFactionRelationship(
        factionId = MfFactionId("a"),
        targetId = MfFactionId("b"),
        type = type
    )

    private fun relationalPlayers(factionOne: MfFaction?, factionTwo: MfFaction?): Pair<Player, Player> {
        val one = mock(Player::class.java)
        val two = mock(Player::class.java)
        val mfOne = mock(MfPlayer::class.java)
        val mfTwo = mock(MfPlayer::class.java)
        `when`(playerService.getPlayer(one as OfflinePlayer)).thenReturn(mfOne)
        `when`(playerService.getPlayer(two as OfflinePlayer)).thenReturn(mfTwo)
        `when`(factionService.getFaction(mfOne.id)).thenReturn(factionOne, factionTwo)
        return one to two
    }

    private fun relational(
        identifier: String,
        forward: MfFactionRelationshipType?,
        backward: MfFactionRelationshipType?
    ): String? {
        val (one, two) = relationalPlayers(fixture.faction, mock(MfFaction::class.java))
        `when`(relationshipService.getRelationships(fixture.faction.id, fixture.faction.id))
            .thenReturn(listOfNotNull(forward?.let { relationOf(it) }), listOfNotNull(backward?.let { relationOf(it) }))
        return uut.onPlaceholderRequest(one, two, identifier)
    }

    @Test
    fun testRelEnemies_BothDirectionsAtWar_True() {
        assertEquals("true", relational("faction_enemies", MfFactionRelationshipType.AT_WAR, MfFactionRelationshipType.AT_WAR))
    }

    @Test
    fun testRelEnemies_OnlyReverseDirectionAtWar_True() {
        assertEquals("true", relational("faction_enemies", null, MfFactionRelationshipType.AT_WAR))
    }

    @Test
    fun testRelEnemies_NoRelationship_False() {
        assertEquals("false", relational("faction_enemies", null, null))
    }

    @Test
    fun testRelAllies_BothDirectionsAllied_True() {
        assertEquals("true", relational("faction_allies", MfFactionRelationshipType.ALLY, MfFactionRelationshipType.ALLY))
    }

    @Test
    fun testRelAllies_OneSidedAlly_False() {
        assertEquals("false", relational("faction_allies", MfFactionRelationshipType.ALLY, null))
    }

    @Test
    fun testRelVassal_VassalAndLiege_True() {
        assertEquals("true", relational("faction_vassal", MfFactionRelationshipType.VASSAL, MfFactionRelationshipType.LIEGE))
    }

    @Test
    fun testRelVassal_OneSided_False() {
        assertEquals("false", relational("faction_vassal", MfFactionRelationshipType.VASSAL, null))
    }

    @Test
    fun testRelLiege_LiegeAndVassal_True() {
        assertEquals("true", relational("faction_liege", MfFactionRelationshipType.LIEGE, MfFactionRelationshipType.VASSAL))
    }

    @Test
    fun testRelLiege_WrongReverseType_False() {
        assertEquals("false", relational("faction_liege", MfFactionRelationshipType.LIEGE, MfFactionRelationshipType.LIEGE))
    }

    @Test
    fun testRel_UnknownIdentifier_ReturnsNull() {
        assertNull(relational("faction_nonsense", null, null))
    }

    @Test
    fun testRel_NullPlayers_ReturnNull() {
        val player = mock(Player::class.java)
        assertNull(uut.onPlaceholderRequest(null, player, "faction_enemies"))
        assertNull(uut.onPlaceholderRequest(player, null, "faction_enemies"))
    }

    @Test
    fun testRel_FirstPlayerWithoutFaction_ReturnsFactionlessName() {
        for (identifier in listOf("faction_enemies", "faction_allies", "faction_vassal", "faction_liege")) {
            val one = mock(Player::class.java)
            val two = mock(Player::class.java)
            val result = uut.onPlaceholderRequest(one, two, identifier)
            assertEquals("Factionless", result, identifier)
        }
    }

    @Test
    fun testRel_SecondPlayerWithoutFaction_ReturnsFactionlessName() {
        for (identifier in listOf("faction_enemies", "faction_allies", "faction_vassal", "faction_liege")) {
            val (one, two) = relationalPlayers(fixture.faction, null)
            assertEquals("Factionless", uut.onPlaceholderRequest(one, two, identifier), identifier)
        }
    }

    // faction_<name>_ally and faction_<name>_enemy

    private fun namedFaction(name: String): MfFaction {
        val named = mock(MfFaction::class.java)
        `when`(named.name).thenReturn(name)
        return named
    }

    private fun givenPlayerInFactionWithOthers(vararg others: MfFaction) {
        val player = fixture.player
        `when`(playerService.getPlayer(player)).thenReturn(fixture.mfPlayer)
        `when`(factionService.getFaction(fixture.mfPlayer.id)).thenReturn(fixture.faction)
        `when`(factionService.factions).thenReturn(listOf(*others))
    }

    private fun givenRelations(forward: MfFactionRelationshipType?, backward: MfFactionRelationshipType?) {
        `when`(relationshipService.getRelationships(fixture.faction.id, fixture.faction.id))
            .thenReturn(listOfNotNull(forward?.let { relationOf(it) }), listOfNotNull(backward?.let { relationOf(it) }))
    }

    @Test
    fun testFactionNamedAlly_MutualAlliance_True() {
        givenPlayerInFactionWithOthers(namedFaction("Knights"))
        givenRelations(MfFactionRelationshipType.ALLY, MfFactionRelationshipType.ALLY)
        assertEquals("true", uut.onRequest(fixture.player, "faction_knights_ally"))
    }

    @Test
    fun testFactionNamedAlly_OneSidedAlliance_False() {
        givenPlayerInFactionWithOthers(namedFaction("Knights"))
        givenRelations(MfFactionRelationshipType.ALLY, null)
        assertEquals("false", uut.onRequest(fixture.player, "faction_knights_ally"))
    }

    @Test
    fun testFactionNamedAlly_UppercaseNameAndParams_Matches() {
        givenPlayerInFactionWithOthers(namedFaction("RoyalGuard"))
        givenRelations(MfFactionRelationshipType.ALLY, MfFactionRelationshipType.ALLY)
        assertEquals("true", uut.onRequest(fixture.player, "faction_RoyalGuard_ALLY"))
    }

    @Test
    fun testFactionNamedAlly_NameEndingInAlly_Matches() {
        givenPlayerInFactionWithOthers(namedFaction("Royally"))
        givenRelations(MfFactionRelationshipType.ALLY, MfFactionRelationshipType.ALLY)
        assertEquals("true", uut.onRequest(fixture.player, "faction_royally_ally"))
    }

    @Test
    fun testFactionNamedEnemy_NameEndingInAlly_Matches() {
        givenPlayerInFactionWithOthers(namedFaction("Royally"))
        givenRelations(MfFactionRelationshipType.AT_WAR, null)
        assertEquals("true", uut.onRequest(fixture.player, "faction_royally_enemy"))
    }

    @Test
    fun testFactionNamedEnemy_AtWarInEitherDirection_True() {
        givenPlayerInFactionWithOthers(namedFaction("Orcs"))
        givenRelations(null, MfFactionRelationshipType.AT_WAR)
        assertEquals("true", uut.onRequest(fixture.player, "faction_orcs_enemy"))
    }

    @Test
    fun testFactionNamedEnemy_NoWar_False() {
        givenPlayerInFactionWithOthers(namedFaction("Orcs"))
        givenRelations(null, null)
        assertEquals("false", uut.onRequest(fixture.player, "faction_orcs_enemy"))
    }

    @Test
    fun testFactionNamedEnemy_UppercaseNameAndParams_Matches() {
        givenPlayerInFactionWithOthers(namedFaction("DarkHorde"))
        givenRelations(MfFactionRelationshipType.AT_WAR, MfFactionRelationshipType.AT_WAR)
        assertEquals("true", uut.onRequest(fixture.player, "faction_DARKHORDE_Enemy"))
    }

    @Test
    fun testFactionNamedAllyAndEnemy_UnknownFaction_ReturnsNull() {
        givenPlayerInFactionWithOthers(namedFaction("Knights"))
        assertNull(uut.onRequest(fixture.player, "faction_ghosts_ally"))
        assertNull(uut.onRequest(fixture.player, "faction_ghosts_enemy"))
    }

    @Test
    fun testFactionNamedAllyAndEnemy_PlayerWithoutFaction_ReturnsFactionlessName() {
        val player = fixture.player
        `when`(playerService.getPlayer(player)).thenReturn(null)
        val knights = namedFaction("Knights")
        `when`(factionService.factions).thenReturn(listOf(knights))
        assertEquals("Factionless", uut.onRequest(player, "faction_knights_ally"))
        assertEquals("Factionless", uut.onRequest(player, "faction_knights_enemy"))
    }

    // Aliases and players without a faction

    @Test
    fun testFactionColor_AndColourAlias_ReturnFactionColour() {
        val flag = MfFlag.string("color", "#ff0000")
        val flags = mock(MfFlags::class.java)
        `when`(flags.color).thenReturn(flag)
        `when`(plugin.flags).thenReturn(flags)
        val flagValues = mock(MfFlagValues::class.java)
        `when`(flagValues.get(flag)).thenReturn("#12ab34")
        `when`(fixture.faction.flags).thenReturn(flagValues)
        givenPlayerInFactionWithOthers()

        val expected = net.md_5.bungee.api.ChatColor.of("#12ab34").toString()
        assertEquals(expected, uut.onRequest(fixture.player, "faction_color"))
        assertEquals(expected, uut.onRequest(fixture.player, "faction_colour"))
    }

    @Test
    fun testFactionColor_PlayerWithoutFaction_ReturnsWhite() {
        val white = net.md_5.bungee.api.ChatColor.WHITE.toString()
        assertEquals(white, uut.onRequest(fixture.player, "faction_color"))
        assertEquals(white, uut.onRequest(fixture.player, "faction_colour"))
    }

    @Test
    fun testFactionRolePrefix_AndRankPrefixAlias_ReturnDisplayPrefix() {
        val role = mock(MfFactionRole::class.java)
        `when`(role.displayPrefix).thenReturn("[Lord]")
        givenPlayerInFactionWithOthers()
        `when`(fixture.faction.getRole(fixture.mfPlayer.id)).thenReturn(role)

        assertEquals("[Lord]", uut.onRequest(fixture.player, "faction_role_prefix"))
        assertEquals("[Lord]", uut.onRequest(fixture.player, "faction_rank_prefix"))
    }

    @Test
    fun testFactionRolePrefix_NoFactionOrNoRole_ReturnsEmpty() {
        assertEquals("", uut.onRequest(fixture.player, "faction_role_prefix"))
        assertEquals("", uut.onRequest(fixture.player, "faction_rank_prefix"))
        givenPlayerInFactionWithOthers()
        `when`(fixture.faction.getRole(fixture.mfPlayer.id)).thenReturn(null)
        assertEquals("", uut.onRequest(fixture.player, "faction_role_prefix"))
    }

    @Test
    fun testCommonPlaceholders_PlayerWithoutFaction_ReturnFactionlessName() {
        val identifiers = listOf(
            "faction_name", "faction_prefix", "faction_total_claimed_chunks", "faction_cumulative_power",
            "faction_bonus_power", "faction_power", "faction_ally_count", "faction_enemy_count",
            "faction_vassal_count", "faction_gate_count", "faction_liege", "faction_population", "faction_rank"
        )
        for (identifier in identifiers) {
            assertEquals("Factionless", uut.onRequest(fixture.player, identifier), identifier)
        }
    }

    @Test
    fun testOnRequest_NullPlayer_ReturnsNull() {
        assertNull(uut.onRequest(null, "faction_name"))
    }

    @Test
    fun testOnRequest_UppercaseParamsAreCaseInsensitive() {
        val faction = fixture.faction
        givenPlayerInFactionWithOthers()
        `when`(faction.name).thenReturn("TestFaction")
        `when`(faction.displayName).thenReturn("Test Faction")
        assertEquals("Test Faction", uut.onRequest(fixture.player, "FACTION_NAME"))
        assertEquals("TestFaction", uut.onRequest(fixture.player, "FACTION_CANONICAL_NAME"))
    }

    // faction_flag_

    private fun givenFlags(vararg flags: MfFlag<out Any>) {
        val mfFlags = mock(MfFlags::class.java)
        `when`(mfFlags.iterator()).thenAnswer { mutableListOf<MfFlag<out Any>>(*flags).iterator() }
        `when`(plugin.flags).thenReturn(mfFlags)
    }

    @Test
    fun testFactionFlag_UnknownFlagName_ReturnsNull() {
        givenFlags(MfFlag.string("neutral", "false"))
        givenPlayerInFactionWithOthers()
        assertNull(uut.onRequest(fixture.player, "faction_flag_doesNotExist"))
    }

    @Test
    fun testFactionFlag_PlayerWithoutFaction_ReturnsFactionlessName() {
        givenFlags(MfFlag.string("neutral", "false"))
        assertEquals("Factionless", uut.onRequest(fixture.player, "faction_flag_neutral"))
    }

    private fun givenBonusPowerFlag(accepted: Boolean) {
        val flag = MfFlag.boolean(plugin, "acceptBonusPower", true)
        val flags = mock(MfFlags::class.java)
        `when`(flags.acceptBonusPower).thenReturn(flag)
        `when`(plugin.flags).thenReturn(flags)
        val flagValues = mock(MfFlagValues::class.java)
        `when`(flagValues.get(flag)).thenReturn(accepted)
        `when`(fixture.faction.flags).thenReturn(flagValues)
    }

    private fun givenOnlinePlayerAt(chunkX: Int, chunkZ: Int, worldName: String?): Player {
        val onlinePlayer = mock(Player::class.java)
        val location = mock(Location::class.java)
        val chunk = mock(org.bukkit.Chunk::class.java)
        `when`(fixture.player.player).thenReturn(onlinePlayer)
        `when`(onlinePlayer.location).thenReturn(location)
        `when`(location.chunk).thenReturn(chunk)
        `when`(chunk.x).thenReturn(chunkX)
        `when`(chunk.z).thenReturn(chunkZ)
        val world = worldName?.let { name ->
            mock(org.bukkit.World::class.java).also { `when`(it.name).thenReturn(name) }
        }
        `when`(location.world).thenReturn(world)
        return onlinePlayer
    }

    @Test
    fun testFactionBonusPower_AcceptingBonus_ReturnsFlooredBonus() {
        givenPlayerInFactionWithOthers()
        givenBonusPowerFlag(true)
        `when`(fixture.faction.bonusPower).thenReturn(12.9)
        assertEquals("12", uut.onRequest(fixture.player, "faction_bonus_power"))
    }

    @Test
    fun testFactionBonusPower_NotAcceptingBonus_ReturnsZero() {
        givenPlayerInFactionWithOthers()
        givenBonusPowerFlag(false)
        `when`(fixture.faction.bonusPower).thenReturn(12.9)
        assertEquals("0", uut.onRequest(fixture.player, "faction_bonus_power"))
    }

    @Test
    fun testFactionBonusPower_PlayerWithoutFaction_ReturnsFactionlessName() {
        assertEquals("Factionless", uut.onRequest(fixture.player, "faction_bonus_power"))
    }

    @Test
    fun testFactionPower_AcceptingBonus_SubtractsBonusAndFloors() {
        givenPlayerInFactionWithOthers()
        givenBonusPowerFlag(true)
        `when`(fixture.faction.power).thenReturn(100.0)
        `when`(fixture.faction.bonusPower).thenReturn(30.5)
        assertEquals("69", uut.onRequest(fixture.player, "faction_power"))
    }

    @Test
    fun testFactionPower_NotAcceptingBonus_ReturnsFlooredTotal() {
        givenPlayerInFactionWithOthers()
        givenBonusPowerFlag(false)
        `when`(fixture.faction.power).thenReturn(100.7)
        `when`(fixture.faction.bonusPower).thenReturn(30.0)
        assertEquals("100", uut.onRequest(fixture.player, "faction_power"))
    }

    @Test
    fun testFactionPower_PlayerWithoutFaction_ReturnsFactionlessName() {
        assertEquals("Factionless", uut.onRequest(fixture.player, "faction_power"))
    }

    @Test
    fun testFactionPlayerMaxPower_ReturnsFlooredMax() {
        `when`(playerService.getPlayer(fixture.player)).thenReturn(fixture.mfPlayer)
        `when`(fixture.mfPlayer.effectiveMaxPower(plugin)).thenReturn(20.9)
        assertEquals("20", uut.onRequest(fixture.player, "faction_player_max_power"))
    }

    @Test
    fun testFactionPlayerMaxPower_ZeroMax() {
        `when`(plugin.config.getDouble("players.maxPower")).thenReturn(0.0)
        assertEquals("0", uut.onRequest(fixture.player, "faction_player_max_power"))
    }

    @Test
    fun testFactionPlayerPowerFull_ReturnsCurrentSlashMax() {
        `when`(playerService.getPlayer(fixture.player)).thenReturn(fixture.mfPlayer)
        `when`(fixture.mfPlayer.power).thenReturn(7.5)
        `when`(fixture.mfPlayer.effectiveMaxPower(plugin)).thenReturn(20.0)
        assertEquals("7/20", uut.onRequest(fixture.player, "faction_player_power_full"))
    }

    @Test
    fun testFactionPlayerPowerFull_UnknownPlayer_UsesInitialPowerConfig() {
        `when`(plugin.config.getDouble("players.initialPower")).thenReturn(5.0)
        `when`(plugin.config.getDouble("players.maxPower")).thenReturn(20.0)
        assertEquals("5/20", uut.onRequest(fixture.player, "faction_player_power_full"))
    }

    @Test
    fun testFactionAtLocation_ClaimedChunk_ReturnsOwningFactionName() {
        val onlinePlayer = givenOnlinePlayerAt(1, 2, "world")
        val claim = mock(MfClaimedChunk::class.java)
        val owner = mock(MfFaction::class.java)
        val ownerId = MfFactionId("owner")
        `when`(claim.factionId).thenReturn(ownerId)
        `when`(owner.name).thenReturn("Owners")
        `when`(owner.displayName).thenReturn("The Owners")
        `when`(claimService.getClaim(onlinePlayer.location.chunk)).thenReturn(claim)
        `when`(factionService.getFaction(ownerId)).thenReturn(owner)
        assertEquals("The Owners", uut.onRequest(fixture.player, "faction_at_location"))
    }

    @Test
    fun testFactionAtLocation_UnclaimedChunk_ReturnsWilderness() {
        givenOnlinePlayerAt(1, 2, "world")
        assertEquals("Wilderness", uut.onRequest(fixture.player, "faction_at_location"))
    }

    @Test
    fun testFactionAtLocation_ClaimWithMissingFaction_ReturnsWilderness() {
        val onlinePlayer = givenOnlinePlayerAt(1, 2, "world")
        val claim = mock(MfClaimedChunk::class.java)
        `when`(claim.factionId).thenReturn(MfFactionId("gone"))
        `when`(claimService.getClaim(onlinePlayer.location.chunk)).thenReturn(claim)
        assertEquals("Wilderness", uut.onRequest(fixture.player, "faction_at_location"))
    }

    @Test
    fun testFactionAtLocation_OfflinePlayer_ReturnsNull() {
        assertNull(uut.onRequest(fixture.player, "faction_at_location"))
    }

    @Test
    fun testPlayerChunkLocation_ReturnsChunkCoordinates() {
        givenOnlinePlayerAt(-3, 14, "world")
        assertEquals("-3:14", uut.onRequest(fixture.player, "player_chunk_location"))
    }

    @Test
    fun testPlayerChunkLocation_OfflinePlayer_ReturnsNull() {
        assertNull(uut.onRequest(fixture.player, "player_chunk_location"))
    }

    @Test
    fun testPlayerWorld_ReturnsWorldName() {
        givenOnlinePlayerAt(0, 0, "world_nether")
        assertEquals("world_nether", uut.onRequest(fixture.player, "player_world"))
    }

    @Test
    fun testPlayerWorld_NullWorld_ReturnsUndefinedText() {
        givenOnlinePlayerAt(0, 0, null)
        assertEquals("World Undefined", uut.onRequest(fixture.player, "player_world"))
    }

    @Test
    fun testPlayerWorld_OfflinePlayer_ReturnsNull() {
        assertNull(uut.onRequest(fixture.player, "player_world"))
    }

    // Helper functions

    private fun createFixture(): PlaceholderExpansionTestFixture {
        val player = mock(OfflinePlayer::class.java)
        val faction = mock(MfFaction::class.java)
        val mfPlayer = mock(MfPlayer::class.java)
        return PlaceholderExpansionTestFixture(player, faction, mfPlayer)
    }

    private data class PlaceholderExpansionTestFixture(
        val player: OfflinePlayer,
        val faction: MfFaction,
        val mfPlayer: MfPlayer
    )

    private fun mockServices() {
        val services = mock(Services::class.java)
        `when`(plugin.services).thenReturn(services)

        factionService = mock(MfFactionService::class.java)
        `when`(services.factionService).thenReturn(factionService)

        playerService = mock(MfPlayerService::class.java)
        `when`(services.playerService).thenReturn(playerService)

        gateService = mock(MfGateService::class.java)
        `when`(services.gateService).thenReturn(gateService)

        claimService = mock(MfClaimService::class.java)
        `when`(services.claimService).thenReturn(claimService)

        relationshipService = mock(MfFactionRelationshipService::class.java)
        `when`(services.factionRelationshipService).thenReturn(relationshipService)
    }

    private fun mockLanguageSystem() {
        language = mock(Language::class.java)
        `when`(plugin.language).thenReturn(language)
        `when`(language.locale).thenReturn(Locale.ENGLISH)
    }

    /**
     * The real flag list, over a stub config.
     *
     * [MfFlags] reads its boolean defaults out of the config as it is constructed, so the config has
     * to be in place first. A mocked config answers false for every getBoolean and null for every
     * getString, which is what an install that never set these keys gets anyway.
     */
    private fun mockFlags() {
        flags = MfFlags(plugin)
        `when`(plugin.flags).thenReturn(flags)
    }
}

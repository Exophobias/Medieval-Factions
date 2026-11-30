package com.dansplugins.factionsystem.claim

import com.dansplugins.factionsystem.MedievalFactions
import com.dansplugins.factionsystem.api.ClaimAction
import com.dansplugins.factionsystem.api.ClaimOverrideProvider
import com.dansplugins.factionsystem.api.FactionId
import com.dansplugins.factionsystem.api.event.FactionClaimAttemptEvent
import com.dansplugins.factionsystem.api.event.FactionUnclaimAllAttemptEvent
import com.dansplugins.factionsystem.api.event.FactionUnclaimAttemptEvent
import com.dansplugins.factionsystem.api.impl.ApiClaimEventBridge
import com.dansplugins.factionsystem.area.MfChunkPosition
import com.dansplugins.factionsystem.area.MfPosition
import com.dansplugins.factionsystem.event.faction.FactionClaimEvent
import com.dansplugins.factionsystem.event.faction.FactionUnclaimEvent
import com.dansplugins.factionsystem.exception.EventCancelledException
import com.dansplugins.factionsystem.exception.WorldClaimBlockedException
import com.dansplugins.factionsystem.faction.ChildMutationCallbackGuard
import com.dansplugins.factionsystem.faction.MfFactionId
import com.dansplugins.factionsystem.failure.OptimisticLockingFailureException
import com.dansplugins.factionsystem.failure.ServiceFailure
import com.dansplugins.factionsystem.failure.ServiceFailureType
import com.dansplugins.factionsystem.player.MfPlayerId
import com.dansplugins.factionsystem.relationship.MfFactionRelationshipType
import com.dansplugins.factionsystem.siege.commitSiegeRepository
import com.dansplugins.factionsystem.siege.fenceSiegeMutation
import com.dansplugins.factionsystem.utils.MfMaterialList
import dev.forkhandles.result4k.Failure
import dev.forkhandles.result4k.mapFailure
import dev.forkhandles.result4k.resultFrom
import net.md_5.bungee.api.ChatColor
import net.md_5.bungee.api.ChatMessageType.ACTION_BAR
import net.md_5.bungee.api.chat.TextComponent
import org.bukkit.Chunk
import org.bukkit.Material
import org.bukkit.World
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.floor

class MfClaimService @JvmOverloads constructor(
    private val plugin: MedievalFactions,
    private val repository: MfClaimedChunkRepository,
    private val regionClaimGuard: MfRegionClaimGuard? = null
) {

    /** Serialises each repository mutation with publication to the in-memory claim indexes. */
    private val mutationLock = ReentrantLock(true)

    /** Factions whose parent row is being deleted; guarded by [mutationLock]. */
    private val deletingFactions = HashSet<MfFactionId>()

    private data class ClaimKey(val worldId: UUID, val x: Int, val z: Int) {
        constructor(claimedChunk: MfClaimedChunk) : this(claimedChunk.worldId, claimedChunk.x, claimedChunk.z)
    }

    private val claimsByKey: MutableMap<ClaimKey, MfClaimedChunk> = ConcurrentHashMap()
    val claims: List<MfClaimedChunk>
        get() = claimsByKey.values.toList()

    // Secondary index: faction id -> the set of that faction's claim keys. Maintained alongside
    // claimsByKey at every mutation point (init/save/delete/deleteAll) so that per-faction reads
    // (count/existence/list) cost O(claims owned by the faction) instead of O(all claims on the server).
    private val claimKeysByFaction: MutableMap<MfFactionId, MutableSet<ClaimKey>> = ConcurrentHashMap()

    internal val wildernessReservations = WildernessReservations(mutationLock, { world, x, z ->
        getClaim(world, x, z) != null
    })

    init {
        plugin.logger.info("Loading claims...")
        val startTime = System.currentTimeMillis()
        claimsByKey.putAll(repository.getClaims().associateBy { ClaimKey(it.worldId, it.x, it.z) })
        claimsByKey.values.forEach(::indexClaim)
        plugin.logger.info("${claimsByKey.size} claims loaded (${System.currentTimeMillis() - startTime}ms)")
    }

    fun getClaim(worldId: UUID, x: Int, z: Int): MfClaimedChunk? = claimsByKey[ClaimKey(worldId, x, z)]
    fun getClaim(world: World, x: Int, z: Int): MfClaimedChunk? = getClaim(world.uid, x, z)
    fun getClaim(chunk: Chunk): MfClaimedChunk? = getClaim(chunk.world, chunk.x, chunk.z)
    fun getClaim(chunkPosition: MfChunkPosition): MfClaimedChunk? = getClaim(chunkPosition.worldId, chunkPosition.x, chunkPosition.z)

    fun isClaimingBlockedInWorld(worldName: String): Boolean {
        val blockedWorlds = plugin.config.getStringList("factions.blockedClaimWorlds")
        return blockedWorlds.contains(worldName)
    }

    fun isClaimingBlockedInWorld(world: World): Boolean {
        return isClaimingBlockedInWorld(world.name)
    }

    /**
     * Whether a new claim on this chunk is refused because the chunk overlaps a WorldGuard region (#1630).
     * Always false unless `worldGuard.blockClaimsInRegions` is true and WorldGuard is installed.
     * Only the player-facing claim paths consult this; existing claims and data migration are unaffected.
     */
    fun isClaimBlockedByWorldGuard(chunk: MfChunkPosition): Boolean {
        if (!plugin.config.getBoolean("worldGuard.blockClaimsInRegions")) return false
        return regionClaimGuard?.overlapsProtectedRegion(chunk) == true
    }

    /**
     * Checks whether a chunk is listed in `factions.blockedClaimChunks`, which holds entries of the form
     * `world:x:z` (one chunk) or `world:x1:z1:x2:z2` (an inclusive rectangle of chunks). Coordinates are chunk
     * coordinates, not block coordinates. Entries that cannot be parsed are ignored.
     */
    fun isChunkClaimBlocked(worldName: String, x: Int, z: Int): Boolean {
        return plugin.config.getStringList("factions.blockedClaimChunks").any { entry ->
            val parts = entry.trim().split(":")
            if (parts.size != 3 && parts.size != 5) return@any false
            if (parts[0] != worldName) return@any false
            val coordinates = parts.drop(1).map { it.trim().toIntOrNull() ?: return@any false }
            if (coordinates.size == 2) {
                coordinates[0] == x && coordinates[1] == z
            } else {
                x in minOf(coordinates[0], coordinates[2])..maxOf(coordinates[0], coordinates[2]) &&
                    z in minOf(coordinates[1], coordinates[3])..maxOf(coordinates[1], coordinates[3])
            }
        }
    }

    fun isChunkClaimBlocked(chunk: MfChunkPosition): Boolean {
        val worldName = plugin.server.getWorld(chunk.worldId)?.name ?: return false
        return isChunkClaimBlocked(worldName, chunk.x, chunk.z)
    }

    /**
     * Checks whether a claim of the given chunks would be further than `factions.maxClaimDistance` chunks from
     * every claim the faction already holds in the same world. A negative value (the default) disables the check,
     * and so does the faction having no claims in that world yet. The claim passes if any one of the chunks is
     * close enough, so a radius claim is judged by its nearest chunk.
     */
    fun exceedsMaxClaimDistance(factionId: MfFactionId, vararg chunks: MfChunkPosition): Boolean {
        val maxDistance = plugin.config.getInt("factions.maxClaimDistance", -1)
        if (maxDistance < 0 || chunks.isEmpty()) return false
        val factionClaims = getClaims(factionId)
        val maxDistanceSquared = maxDistance.toLong() * maxDistance
        return chunks.groupBy { it.worldId }.none { (worldId, worldChunks) ->
            val worldClaims = factionClaims.filter { it.worldId == worldId }
            if (worldClaims.isEmpty()) return@none true
            worldChunks.any { chunk ->
                worldClaims.any { claim ->
                    val dx = (claim.x - chunk.x).toLong()
                    val dz = (claim.z - chunk.z).toLong()
                    dx * dx + dz * dz <= maxDistanceSquared
                }
            }
        }
    }

    /**
     * Checks whether a chunk held by a faction is surrounded on all four sides by that same faction's claims. When
     * `factions.preventConqueringSurroundedChunks` is enabled, such a chunk cannot be conquered until one of its
     * neighbours has been taken, so a war has to work inwards from the border.
     */
    fun isConquestBlockedBySurroundingClaims(chunk: MfChunkPosition, defendingFactionId: MfFactionId): Boolean {
        if (!plugin.config.getBoolean("factions.preventConqueringSurroundedChunks")) return false
        return getClaim(chunk.worldId, chunk.x - 1, chunk.z)?.factionId == defendingFactionId &&
            getClaim(chunk.worldId, chunk.x + 1, chunk.z)?.factionId == defendingFactionId &&
            getClaim(chunk.worldId, chunk.x, chunk.z - 1)?.factionId == defendingFactionId &&
            getClaim(chunk.worldId, chunk.x, chunk.z + 1)?.factionId == defendingFactionId
    }

    /**
     * The power one claimed chunk in the named world counts against a faction's power when `factions.limitLand` is
     * on: the world's entry in `factions.claimPowerCostByWorld` if it has one, otherwise `factions.claimPowerCost`.
     * Both default to 1, which is one power per chunk, as before these options existed. Negative values count as 0.
     */
    fun getClaimPowerCost(worldName: String?): Double {
        val defaultCost = plugin.config.getDouble("factions.claimPowerCost", 1.0)
        val worldCosts = plugin.config.getConfigurationSection("factions.claimPowerCostByWorld")?.getValues(false)
        val worldCost = worldName?.let { worldCosts?.get(it) as? Number }?.toDouble()
        return (worldCost ?: defaultCost).coerceAtLeast(0.0)
    }

    fun getClaimPowerCost(worldId: UUID): Double = getClaimPowerCost(plugin.server.getWorld(worldId)?.name)

    /** The total power the given chunks would count against a faction's power. */
    fun getClaimPowerCost(chunks: Collection<MfChunkPosition>): Double =
        chunks.groupingBy { it.worldId }.eachCount().entries.sumOf { (worldId, count) -> getClaimPowerCost(worldId) * count }

    /** The exact demesne allowance, including a partially affordable next chunk. */
    fun getClaimAllowance(power: Double): Double {
        val settings = MfDemesne.Settings.from(plugin.config)
        if (settings.flat) return power.coerceAtLeast(0.0)
        val complete = MfDemesne.maxChunks(power, settings)
        val used = MfDemesne.powerFor(complete, settings)
        val nextCost = MfDemesne.powerFor(complete + 1, settings) - used
        return complete + ((power - used).coerceAtLeast(0.0) / nextCost)
    }

    /** All claim gates share the same curve and per-world cost calculation. */
    fun canAllocateClaims(factionId: MfFactionId, power: Double, chunks: Collection<MfChunkPosition>): Boolean =
        getClaimPowerUsed(factionId) + getClaimPowerCost(chunks) <= getClaimAllowance(power)

    /** Whether an enemy's existing land exceeds its current curved, weighted allowance. */
    fun isOverClaimAllowance(factionId: MfFactionId, power: Double): Boolean =
        getClaimPowerUsed(factionId) > getClaimAllowance(power)

    /** Display the total number of chunks affordable when further claims use this world's cost. */
    fun getClaimLimit(factionId: MfFactionId, power: Double, worldId: UUID?): Double {
        val allowance = getClaimAllowance(power)
        val cost = if (worldId == null) getClaimPowerCost(null as String?) else getClaimPowerCost(worldId)
        if (cost <= 0.0) return Double.POSITIVE_INFINITY
        return getClaimCount(factionId) + floor((allowance - getClaimPowerUsed(factionId)) / cost)
    }

    /** Keep the common, default-cost movement/claim check O(1) through the maintained index. */
    fun getClaimPowerUsed(factionId: MfFactionId): Double {
        if (getClaimPowerCost(null as String?) == 1.0 &&
            plugin.config.getConfigurationSection("factions.claimPowerCostByWorld")?.getValues(false)
                .orEmpty().values.all { (it as? Number)?.toDouble() == 1.0 }
        ) {
            return getClaimCount(factionId).toDouble()
        }
        return getClaims(factionId).groupingBy { it.worldId }.eachCount().entries
            .sumOf { (worldId, count) -> getClaimPowerCost(worldId) * count }
    }

    @JvmName("getClaimsByFactionId")
    fun getClaims(factionId: MfFactionId): List<MfClaimedChunk> =
        claimKeysByFaction[factionId]?.mapNotNull(claimsByKey::get) ?: emptyList()

    /** O(1) count of the chunks a faction has claimed. Prefer this over `getClaims(factionId).size`. */
    fun getClaimCount(factionId: MfFactionId): Int = claimKeysByFaction[factionId]?.size ?: 0

    /** O(1) check for whether a faction has any claims. Prefer this over `getClaims(factionId).isNotEmpty()`. */
    fun hasClaims(factionId: MfFactionId): Boolean = !claimKeysByFaction[factionId].isNullOrEmpty()

    /** Third-party exceptions to territory protection. See [ClaimOverrideRegistry]. */
    val claimOverrides = ClaimOverrideRegistry(plugin.logger)

    /**
     * Whether a registered [ClaimOverrideProvider] grants [playerId] an exception at this exact
     * block for this exact [action].
     *
     * ## Why this is a separate call rather than an argument to [isInteractionAllowed]
     *
     * The obvious design is a wider overload of the protection check itself. It was tried and
     * rejected, for two reasons that only became visible once the existing suite ran against it.
     *
     * First, **it silently weakened the tests.** MF's listener tests mock `MfClaimService`, so
     * every stub of `isInteractionAllowed` stops intercepting the moment listeners call a different
     * overload. Mockito then returns `false` for the unstubbed one — which happens to be what most
     * of those stubs already said, so the majority of the suite kept passing while no longer
     * exercising anything. Only the handful of `thenReturn(true)` cases failed. A change that leaves
     * a protection suite green for the wrong reason is worse than one that breaks it loudly.
     *
     * Second, it hid the additive property. Written as a separate condition at each call site, the
     * shape is `denied by MF && not overridden`, and it is obvious by inspection that an override
     * can only widen permission and never narrow it. Buried inside the check, that guarantee
     * depends on reading the implementation.
     *
     * ## Ordering does not matter here, and that is the point
     *
     * Because this is consulted only when MF has already decided to deny, it does not matter that
     * MF's own logic returns early for a factionless player on its third line. The exception is
     * evaluated independently, so a factionless priest hosted on another group's land is reached —
     * which a provider loop appended inside the existing method would never have managed.
     *
     * @return true only when some provider affirmatively permits it
     */
    fun isOverridden(
        playerId: MfPlayerId,
        world: World,
        x: Int,
        y: Int,
        z: Int,
        action: ClaimAction
    ): Boolean {
        // The common server registers no providers at all; this keeps the hot path free.
        if (claimOverrides.isEmpty()) {
            return false
        }
        val playerUuid = runCatching { UUID.fromString(playerId.value) }.getOrNull() ?: return false
        return claimOverrides.allows(playerUuid, world, x, y, z, action)
    }

    @JvmName("isInteractionAllowedForPlayerInChunk")
    fun isInteractionAllowed(playerId: MfPlayerId, claim: MfClaimedChunk): Boolean {
        val factionService = plugin.services.factionService
        val playerFaction = factionService.getFaction(playerId) ?: return false
        if (claim.factionId == playerFaction.id) return true
        val claimFaction = factionService.getFaction(claim.factionId) ?: return true
        val relationshipService = plugin.services.factionRelationshipService
        val vassals = relationshipService.getVassalTree(claim.factionId)
        if (claimFaction.flags[plugin.flags.vassalageTreeCanInteractWithLand] && vassals.contains(playerFaction.id)) return true
        val lieges = relationshipService.getLiegeChain(claim.factionId)
        if (claimFaction.flags[plugin.flags.liegeChainCanInteractWithLand] && lieges.contains(playerFaction.id)) return true
        val allies = relationshipService.getRelationships(claim.factionId, MfFactionRelationshipType.ALLY).map { it.targetId }
        if (claimFaction.flags[plugin.flags.alliesCanInteractWithLand] && allies.contains(playerFaction.id)) return true
        val atWar = relationshipService.getRelationships(claim.factionId, MfFactionRelationshipType.AT_WAR).map { it.targetId }
        if (plugin.config.getBoolean("pvp.enableWartimeBlockDestruction") && atWar.contains(playerFaction.id)) return true
        return false
    }

    /**
     * Checks if ladder placement is allowed in enemy territory during wartime.
     * This is used to allow players to place ladders for sieges when their faction is at war with the territory owner.
     *
     * @param playerId The ID of the player attempting to place a ladder
     * @param claim The claimed chunk where the player is attempting the action
     * @param isLadder Whether the item being placed is a ladder
     * @return true if ladder placement should be allowed, false otherwise
     */
    fun isWartimeLadderPlacementAllowed(playerId: MfPlayerId, claim: MfClaimedChunk, isLadder: Boolean): Boolean {
        if (!isLadder) return false
        if (!plugin.config.getBoolean("factions.laddersPlaceableInEnemyFactionTerritory")) return false

        val factionService = plugin.services.factionService
        val playerFaction = factionService.getFaction(playerId) ?: return false
        val claimFactionId = claim.factionId

        val relationshipService = plugin.services.factionRelationshipService
        return relationshipService.getFactionsAtWarWith(playerFaction.id).contains(claimFactionId)
    }

    /**
     * Checks if placing a block of the given material is allowed in enemy territory during wartime
     * because it appears in the `factions.wartimePlaceableBlocks` config list.
     *
     * @param playerId The ID of the player attempting to place the block
     * @param claim The claimed chunk where the player is attempting the action
     * @param material The material of the block being placed
     * @return true if placement should be allowed, false otherwise
     */
    fun isWartimePlaceableBlock(playerId: MfPlayerId, claim: MfClaimedChunk, material: Material): Boolean =
        isWartimeBlockActionAllowed(playerId, claim, material, "factions.wartimePlaceableBlocks")

    /**
     * Checks if breaking a block of the given material is allowed in enemy territory during wartime
     * because it appears in the `factions.wartimeBreakableBlocks` config list.
     *
     * @param playerId The ID of the player attempting to break the block
     * @param claim The claimed chunk where the player is attempting the action
     * @param material The material of the block being broken
     * @return true if breaking should be allowed, false otherwise
     */
    fun isWartimeBreakableBlock(playerId: MfPlayerId, claim: MfClaimedChunk, material: Material): Boolean =
        isWartimeBlockActionAllowed(playerId, claim, material, "factions.wartimeBreakableBlocks")

    /**
     * Checks if interacting with a block of the given material is allowed in enemy territory during wartime
     * because it appears in the `factions.wartimeInteractableBlocks` config list.
     *
     * @param playerId The ID of the player attempting to interact with the block
     * @param claim The claimed chunk where the player is attempting the action
     * @param material The material of the block being interacted with
     * @return true if interaction should be allowed, false otherwise
     */
    fun isWartimeInteractableBlock(playerId: MfPlayerId, claim: MfClaimedChunk, material: Material): Boolean =
        isWartimeBlockActionAllowed(playerId, claim, material, "factions.wartimeInteractableBlocks")

    private fun isWartimeBlockActionAllowed(playerId: MfPlayerId, claim: MfClaimedChunk, material: Material, configKey: String): Boolean {
        val blocks = MfMaterialList(plugin.config.getStringList(configKey))
        if (material !in blocks) return false
        val factionService = plugin.services.factionService
        val playerFaction = factionService.getFaction(playerId) ?: return false
        val relationshipService = plugin.services.factionRelationshipService
        return relationshipService.getFactionsAtWarWith(playerFaction.id).contains(claim.factionId)
    }

    // Checks whether a set of chunks has at least one chunk that is adjacent to an existing claim. Works across multiple worlds.
    fun isClaimAdjacent(id: MfFactionId, vararg chunks: MfChunkPosition): Boolean {
        return chunks.any { chunk ->
            getClaim(chunk.worldId, chunk.x - 1, chunk.z)?.factionId == id ||
                getClaim(chunk.worldId, chunk.x + 1, chunk.z)?.factionId == id ||
                getClaim(chunk.worldId, chunk.x, chunk.z - 1)?.factionId == id ||
                getClaim(chunk.worldId, chunk.x, chunk.z + 1)?.factionId == id
        }
    }

    fun save(claim: MfClaimedChunk) = persist(claim, validateNewClaimWorld = true, requireExisting = false)

    /** Wait until every claim mutation already holding the lock has finished. */
    fun mutationBarrier() = plugin.fenceSiegeMutation { mutationLock.withLock { Unit } }

    /** Create wilderness land only while it is still unclaimed, under the claim mutation lock. */
    fun claimIfUnclaimed(claim: MfClaimedChunk) =
        persist(claim, validateNewClaimWorld = true, requireExisting = false, requireUnclaimed = true)

    /**
     * Change the owner of a claim that is already present, without consulting Bukkit's world
     * registry. Recovery workers move persisted land by UUID and coordinates off the server thread;
     * blocked-world validation is a rule for creating new land, not for changing who owns an
     * existing database row.
     */
    fun transferOwnership(claim: MfClaimedChunk) =
        persist(claim, validateNewClaimWorld = false, requireExisting = true)

    /**
     * Change an existing claim only while it is still held by [expectedOwner].
     *
     * Multi-step recovery code works from a frozen land snapshot. The comparison prevents an
     * unclaim or third-party overclaim between that snapshot and this write from being overwritten.
     */
    fun transferOwnership(expectedOwner: MfFactionId, claim: MfClaimedChunk) =
        persist(
            claim,
            validateNewClaimWorld = false,
            requireExisting = true,
            expectedOwner = expectedOwner
        )

    private fun persist(
        claim: MfClaimedChunk,
        validateNewClaimWorld: Boolean,
        requireExisting: Boolean,
        expectedOwner: MfFactionId? = null,
        requireUnclaimed: Boolean = false
    ) = plugin.fenceSiegeMutation {
        mutationLock.withLock {
        resultFrom {
            if (wildernessReservations.isReserved(claim.worldId, claim.x, claim.z)) {
                throw EventCancelledException("Land is temporarily reserved; retry shortly")
            }
            val prior = claimsByKey[ClaimKey(claim)]
            if (requireUnclaimed) {
                require(prior == null) {
                    "Claim at ${claim.worldId}:${claim.x},${claim.z} is no longer wilderness"
                }
            }
            if (requireExisting) {
                requireNotNull(prior) { "No existing claim at ${claim.worldId}:${claim.x},${claim.z}" }
            }
            if (expectedOwner != null) {
                require(prior?.factionId == expectedOwner) {
                    "Claim at ${claim.worldId}:${claim.x},${claim.z} is no longer owned by ${expectedOwner.value}"
                }
            }
            require(claim.factionId !in deletingFactions) {
                "Faction ${claim.factionId.value} is being deleted"
            }
            require(prior == null || prior.factionId !in deletingFactions) {
                "Faction ${prior?.factionId?.value} is being deleted"
            }
            if (validateNewClaimWorld && prior == null) {
                val world = plugin.server.getWorld(claim.worldId)
                if (world != null && isClaimingBlockedInWorld(world)) {
                    throw WorldClaimBlockedException("Claims are not allowed in this world")
                }
                val position = MfChunkPosition(claim.worldId, claim.x, claim.z)
                if (isChunkClaimBlocked(position) || isClaimBlockedByWorldGuard(position)) {
                    throw WorldClaimBlockedException("Claims are not allowed at this location")
                }
            }
            val factionService = plugin.services.factionService
            val faction = factionService.getFaction(claim.factionId).let(::requireNotNull)
            // The stable-API event, and it fires BEFORE MedievalFactions' own.
            //
            // The order is the point. Whichever event is checked last is the real gate, and everything
            // after it observes a decision it can no longer influence -- so with this one second, a
            // MONITOR handler of FactionClaimEvent (the event every existing third-party plugin binds
            // to, and the one whose contract says MONITOR sees the outcome) was being told about claims
            // that then never happened. MF's own event stays the final word; this one is an earlier gate.
            //
            // It exists because a consumer with a rule that has to FORBID a claim had nothing on the
            // stable API to bind to: ClaimOverrideProvider is additive only, and refusing the command
            // misses autoclaim entirely, which needs no command at all. Fired inside save() so it sits
            // underneath every route into a claim.
            //
            // Reading `claim` rather than `event.claim` is safe and necessary: FactionClaimEvent.claim
            // is a val, so no handler could have changed it anyway, and it does not exist yet here.
            val previousOwner = prior?.factionId
            val apiEvent = FactionClaimAttemptEvent(
                FactionId(claim.factionId.value),
                claim.worldId,
                claim.x,
                claim.z,
                previousOwner?.let { FactionId(it.value) },
                !plugin.server.isPrimaryThread
            )
            ChildMutationCallbackGuard.callEvent(plugin, apiEvent)
            if (apiEvent.isCancelled) throw EventCancelledException("Claim refused by a plugin")
            val event = FactionClaimEvent(claim.factionId, claim, !plugin.server.isPrimaryThread)
            ChildMutationCallbackGuard.callEvent(plugin, event)
            if (event.isCancelled) throw EventCancelledException("Event cancelled")
            val lockService = plugin.services.lockService
            val changesOwner = prior != null && prior.factionId != event.claim.factionId
            val commit = {
                val result = plugin.commitSiegeRepository { repository.upsert(event.claim) }
                // The map write and the secondary index MUST move together, under the map's own per-key
                // lock, and a plain put() followed by the index calls does not do that.
                //
                // The race it permits is not theoretical and it does not heal. Take an unclaimed chunk that
                // two threads claim at once, A for faction F and B for faction G. A's put returns null, so A
                // is going to index F. B's put then returns A's value, so B unindexes F and indexes G. A,
                // still behind, now indexes F. The map ends up saying G while claimKeysByFaction holds keys
                // for BOTH -- F keeps a phantom claim it does not own, and nothing ever removes it, because
                // every later correction is keyed on what the map says.
                //
                // Reachable because MF's own command layer calls this off the main thread from ~119 async
                // task sites, and because the stable API exposes claim() to consumers with no ordering of
                // its own. Unlike faction saves, claims have no version column and so no optimistic lock to
                // catch the second writer.
                //
                // compute() is used purely for the atomicity of the whole block; the value returned is
                // always the new claim. The index maps are different maps, which is what makes updating
                // them inside the remapping function legal.
                val previous = AtomicReference<MfClaimedChunk?>()
                claimsByKey.compute(ClaimKey(result)) { _, existing ->
                    previous.set(existing)
                    if (existing == null) {
                        indexClaim(result)
                    } else if (existing.factionId != result.factionId) {
                        unindexClaim(existing)
                        indexClaim(result)
                    }
                    result
                }
                if (changesOwner) {
                    // The repository deleted these rows in the same transaction as the owner update.
                    // The shared lock boundary keeps readers and a stale lock creator out until both
                    // the claim and lock caches mirror that durable state.
                    lockService.unloadLockedBlocks(prior!!)
                }
                result to previous.get()
            }
            val (result, previousClaim) = if (changesOwner) {
                lockService.withMutationLock(commit)
            } else {
                commit()
            }
            if (changesOwner) {
                // The old charter is not inherited by the conqueror. Turn it into a durable
                // decision/retrieval record before the post-commit owner-change notice fires.
                val embassyOutcome = plugin.services.embassyService.invalidateClaim(result.worldId, result.x, result.z)
                if (embassyOutcome is Failure) {
                    // The live owner check in EmbassyService already stops stale guest rights.
                    plugin.logger.severe("Could not record conquered embassy: ${embassyOutcome.reason.message}")
                }
            }
            if (previousClaim != null && previousClaim.factionId != result.factionId) {
                clearHomeIfInLostChunks(previousClaim.factionId, listOf(previousClaim))
            }
            // The one place in MF where the outgoing and incoming owners of a chunk are both known, and
            // the write has already succeeded. The stable API's ClaimOwnerChangedEvent needs both, and
            // MF's own FactionClaimEvent above carries neither the old owner nor a guarantee that the
            // upsert happened. The bridge is silent when the owner has not actually changed.
            ApiClaimEventBridge.ownerChanged(plugin, result.worldId, result.x, result.z, previousClaim?.factionId, result.factionId)
            plugin.server.scheduler.runTask(
                plugin,
                Runnable {
                    val world = plugin.server.getWorld(event.claim.worldId)
                    if (world != null) {
                        val players = world.players.filter { it.location.chunk.x == claim.x && it.location.chunk.z == claim.z }
                        if (players.isNotEmpty()) {
                            plugin.server.scheduler.runTask(
                                plugin,
                                Runnable {
                                    players.forEach { player ->
                                        val title = "${ChatColor.of(faction.flags[plugin.flags.color])}${faction.displayName}"
                                        val subtitle = "${ChatColor.of(faction.flags[plugin.flags.color])}${faction.description}"
                                        if (plugin.config.getBoolean("factions.titleTerritoryIndicator")) {
                                            player.resetTitle()
                                            player.sendTitle(
                                                title,
                                                subtitle,
                                                plugin.config.getInt("factions.titleTerritoryFadeInLength"),
                                                plugin.config.getInt("factions.titleTerritoryDuration"),
                                                plugin.config.getInt("factions.titleTerritoryFadeOutLength")
                                            )
                                        }
                                        if (plugin.config.getBoolean("factions.actionBarTerritoryIndicator")) {
                                            player.spigot().sendMessage(ACTION_BAR, *TextComponent.fromLegacyText(title))
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            )
            val mapService = plugin.services.mapService
            if (mapService != null && !plugin.config.getBoolean("dynmap.onlyRenderTerritoriesUponStartup")) {
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        mapService.scheduleUpdateClaims(faction)
                    }
                )
            }
            return@resultFrom result
        }.mapFailure { exception ->
            ServiceFailure(exception.toServiceFailureType(), "Service error: ${exception.message}", exception)
        }
    }
    }

    fun delete(claim: MfClaimedChunk) = plugin.fenceSiegeMutation {
        mutationLock.withLock {
        resultFrom {
            val live = requireNotNull(claimsByKey[ClaimKey(claim)]) {
                "No existing claim at ${claim.worldId}:${claim.x},${claim.z}"
            }
            require(live.factionId == claim.factionId) {
                "Claim at ${claim.worldId}:${claim.x},${claim.z} is no longer owned by ${claim.factionId.value}"
            }
            require(live.factionId !in deletingFactions) {
                "Faction ${live.factionId.value} is being deleted"
            }
            val apiEvent = FactionUnclaimAttemptEvent(
                FactionId(live.factionId.value),
                live.worldId,
                live.x,
                live.z,
                !plugin.server.isPrimaryThread
            )
            ChildMutationCallbackGuard.callEvent(plugin, apiEvent)
            if (apiEvent.isCancelled) throw EventCancelledException("Unclaim refused by a plugin")
            val event = FactionUnclaimEvent(live.factionId, live, !plugin.server.isPrimaryThread)
            ChildMutationCallbackGuard.callEvent(plugin, event)
            if (event.isCancelled) throw EventCancelledException("Event cancelled")
            val (result, removedClaim) = plugin.services.embassyService.withClaimRelease(live) {
                val deleted = plugin.commitSiegeRepository { repository.delete(event.claim.worldId, event.claim.x, event.claim.z) }
                val removed = claimsByKey.remove(ClaimKey(event.claim))
                if (removed != null) unindexClaim(removed)
                deleted to removed
            }
            if (removedClaim != null) {
                clearHomeIfInLostChunks(removedClaim.factionId, listOf(removedClaim))
            }
            // Land returning to wilderness is an ownership change like any other, so the API reports it
            // here too. FactionUnclaimedChunkEvent already covers "faction X gave up a chunk"; this
            // covers the same moment in the shape a consumer tracking tenancy wants, with a null new
            // owner. A chunk that was not in the cache yields previous == new == null and fires nothing.
            ApiClaimEventBridge.ownerChanged(plugin, event.claim.worldId, event.claim.x, event.claim.z, removedClaim?.factionId, null)
            removedClaim?.let { ApiClaimEventBridge.unclaimed(plugin, it) }
            plugin.server.scheduler.runTask(
                plugin,
                Runnable {
                    val world = plugin.server.getWorld(event.claim.worldId)
                    if (world != null) {
                        val players = world.players.filter { it.location.chunk.x == claim.x && it.location.chunk.z == claim.z }
                        if (players.isNotEmpty()) {
                            players.forEach { player ->
                                val title =
                                    "${ChatColor.of(plugin.config.getString("wilderness.color"))}${plugin.language["Wilderness"]}"
                                if (plugin.config.getBoolean("factions.titleTerritoryIndicator")) {
                                    player.resetTitle()
                                    player.sendTitle(
                                        title,
                                        null,
                                        plugin.config.getInt("factions.titleTerritoryFadeInLength"),
                                        plugin.config.getInt("factions.titleTerritoryDuration"),
                                        plugin.config.getInt("factions.titleTerritoryFadeOutLength")
                                    )
                                }
                                if (plugin.config.getBoolean("factions.actionBarTerritoryIndicator")) {
                                    player.spigot().sendMessage(ACTION_BAR, *TextComponent.fromLegacyText(title))
                                }
                            }
                        }
                    }
                }
            )
            val mapService = plugin.services.mapService
            if (mapService != null) {
                val factionService = plugin.services.factionService
                val faction = factionService.getFaction(claim.factionId)
                if (faction != null && !plugin.config.getBoolean("dynmap.onlyRenderTerritoriesUponStartup")) {
                    plugin.server.scheduler.runTask(
                        plugin,
                        Runnable {
                            mapService.scheduleUpdateClaims(faction)
                        }
                    )
                }
            }
            val lockService = plugin.services.lockService
            lockService.unloadLockedBlocks(claim)
            return@resultFrom result
        }.mapFailure { exception ->
            ServiceFailure(exception.toServiceFailureType(), "Service error: ${exception.message}", exception)
        }
    }
    }

    // One cancellable pre-write event for the whole operation, but no per-chunk notifications.
    // A large faction can put thousands of chunks through /f unclaimall at once; scheduling an
    // event per chunk would stall a tick. Faction deletion uses a separate database cascade.
    @JvmName("deleteAllClaimsByFactionId")
    fun deleteAllClaims(factionId: MfFactionId) = plugin.fenceSiegeMutation {
        mutationLock.withLock {
        resultFrom {
            require(factionId !in deletingFactions) { "Faction ${factionId.value} is being deleted" }
            val apiEvent = FactionUnclaimAllAttemptEvent(
                FactionId(factionId.value),
                !plugin.server.isPrimaryThread
            )
            ChildMutationCallbackGuard.callEvent(plugin, apiEvent)
            if (apiEvent.isCancelled) throw EventCancelledException("Bulk unclaim refused by a plugin")
            val (result, removed) = plugin.services.embassyService.withAllClaimsRelease(factionId) {
                val deleted = plugin.commitSiegeRepository { repository.deleteAll(factionId) }
                deleted to evictAllClaimsLocked(factionId)
            }
            clearHomeIfInLostChunks(factionId, removed)
            return@resultFrom result
        }.mapFailure { exception ->
            ServiceFailure(exception.toServiceFailureType(), "Service error: ${exception.message}", exception)
        }
    }
    }

    /** Mirror a successful database cascade without issuing another delete. */
    internal fun evictAllClaims(factionId: MfFactionId) {
        plugin.fenceSiegeMutation { mutationLock.withLock { evictAllClaimsLocked(factionId) } }
    }

    private fun evictAllClaimsLocked(factionId: MfFactionId): List<MfClaimedChunk> {
        val claimsToDelete = claimsByKey.entries
            .filter { it.value.factionId == factionId }
            .sortedWith(compareBy({ it.value.worldId.toString() }, { it.value.x }, { it.value.z }))
        val lockService = plugin.services.lockService
        val removed = ArrayList<MfClaimedChunk>(claimsToDelete.size)
        claimsToDelete.forEach { (key, value) ->
            if (claimsByKey.remove(key, value)) {
                unindexClaim(value)
                removed.add(value)
            }
        }
        // The database removes mf_locked_block rows through the claim foreign-key cascade. Mirror
        // that in memory with one lock-cache pass, rather than one full scan per deleted chunk.
        lockService.unloadLockedBlocks(removed)
        return removed
    }

    private fun clearHomeIfInLostChunks(factionId: MfFactionId, lostChunks: List<MfClaimedChunk>) {
        if (lostChunks.isEmpty() || !plugin.config.getBoolean("factions.clearHomeOnChunkLoss", false)) return
        // The claim write has already committed. A failed home write or notification must not
        // report that the land mutation failed or suppress its normal owner-change publication.
        val updated = try {
            plugin.services.factionService.clearHomeAfterClaimLoss(factionId) { home ->
                lostChunks.any { it.contains(home) }
            }
        } catch (failure: Exception) {
            plugin.logger.warning("Could not clear the home of faction ${factionId.value} after claim loss (${failure.javaClass.simpleName})")
            return
        } ?: return
        try {
            plugin.server.scheduler.runTask(
                plugin,
                Runnable {
                    updated.sendMessage(
                        plugin.language["FactionHomeClearedOnChunkLossNotificationTitle"],
                        plugin.language["FactionHomeClearedOnChunkLossNotificationBody"]
                    )
                }
            )
        } catch (failure: Exception) {
            plugin.logger.warning("Could not schedule the home-loss notification for faction ${factionId.value} (${failure.javaClass.simpleName})")
        }
    }

    private fun MfClaimedChunk.contains(position: MfPosition): Boolean =
        worldId == position.worldId && x == floor(position.x / 16).toInt() && z == floor(position.z / 16).toInt()

    /** Fence new claim writes before a faction's parent row is cascade-deleted. */
    internal fun blockFactionDeletion(factionId: MfFactionId) = plugin.fenceSiegeMutation {
        mutationLock.withLock {
        check(deletingFactions.add(factionId)) { "Faction ${factionId.value} is already being deleted" }
    }
    }

    internal fun unblockFactionDeletion(factionId: MfFactionId) = plugin.fenceSiegeMutation {
        mutationLock.withLock {
        deletingFactions.remove(factionId)
    }
    }

    private fun indexClaim(claim: MfClaimedChunk) {
        claimKeysByFaction.computeIfAbsent(claim.factionId) { ConcurrentHashMap.newKeySet() }.add(ClaimKey(claim))
    }

    private fun unindexClaim(claim: MfClaimedChunk) {
        claimKeysByFaction.computeIfPresent(claim.factionId) { _, keys ->
            keys.remove(ClaimKey(claim))
            if (keys.isEmpty()) null else keys
        }
    }

    private fun Exception.toServiceFailureType(): ServiceFailureType {
        return when (this) {
            is OptimisticLockingFailureException -> ServiceFailureType.CONFLICT
            else -> ServiceFailureType.GENERAL
        }
    }
}

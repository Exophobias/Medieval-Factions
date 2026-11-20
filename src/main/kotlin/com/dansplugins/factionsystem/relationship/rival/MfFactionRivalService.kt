package com.dansplugins.factionsystem.relationship.rival

import com.dansplugins.factionsystem.MedievalFactions
import com.dansplugins.factionsystem.api.FactionId
import com.dansplugins.factionsystem.api.event.FactionRelationshipCreateAttemptEvent
import com.dansplugins.factionsystem.exception.EventCancelledException
import com.dansplugins.factionsystem.faction.ChildMutationCallbackGuard
import com.dansplugins.factionsystem.faction.MfFactionId
import com.dansplugins.factionsystem.failure.ServiceFailure
import com.dansplugins.factionsystem.failure.ServiceFailureType
import com.dansplugins.factionsystem.siege.commitSiegeRepository
import dev.forkhandles.result4k.Result4k
import dev.forkhandles.result4k.mapFailure
import dev.forkhandles.result4k.resultFrom
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Rivals (#1896): factions a faction has named as its rivals with `/faction rival`. Rivalry is shown in
 * `/faction info` and has no other effect. Rivals of a faction that no longer exists are never returned, so a disband
 * needs no clean-up here (the database also removes them with the faction).
 */
class MfFactionRivalService(private val plugin: MedievalFactions, private val repository: MfFactionRivalRepository) {

    private val rivals = CopyOnWriteArrayList<MfFactionRival>()

    init {
        rivals.addAll(repository.getRivals())
        plugin.logger.info("${rivals.size} faction rivalries loaded")
    }

    @JvmName("getRivalsByFactionId")
    fun getRivals(factionId: MfFactionId): List<MfFactionRival> =
        rivals.filter { it.factionId == factionId && exists(it.targetId) }

    @JvmName("getRival")
    fun getRival(factionId: MfFactionId, targetId: MfFactionId): MfFactionRival? =
        rivals.firstOrNull { it.factionId == factionId && it.targetId == targetId }

    fun add(rival: MfFactionRival): Result4k<MfFactionRival, ServiceFailure> = resultFrom {
        plugin.services.factionRelationshipService.withRelationshipMutation(rival.factionId, rival.targetId) {
            require(exists(rival.factionId) && exists(rival.targetId)) { "Rivalry requires two existing factions" }
            val event = FactionRelationshipCreateAttemptEvent(
                FactionId(rival.factionId.value),
                FactionId(rival.targetId.value),
                FactionId(rival.factionId.value),
                FactionRelationshipCreateAttemptEvent.Type.RIVAL,
                !plugin.server.isPrimaryThread
            )
            ChildMutationCallbackGuard.callEvent(plugin, event)
            if (event.isCancelled) throw EventCancelledException("Rivalry refused by a plugin")
            val saved = plugin.commitSiegeRepository { repository.insert(rival) }
            rivals.removeIf { it.factionId == saved.factionId && it.targetId == saved.targetId }
            rivals.add(saved)
            saved
        }
    }.mapFailure { exception ->
        ServiceFailure(ServiceFailureType.GENERAL, "Service error: ${exception.message}", exception)
    }

    @JvmName("removeRival")
    fun remove(factionId: MfFactionId, targetId: MfFactionId): Result4k<Unit, ServiceFailure> = resultFrom {
        plugin.services.factionRelationshipService.withRelationshipMutation(factionId, targetId) {
            plugin.commitSiegeRepository { repository.delete(factionId, targetId) }
            rivals.removeIf { it.factionId == factionId && it.targetId == targetId }
            Unit
        }
    }.mapFailure { exception ->
        ServiceFailure(ServiceFailureType.GENERAL, "Service error: ${exception.message}", exception)
    }

    /** Mirror the database cascade only after the faction deletion committed. */
    internal fun evictForDeletedFaction(factionId: MfFactionId) {
        rivals.removeIf { it.factionId == factionId || it.targetId == factionId }
    }

    /** Incoming and outgoing rows both block adoption, including malformed one-sided records. */
    fun hasRivals(factionId: MfFactionId): Boolean =
        rivals.any { it.factionId == factionId || it.targetId == factionId }

    private fun exists(factionId: MfFactionId) = plugin.services.factionService.getFaction(factionId) != null
}

package com.dansplugins.factionsystem.duel

import com.dansplugins.factionsystem.MedievalFactions
import com.dansplugins.factionsystem.failure.OptimisticLockingFailureException
import com.dansplugins.factionsystem.failure.ServiceFailure
import com.dansplugins.factionsystem.failure.ServiceFailureType
import com.dansplugins.factionsystem.fixture.guardFixturePlayers
import com.dansplugins.factionsystem.player.MfPlayerId
import com.dansplugins.factionsystem.siege.commitSiegeRepository
import com.dansplugins.factionsystem.siege.fenceSiegeMutation
import dev.forkhandles.result4k.mapFailure
import dev.forkhandles.result4k.resultFrom
import java.util.concurrent.ConcurrentHashMap

class MfDuelService(
    private val plugin: MedievalFactions,
    private val duelRepo: MfDuelRepository,
    private val duelInviteRepo: MfDuelInviteRepository
) {

    private val duelsById = ConcurrentHashMap<MfDuelId, MfDuel>()
    val duels: List<MfDuel>
        get() = duelsById.values.toList()

    // Serialize repository writes and publish one snapshot per commit. A separate remove/add
    // would let overlapping challenges duplicate the pair or briefly hide it from readers.
    private val inviteWriteLock = Any()

    @Volatile
    private var duelInvites: List<MfDuelInvite>

    init {
        plugin.logger.info("Loading duels...")
        var startTime = System.currentTimeMillis()
        duelsById.putAll(duelRepo.getDuels().associateBy(MfDuel::id))
        plugin.logger.info("${duels.size} duels loaded (${System.currentTimeMillis() - startTime}ms)")

        plugin.logger.info("Loading duel invites...")
        startTime = System.currentTimeMillis()
        duelInvites = duelInviteRepo.getInvites().distinctBy { it.inviterId to it.inviteeId }
        plugin.logger.info("${duelInvites.size} duel invites loaded (${System.currentTimeMillis() - startTime}ms)")
    }

    @JvmName("getDuelByPlayerId")
    fun getDuel(playerId: MfPlayerId): MfDuel? {
        return duelsById.values.singleOrNull { it.challengerId == playerId || it.challengedId == playerId }
    }

    @JvmName("getDuelByDuelId")
    fun getDuel(duelId: MfDuelId): MfDuel? {
        return duelsById[duelId]
    }

    fun save(duel: MfDuel) = resultFrom {
        plugin.fenceSiegeMutation {
        plugin.guardFixturePlayers(listOf(duel.challengerId.value, duel.challengedId.value)) {
            val result = plugin.commitSiegeRepository { duelRepo.upsert(duel) }
            duelsById[result.id] = result
            result
        }
    }
    }.mapFailure { exception ->
        ServiceFailure(exception.toServiceFailureType(), "Service error: ${exception.message}", exception)
    }

    @JvmName("deleteDuelByDuelId")
    fun delete(duelId: MfDuelId) = resultFrom {
        plugin.fenceSiegeMutation {
        val result = plugin.commitSiegeRepository { duelRepo.delete(duelId) }
        duelsById.remove(duelId)
        result
    }
    }.mapFailure { exception ->
        ServiceFailure(exception.toServiceFailureType(), "Service error: ${exception.message}", exception)
    }

    @JvmName("getInviteByInviterIdAndInviteeId")
    fun getInvite(inviter: MfPlayerId, invitee: MfPlayerId) = duelInvites.singleOrNull { it.inviterId == inviter && it.inviteeId == invitee }

    @JvmName("getInvitesByInviteeId")
    fun getInvitesByInvitee(invitee: MfPlayerId) = duelInvites.filter { it.inviteeId == invitee }

    @JvmName("getInvitesByInviterId")
    fun getInvitesByInviter(inviter: MfPlayerId) = duelInvites.filter { it.inviterId == inviter }

    fun save(invite: MfDuelInvite) = resultFrom {
        plugin.guardFixturePlayers(listOf(invite.inviterId.value, invite.inviteeId.value)) {
            synchronized(inviteWriteLock) {
                val result = duelInviteRepo.upsert(invite)
                duelInvites = duelInvites.filterNot { it.inviterId == result.inviterId && it.inviteeId == result.inviteeId } + result
                result
            }
        }
    }.mapFailure { exception ->
        ServiceFailure(exception.toServiceFailureType(), "Service error: ${exception.message}", exception)
    }

    @JvmName("deleteInviteByInviterIdAndInviteeId")
    fun deleteInvite(inviter: MfPlayerId, invitee: MfPlayerId) = resultFrom {
        synchronized(inviteWriteLock) {
            duelInviteRepo.deleteInvite(inviter, invitee)
            duelInvites = duelInvites.filterNot { it.inviterId == inviter && it.inviteeId == invitee }
        }
    }.mapFailure { exception ->
        ServiceFailure(exception.toServiceFailureType(), "Service error: ${exception.message}", exception)
    }

    private fun Exception.toServiceFailureType(): ServiceFailureType {
        return when (this) {
            is OptimisticLockingFailureException -> ServiceFailureType.CONFLICT
            else -> ServiceFailureType.GENERAL
        }
    }
}

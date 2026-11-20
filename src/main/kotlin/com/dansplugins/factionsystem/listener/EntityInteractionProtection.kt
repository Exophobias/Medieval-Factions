package com.dansplugins.factionsystem.listener

import com.dansplugins.factionsystem.MedievalFactions
import com.dansplugins.factionsystem.api.ClaimAction
import com.dansplugins.factionsystem.claim.EmbassyAccessDecision
import com.dansplugins.factionsystem.claim.MfEmbassyStatus
import com.dansplugins.factionsystem.locks.MfLockedEntity
import com.dansplugins.factionsystem.player.MfPlayer
import com.dansplugins.factionsystem.player.MfPlayerId
import dev.forkhandles.result4k.onFailure
import org.bukkit.ChatColor.RED
import org.bukkit.Material
import org.bukkit.entity.ArmorStand
import org.bukkit.entity.Entity
import org.bukkit.entity.EntityType
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerInteractAtEntityEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.InventoryHolder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Level.SEVERE

/**
 * The plain and precise-hit events have separate Bukkit handler lists. Both must enforce the same
 * claim policy; only their notices may be deduplicated. Reuse the established wilderness settings
 * and villager trade flag, without adding an upstream option that disables general protection.
 */
class EntityInteractionProtection(
    private val plugin: MedievalFactions,
    private val entityLockInteraction: EntityLockInteraction = EntityLockInteraction(plugin),
    private val nanoTime: () -> Long = System::nanoTime
) : Listener {
    private data class Notice(val entity: UUID, val message: String, val sentAt: Long)
    private val notices = ConcurrentHashMap<UUID, Notice>()
    private val pendingPlayers = ConcurrentHashMap.newKeySet<MfPlayerId>()

    fun handle(event: PlayerInteractEntityEvent, failureKey: String) {
        if (event.isCancelled) return
        val player = event.player
        val actor = plugin.services.playerService.getPlayer(player)
        if (actor == null) {
            event.isCancelled = true
            registerMissingPlayer(player, failureKey)
            return
        }
        val target = event.rightClicked
        val entityLock = if (MfLockedEntity.isLockable(target)) protectLockedEntity(event, actor) else null
        if (entityLock == true) return
        val position = target.location
        val claims = plugin.services.claimService
        val claim = claims.getClaim(position.chunk)
        if (claim == null) {
            // Territory bypass has never exempted wilderness prevention on this path.
            if (plugin.config.getBoolean("wilderness.interaction.prevent", false)) {
                event.isCancelled = true
                if (plugin.config.getBoolean("wilderness.interaction.alert", true)) {
                    notify(player, target, "$RED${plugin.language["CannotInteractWithEntityInWilderness"]}")
                }
            }
            return
        }
        val faction = plugin.services.factionService.getFaction(claim.factionId)
        if (faction == null) {
            // An unresolved owner is still a claim, not a wilderness or override admission.
            event.isCancelled = true
            notify(player, target, "$RED${plugin.language["CannotInteractWithEntityWhileClaimOwnerUnavailable"]}")
            return
        }
        // A charter controls even entity inventories and villagers whose ordinary trade flag is
        // open. Otherwise the host could reach private storage via a chest vehicle or bypass the
        // embassy through the villager exemption.
        // Armour stands expose equipment through the later manipulate event, although Bukkit
        // does not model them as InventoryHolder. Their items need the same hard storage exclusion.
        val action = if (target is InventoryHolder || target is ArmorStand) ClaimAction.CONTAINER else ClaimAction.INTERACT
        when (plugin.services.embassyService.access(actor.id, claim, action)) {
            EmbassyAccessDecision.GRANT -> {
                val embassies = plugin.services.embassyService
                if (action == ClaimAction.CONTAINER &&
                    !(actor.isBypassEnabled && player.hasPermission("mf.bypass")) &&
                    embassies.isParcelProtectionActive(claim.worldId, claim.x, claim.z)
                ) {
                    val status = embassies.getAt(claim.worldId, claim.x, claim.z)?.status
                    if (status == MfEmbassyStatus.CLEARING || status == MfEmbassyStatus.CONQUEST_PASSAGE) {
                        val held = if (event.hand == EquipmentSlot.OFF_HAND) {
                            player.inventory.itemInOffHand
                        } else {
                            player.inventory.itemInMainHand
                        }
                        if (held != null && held.type != Material.AIR && held.amount > 0) {
                            event.isCancelled = true
                            notify(player, target, "${RED}Use an empty hand to withdraw from embassy storage during clearing.")
                        }
                    }
                }
                return
            }
            EmbassyAccessDecision.DENY -> {
                if (actor.isBypassEnabled && player.hasPermission("mf.bypass")) {
                    plugin.notifyTerritoryBypass(player, actor)
                } else {
                    event.isCancelled = true
                    notify(player, target, "$RED${plugin.language["CannotInteractWithEntityInFactionTerritory", faction.displayName]}")
                }
                return
            }
            EmbassyAccessDecision.NONE -> Unit
        }
        if (entityLock == false) return
        val villager = target.type == EntityType.VILLAGER
        if (villager && !faction.flags[plugin.flags.protectVillagerTrade]) return
        if (claims.isInteractionAllowed(actor.id, claim)) return
        if (actor.isBypassEnabled && player.hasPermission("mf.bypass")) {
            plugin.notifyTerritoryBypass(player, actor)
            return
        }
        // Storage and armour-stand equipment must reach MF's hard CONTAINER exclusion before a
        // provider can grant a generic INTERACT carve-out.
        if (claims.isOverridden(actor.id, target.world, position.blockX, position.blockY, position.blockZ, action)) return
        event.isCancelled = true
        val message = if (villager) {
            plugin.language["PlayerInteractEntityCannotTradeWithVillager", faction.displayName]
        } else {
            plugin.language["CannotInteractWithEntityInFactionTerritory", faction.displayName]
        }
        notify(player, target, "$RED$message")
    }

    /**
     * Applies entity locks (#1679) to a right-click on an armour stand or item frame. Returns whether
     * the event was cancelled, or null when no lock is involved and territory protection applies as
     * usual. As with block locks, a player with access is let through without the territory check.
     */
    private fun protectLockedEntity(event: PlayerInteractEntityEvent, mfPlayer: MfPlayer): Boolean? {
        val player = event.player
        val clickedEntity = event.rightClicked
        val status = plugin.services.interactionService.getInteractionStatus(mfPlayer.id)
        if (status != null && status in EntityLockInteraction.LOCK_MODES) {
            event.isCancelled = true
            // One click raises an "interact at" event and then a plain one; act on the first only.
            if (event is PlayerInteractAtEntityEvent) entityLockInteraction.handle(status, player, clickedEntity)
            return true
        }
        val lockedEntity = plugin.services.lockService.getLockedEntity(clickedEntity.uniqueId) ?: return null
        if (lockedEntity.hasAccess(mfPlayer.id)) return false
        if ((mfPlayer.isBypassEnabled && player.hasPermission("mf.bypass")) || EntityLockInteraction.hasLockBypassPermission(plugin, mfPlayer.id)) {
            notifyNamingOwner(player, clickedEntity, "LockProtectionBypassed", lockedEntity.playerId)
            return false
        }
        event.isCancelled = true
        notifyNamingOwner(player, clickedEntity, "EntityLocked", lockedEntity.playerId)
        return true
    }

    /** Like [notify], with the lock owner's name, which is looked up off the main thread as for blocks. */
    private fun notifyNamingOwner(player: Player, clickedEntity: Entity, key: String, ownerId: MfPlayerId) {
        plugin.server.scheduler.runTaskAsynchronously(
            plugin,
            Runnable {
                val ownerName = plugin.services.playerService.getPlayer(ownerId)?.toBukkit()?.name ?: plugin.language["UnknownPlayer"]
                notify(player, clickedEntity, "$RED${plugin.language[key, ownerName]}")
            }
        )
    }

    @EventHandler
    fun onPlayerQuit(event: PlayerQuitEvent) {
        forgetPlayer(event.player.uniqueId)
    }

    fun forgetPlayer(playerId: UUID) {
        notices.remove(playerId)
    }

    private fun notify(player: Player, target: Entity, message: String) {
        val now = nanoTime()
        var send = false
        notices.compute(player.uniqueId) { _, prior ->
            if (prior == null || prior.entity != target.uniqueId || prior.message != message || now - prior.sentAt >= 250_000_000L) {
                send = true
                Notice(target.uniqueId, message, now)
            } else {
                prior
            }
        }
        // Suppressed duplicate attempts do not slide the next allowed notification indefinitely.
        if (send) player.sendMessage(message)
    }

    private fun registerMissingPlayer(player: Player, failureKey: String) {
        val id = MfPlayerId.fromBukkitPlayer(player)
        if (!pendingPlayers.add(id)) return
        try {
            // Capture Bukkit identity/configuration before dispatch; the worker never reads Player.
            val snapshot = MfPlayer(plugin, player)
            val players = plugin.services.playerService
            plugin.server.scheduler.runTaskAsynchronously(
                plugin,
                Runnable {
                    try {
                        players.save(snapshot).onFailure {
                            plugin.logger.log(SEVERE, "Failed to save player: ${it.reason.message}", it.reason.cause)
                            plugin.server.scheduler.runTask(
                                plugin,
                                Runnable {
                                    if (player.isOnline) player.sendMessage("$RED${plugin.language[failureKey]}")
                                }
                            )
                            return@Runnable
                        }
                    } catch (failure: RuntimeException) {
                        plugin.logger.log(SEVERE, "Failed to register entity interaction player", failure)
                    } finally {
                        pendingPlayers.remove(id)
                    }
                }
            )
        } catch (failure: RuntimeException) {
            pendingPlayers.remove(id)
            plugin.logger.log(SEVERE, "Could not schedule entity interaction player registration", failure)
        }
    }
}

package com.dansplugins.factionsystem.command.faction.invoke

import com.dansplugins.factionsystem.MedievalFactions
import com.dansplugins.factionsystem.command.unquote
import com.dansplugins.factionsystem.exception.EventCancelledException
import com.dansplugins.factionsystem.faction.MfFaction
import com.dansplugins.factionsystem.player.MfPlayer
import com.dansplugins.factionsystem.relationship.MfFactionRelationshipType.ALLY
import com.dansplugins.factionsystem.relationship.MfFactionRelationshipType.AT_WAR
import com.dansplugins.factionsystem.relationship.MfFactionRelationshipType.LIEGE
import com.dansplugins.factionsystem.relationship.MfFactionRelationshipType.VASSAL
import dev.forkhandles.result4k.onFailure
import org.bukkit.ChatColor
import org.bukkit.ChatColor.RED
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import org.bukkit.entity.Player
import java.util.logging.Level

class MfFactionInvokeCommand(private val plugin: MedievalFactions) : CommandExecutor, TabCompleter {
    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<out String>): Boolean {
        if (!sender.hasPermission("mf.invoke")) {
            sender.sendMessage("$RED${plugin.language["CommandFactionInvokeNoPermission"]}")
            return true
        }
        val unquotedArgs = args.unquote()
        if (unquotedArgs.size < 2) {
            sender.sendMessage("$RED${plugin.language["CommandFactionInvokeUsage"]}")
            return true
        }
        if (sender !is Player) {
            sender.sendMessage("$RED${plugin.language["CommandFactionInvokeNotAPlayer"]}")
            return true
        }
        plugin.server.scheduler.runTaskAsynchronously(
            plugin,
            Runnable {
                val playerService = plugin.services.playerService
                val mfPlayer = playerService.getPlayer(sender)
                    ?: playerService.save(MfPlayer(plugin, sender)).onFailure {
                        sender.sendMessage("$RED${plugin.language["CommandFactionInvokeFailedToSavePlayer"]}")
                        plugin.logger.log(Level.SEVERE, "Failed to save player: ${it.reason.message}", it.reason.cause)
                        return@Runnable
                    }
                val factionService = plugin.services.factionService
                val faction = factionService.getFaction(mfPlayer.id)
                if (faction == null) {
                    sender.sendMessage("$RED${plugin.language["CommandFactionInvokerMustBeInAFaction"]}")
                    return@Runnable
                }
                val role = faction.getRole(mfPlayer.id)
                if (role == null || !role.hasPermission(faction, plugin.factionPermissions.invoke)) {
                    sender.sendMessage("$RED${plugin.language["CommandFactionInvokeNoFactionPermission"]}")
                    return@Runnable
                }
                val ally = factionService.getFaction(unquotedArgs[0])
                if (ally == null) {
                    sender.sendMessage("$RED${plugin.language["CommandFactionInvokeInvalidAlly", unquotedArgs[0]]}")
                    return@Runnable
                }
                if (ally.id.value == faction.id.value) {
                    sender.sendMessage("$RED${plugin.language["CommandFactionInvokeCannotInvokeSelf"]}")
                    return@Runnable
                }
                val factionRelationshipService = plugin.services.factionRelationshipService
                val existingAllyRelationships = factionRelationshipService.getRelationships(faction.id, ally.id)
                val reverseAllyRelationships = factionRelationshipService.getRelationships(ally.id, faction.id)
                val isAlly = existingAllyRelationships.any { it.type == ALLY } && reverseAllyRelationships.any { it.type == ALLY }
                val isVassal = existingAllyRelationships.any { it.type == VASSAL } && reverseAllyRelationships.any { it.type == LIEGE }
                if (!isAlly && !isVassal) {
                    sender.sendMessage("$RED${plugin.language["CommandFactionInvokeNotAllied", ally.displayName]}")
                    return@Runnable
                }
                if (ally.flags[plugin.flags.isNeutral]) {
                    sender.sendMessage("$RED${plugin.language["CommandFactionInvokeNeutralAlly"]}")
                    return@Runnable
                }
                val enemy = factionService.getFaction(unquotedArgs[1])
                if (enemy == null) {
                    sender.sendMessage("$RED${plugin.language["CommandFactionInvokeInvalidEnemy", unquotedArgs[1]]}")
                    return@Runnable
                }
                val existingEnemyRelationships = factionRelationshipService.getRelationships(faction.id, enemy.id)
                val reverseEnemyRelationships = factionRelationshipService.getRelationships(enemy.id, faction.id)
                if (existingEnemyRelationships.none { it.type == AT_WAR } && reverseEnemyRelationships.none { it.type == AT_WAR }) {
                    sender.sendMessage("$RED${plugin.language["CommandFactionInvokeNotAtWarWithEnemy"]}")
                    return@Runnable
                }
                val existingAllyEnemyRelationships = factionRelationshipService.getRelationships(ally.id, enemy.id)
                val existingEnemyAllyRelationships = factionRelationshipService.getRelationships(enemy.id, ally.id)
                if (existingAllyEnemyRelationships.any { it.type == AT_WAR } &&
                    existingEnemyAllyRelationships.any { it.type == AT_WAR }
                ) {
                    sender.sendMessage("$RED${plugin.language["CommandFactionInvokeAllyAlreadyAtWarWithEnemy"]}")
                    return@Runnable
                }
                val minutesLeft = plugin.truceService.getRemainingTruceMinutes(ally.id, enemy.id)
                if (minutesLeft != null) {
                    sender.sendMessage("$RED${plugin.language["CommandFactionInvokeAllyTruceActive", ally.name, enemy.name, minutesLeft.toString()]}")
                    return@Runnable
                }
                val isAllyAlliedToEnemy = existingAllyEnemyRelationships.any { it.type == ALLY } && existingEnemyAllyRelationships.any { it.type == ALLY }
                val isEnemyVassalOfAlly = existingAllyEnemyRelationships.any { it.type == VASSAL } && existingEnemyAllyRelationships.any { it.type == LIEGE }
                if (isAllyAlliedToEnemy || isEnemyVassalOfAlly) {
                    sender.sendMessage("$RED${plugin.language["CommandFactionInvokeAllyAlliedToEnemy"]}")
                    return@Runnable
                }
                factionRelationshipService.ensureWarPair(ally.id, enemy.id, faction.id)
                    .onFailure {
                        if (it.reason.cause is EventCancelledException) {
                            sender.sendMessage("${RED}This war was refused by the current realm rules. See your realm's war notices and /f causes.")
                            return@Runnable
                        }
                        sender.sendMessage("$RED${plugin.language["CommandFactionInvokeFailedToSaveRelationship"]}")
                        plugin.logger.log(Level.SEVERE, "Failed to save faction relationship: ${it.reason.message}", it.reason.cause)
                        return@Runnable
                    }
                sender.sendMessage("${ChatColor.GREEN}${plugin.language["CommandFactionInvokeSuccess", ally.displayName, enemy.displayName]}")
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        faction.sendMessage(
                            plugin.language["AllyInvokedNotificationTitle", ally.displayName, enemy.displayName],
                            plugin.language["AllyInvokedNotificationBody", ally.displayName, enemy.displayName]
                        )
                        ally.sendMessage(
                            plugin.language["InvokedByAllyNotificationTitle", faction.displayName, enemy.displayName],
                            plugin.language["InvokedByAllyNotificationBody", faction.displayName, enemy.displayName]
                        )
                        enemy.sendMessage(
                            plugin.language["EnemyInvokedAllyNotificationTitle", faction.displayName, ally.displayName],
                            plugin.language["EnemyInvokedAllyNotificationBody", faction.displayName, ally.displayName]
                        )
                        plugin.server.onlinePlayers.filter { onlinePlayer ->
                            (faction.members + ally.members + enemy.members).none { member -> member.playerId.toBukkitPlayer().uniqueId == onlinePlayer.uniqueId }
                        }.forEach { onlinePlayer -> onlinePlayer.sendMessage("$RED${plugin.language["FactionInvokedAlly", faction.displayName, ally.displayName, enemy.displayName]}") }
                    }
                )
            }
        )
        return true
    }

    override fun onTabComplete(
        sender: CommandSender,
        command: Command,
        label: String,
        args: Array<out String>
    ): List<String> {
        if (!sender.hasPermission("mf.invoke")) return emptyList()
        val factionService = plugin.services.factionService
        return when {
            args.isEmpty() -> factionService.factions.map(MfFaction::name)
            args.size == 1 ->
                factionService.factions
                    .filter { it.name.lowercase().startsWith(args[0].lowercase()) }
                    .map(MfFaction::name)
            args.size == 2 ->
                factionService.factions
                    .filter { it.name.lowercase().startsWith(args[1].lowercase()) }
                    .map(MfFaction::name)
            else -> emptyList()
        }
    }
}

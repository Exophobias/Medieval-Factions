package com.dansplugins.factionsystem.command.power.clearfixed

import com.dansplugins.factionsystem.MedievalFactions
import com.dansplugins.factionsystem.command.power.editPowerPlayer
import com.dansplugins.factionsystem.command.power.knownPowerPlayer
import com.dansplugins.factionsystem.command.power.powerPlayerSuggestions
import com.dansplugins.factionsystem.command.power.FixedPowerPolicy
import org.bukkit.ChatColor.RED
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols

/**
 * `/power clearfixed [player]` (#1682): removes a fixed power set with `/power setfixed`. The player
 * keeps the fixed amount as their current power, and from there it changes normally again.
 */
class MfPowerClearFixedCommand(private val plugin: MedievalFactions) : CommandExecutor, TabCompleter {

    private val decimalFormat = DecimalFormat("0.##", DecimalFormatSymbols.getInstance(plugin.language.locale))

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<out String>): Boolean {
        if (!sender.hasPermission("mf.power.fixed") && !sender.hasPermission("mf.force.power")) {
            sender.sendMessage("$RED${plugin.language["CommandPowerFixedNoPermission"]}")
            return true
        }
        if (args.size != 1) {
            sender.sendMessage("$RED${plugin.language["CommandPowerClearFixedUsage"]}")
            return true
        }
        val target = plugin.knownPowerPlayer(sender, args[0]) ?: return true
        plugin.editPowerPlayer(
            sender,
            target,
            fixedPolicy = FixedPowerPolicy.REQUIRE_FIXED,
            edit = { it.copy(powerAtLogout = it.power, fixedPower = null) },
            success = {
                plugin.language["CommandPowerClearFixedSuccess", target.name ?: plugin.language["UnknownPlayer"], decimalFormat.format(it.power)]
            }
        )
        return true
    }

    override fun onTabComplete(
        sender: CommandSender,
        command: Command,
        label: String,
        args: Array<out String>
    ) = when {
        !sender.hasPermission("mf.power.fixed") && !sender.hasPermission("mf.force.power") -> emptyList()
        else -> plugin.powerPlayerSuggestions(args)
    }
}

package com.dansplugins.factionsystem.relationship.rival

import com.dansplugins.factionsystem.MedievalFactions
import com.dansplugins.factionsystem.api.event.FactionRelationshipCreateAttemptEvent
import com.dansplugins.factionsystem.faction.MfFaction
import com.dansplugins.factionsystem.faction.MfFactionId
import com.dansplugins.factionsystem.faction.MfFactionService
import com.dansplugins.factionsystem.relationship.MfFactionRelationshipRepository
import com.dansplugins.factionsystem.relationship.MfFactionRelationshipService
import com.dansplugins.factionsystem.service.Services
import dev.forkhandles.result4k.Failure
import dev.forkhandles.result4k.Success
import org.bukkit.Server
import org.bukkit.event.Event
import org.bukkit.plugin.PluginManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.logging.Logger

class MfFactionRivalPolicyTest {
    @Test
    fun rivalryVetoPrecedesStorageAndBothEndpointsBlockAdoption() {
        val plugin = mock(MedievalFactions::class.java)
        val server = mock(Server::class.java)
        val manager = mock(PluginManager::class.java)
        val services = mock(Services::class.java)
        val factions = mock(MfFactionService::class.java)
        `when`(plugin.logger).thenReturn(Logger.getAnonymousLogger())
        `when`(plugin.server).thenReturn(server)
        `when`(server.pluginManager).thenReturn(manager)
        `when`(plugin.services).thenReturn(services)
        `when`(plugin.servicesOrNull).thenReturn(services)
        `when`(services.factionService).thenReturn(factions)
        val from = MfFactionId.generate()
        val to = MfFactionId.generate()
        `when`(factions.getFaction(from)).thenReturn(mock(MfFaction::class.java))
        `when`(factions.getFaction(to)).thenReturn(mock(MfFaction::class.java))
        val repository = mock(MfFactionRivalRepository::class.java)
        val relationshipRepository = mock(MfFactionRelationshipRepository::class.java)
        val relationships = MfFactionRelationshipService(plugin, relationshipRepository)
        `when`(services.factionRelationshipService).thenReturn(relationships)
        val rivals = MfFactionRivalService(plugin, repository)
        `when`(services.factionRivalService).thenReturn(rivals)
        val rival = MfFactionRival(from, to)
        `when`(repository.insert(rival)).thenReturn(rival)
        var veto = true
        doAnswer { call ->
            val event = call.getArgument<Event>(0) as FactionRelationshipCreateAttemptEvent
            assertEquals(FactionRelationshipCreateAttemptEvent.Type.RIVAL, event.relationshipType)
            assertEquals(from.value, event.faction.value)
            assertEquals(to.value, event.targetFaction.value)
            event.isCancelled = veto
            null
        }.`when`(manager).callEvent(any())

        assertTrue(rivals.add(rival) is Failure)
        verify(repository, never()).insert(rival)
        assertFalse(relationships.hasRelationships(from))
        veto = false
        assertTrue(rivals.add(rival) is Success)
        assertTrue(relationships.hasRelationships(from))
        assertTrue(relationships.hasRelationships(to))
        relationships.blockFactionDeletion(from)
        assertTrue(rivals.remove(from, to) is Failure)
        verify(repository, never()).delete(from, to)
        relationships.unblockFactionDeletion(from)
        assertTrue(rivals.remove(from, to) is Success)
        assertFalse(relationships.hasRelationships(from))
        assertFalse(relationships.hasRelationships(to))
    }
}

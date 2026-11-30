package com.dansplugins.factionsystem

import com.dansplugins.factionsystem.addon.MfAddonDetector
import com.dansplugins.factionsystem.addon.startupAddonsLine
import com.dansplugins.factionsystem.api.ApiResult
import com.dansplugins.factionsystem.api.MfApiServer
import com.dansplugins.factionsystem.approval.MfApprovalRequestService
import com.dansplugins.factionsystem.chat.JooqMfChatChannelMessageRepository
import com.dansplugins.factionsystem.chat.MfChatChannelMessageRepository
import com.dansplugins.factionsystem.chat.MfChatService
import com.dansplugins.factionsystem.claim.JooqMfClaimedChunkRepository
import com.dansplugins.factionsystem.claim.JooqMfEmbassyRepository
import com.dansplugins.factionsystem.claim.MfClaimService
import com.dansplugins.factionsystem.claim.MfClaimedChunkRepository
import com.dansplugins.factionsystem.claim.MfEmbassyRepository
import com.dansplugins.factionsystem.claim.MfEmbassyService
import com.dansplugins.factionsystem.claim.MfRegionClaimGuard
import com.dansplugins.factionsystem.claim.worldguard.MfWorldGuardClaimGuard
import com.dansplugins.factionsystem.command.accessors.MfAccessorsCommand
import com.dansplugins.factionsystem.command.duel.MfDuelCommand
import com.dansplugins.factionsystem.command.faction.MfFactionCommand
import com.dansplugins.factionsystem.command.gate.MfGateCommand
import com.dansplugins.factionsystem.command.lock.MfLockCommand
import com.dansplugins.factionsystem.command.power.MfPowerCommand
import com.dansplugins.factionsystem.command.unlock.MfUnlockCommand
import com.dansplugins.factionsystem.config.ConfigLifecycle
import com.dansplugins.factionsystem.db.MfJdbc
import com.dansplugins.factionsystem.dpc.MfDpcApiService
import com.dansplugins.factionsystem.duel.JooqMfDuelInviteRepository
import com.dansplugins.factionsystem.duel.JooqMfDuelRepository
import com.dansplugins.factionsystem.duel.MfDuelId
import com.dansplugins.factionsystem.duel.MfDuelInviteRepository
import com.dansplugins.factionsystem.duel.MfDuelRepository
import com.dansplugins.factionsystem.duel.MfDuelService
import com.dansplugins.factionsystem.faction.JooqMfFactionRepository
import com.dansplugins.factionsystem.faction.MfFactionRepository
import com.dansplugins.factionsystem.faction.MfFactionService
import com.dansplugins.factionsystem.faction.flag.MfFlags
import com.dansplugins.factionsystem.faction.permission.MfFactionPermissions
import com.dansplugins.factionsystem.gate.JooqMfGateCreationContextRepository
import com.dansplugins.factionsystem.gate.JooqMfGateRepository
import com.dansplugins.factionsystem.gate.MfGate
import com.dansplugins.factionsystem.gate.MfGateCreationContextRepository
import com.dansplugins.factionsystem.gate.MfGateRepository
import com.dansplugins.factionsystem.gate.MfGateService
import com.dansplugins.factionsystem.gate.MfGateStatus.CLOSING
import com.dansplugins.factionsystem.gate.MfGateStatus.OPENING
import com.dansplugins.factionsystem.integration.essentials.EssentialsSpawnRespawnCheck
import com.dansplugins.factionsystem.interaction.JooqMfInteractionStatusRepository
import com.dansplugins.factionsystem.interaction.MfInteractionService
import com.dansplugins.factionsystem.interaction.MfInteractionStatusRepository
import com.dansplugins.factionsystem.lang.Language
import com.dansplugins.factionsystem.law.JooqMfLawRepository
import com.dansplugins.factionsystem.law.MfLawRepository
import com.dansplugins.factionsystem.law.MfLawService
import com.dansplugins.factionsystem.listener.AdminFactionFireListener
import com.dansplugins.factionsystem.listener.AreaEffectCloudApplyListener
import com.dansplugins.factionsystem.listener.AsyncPlayerChatListener
import com.dansplugins.factionsystem.listener.AsyncPlayerPreLoginListener
import com.dansplugins.factionsystem.listener.BlockBreakListener
import com.dansplugins.factionsystem.listener.BlockBurnListener
import com.dansplugins.factionsystem.listener.BlockExplodeListener
import com.dansplugins.factionsystem.listener.BlockFertilizeListener
import com.dansplugins.factionsystem.listener.BlockIgniteListener
import com.dansplugins.factionsystem.listener.BlockPistonExtendListener
import com.dansplugins.factionsystem.listener.BlockPistonRetractListener
import com.dansplugins.factionsystem.listener.BlockPlaceListener
import com.dansplugins.factionsystem.listener.CreatureSpawnListener
import com.dansplugins.factionsystem.listener.EmbassyBoundaryListener
import com.dansplugins.factionsystem.listener.EmbassyWarListener
import com.dansplugins.factionsystem.listener.EntityDamageByEntityListener
import com.dansplugins.factionsystem.listener.EntityDamageListener
import com.dansplugins.factionsystem.listener.EntityExplodeListener
import com.dansplugins.factionsystem.listener.EntityInteractionProtection
import com.dansplugins.factionsystem.listener.EntityLockListener
import com.dansplugins.factionsystem.listener.EntityPlaceListener
import com.dansplugins.factionsystem.listener.GrowthBorderTrimmer
import com.dansplugins.factionsystem.listener.HangingPlaceListener
import com.dansplugins.factionsystem.listener.InventoryClickListener
import com.dansplugins.factionsystem.listener.InventoryMoveItemListener
import com.dansplugins.factionsystem.listener.LingeringPotionSplashListener
import com.dansplugins.factionsystem.listener.MobGriefingListener
import com.dansplugins.factionsystem.listener.PlayerBucketListener
import com.dansplugins.factionsystem.listener.PlayerDeathListener
import com.dansplugins.factionsystem.listener.PlayerInteractAtEntityListener
import com.dansplugins.factionsystem.listener.PlayerInteractEntityListener
import com.dansplugins.factionsystem.listener.PlayerInteractListener
import com.dansplugins.factionsystem.listener.PlayerJoinListener
import com.dansplugins.factionsystem.listener.PlayerMoveListener
import com.dansplugins.factionsystem.listener.PlayerQuitListener
import com.dansplugins.factionsystem.listener.PlayerRespawnListener
import com.dansplugins.factionsystem.listener.PlayerTeleportListener
import com.dansplugins.factionsystem.listener.PortalCreateListener
import com.dansplugins.factionsystem.listener.PotionSplashListener
import com.dansplugins.factionsystem.listener.StructureGrowListener
import com.dansplugins.factionsystem.listener.WorldActionProtection
import com.dansplugins.factionsystem.lockedarea.JooqMfLockedAreaRepository
import com.dansplugins.factionsystem.lockedarea.MfLockedAreaRepository
import com.dansplugins.factionsystem.lockedarea.MfLockedAreaService
import com.dansplugins.factionsystem.locks.JooqMfLockRepository
import com.dansplugins.factionsystem.locks.MfLockRepository
import com.dansplugins.factionsystem.locks.MfLockService
import com.dansplugins.factionsystem.locks.MfRpkLockService
import com.dansplugins.factionsystem.locks.MfRpkLockServiceSetup
import com.dansplugins.factionsystem.map.dynmap.DynmapService
import com.dansplugins.factionsystem.notification.MfNotificationService
import com.dansplugins.factionsystem.notification.TerritoryBypassWarnings
import com.dansplugins.factionsystem.notification.mailboxes.MailboxesNotificationService
import com.dansplugins.factionsystem.notification.noop.NoOpNotificationService
import com.dansplugins.factionsystem.notification.rpkit.RpkNotificationService
import com.dansplugins.factionsystem.placeholder.MedievalFactionsPlaceholderExpansion
import com.dansplugins.factionsystem.player.JooqMfPlayerRepository
import com.dansplugins.factionsystem.player.MfPlayer
import com.dansplugins.factionsystem.player.MfPlayerId
import com.dansplugins.factionsystem.player.MfPlayerRepository
import com.dansplugins.factionsystem.player.MfPlayerService
import com.dansplugins.factionsystem.player.MfPowerUpdateSettings
import com.dansplugins.factionsystem.potion.MfPotionService
import com.dansplugins.factionsystem.relationship.JooqMfFactionRelationshipRepository
import com.dansplugins.factionsystem.relationship.MfFactionRelationshipRepository
import com.dansplugins.factionsystem.relationship.MfFactionRelationshipService
import com.dansplugins.factionsystem.relationship.MfTruceService
import com.dansplugins.factionsystem.relationship.rival.JooqMfFactionRivalRepository
import com.dansplugins.factionsystem.relationship.rival.MfFactionRivalRepository
import com.dansplugins.factionsystem.relationship.rival.MfFactionRivalService
import com.dansplugins.factionsystem.safety.NomadAddonFence
import com.dansplugins.factionsystem.safety.NomadAddonFenceListener
import com.dansplugins.factionsystem.scoreboard.MfPowerScoreboard
import com.dansplugins.factionsystem.service.Services
import com.dansplugins.factionsystem.slimefun.MfSlimefunProtectionModule
import com.dansplugins.factionsystem.slimefun.MfSlimefunProtectionPolicy
import com.dansplugins.factionsystem.teleport.MfTeleportService
import com.dansplugins.factionsystem.trace.TraceClient
import com.dansplugins.factionsystem.update.MfUpdateNotifier
import com.dansplugins.factionsystem.warend.JooqWarEndOutboxRepository
import com.dansplugins.factionsystem.warend.WarEndOutboxRepository
import com.google.gson.Gson
import com.rpkit.core.service.Service
import com.zaxxer.hikari.HikariDataSource
import dev.forkhandles.result4k.onFailure
import net.md_5.bungee.api.ChatColor
import net.md_5.bungee.api.ChatColor.GREEN
import net.md_5.bungee.api.ChatMessageType.ACTION_BAR
import net.md_5.bungee.api.chat.TextComponent
import org.bstats.bukkit.Metrics
import org.bstats.charts.AdvancedPie
import org.bstats.charts.SimplePie
import org.bukkit.NamespacedKey
import org.bukkit.boss.KeyedBossBar
import org.bukkit.command.CommandExecutor
import org.bukkit.command.TabCompleter
import org.bukkit.configuration.file.FileConfiguration
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin
import org.flywaydb.core.Flyway
import org.jooq.DSLContext
import org.jooq.conf.Settings
import org.jooq.impl.DSL
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.logging.Level
import java.util.logging.Level.SEVERE
import javax.sql.DataSource
import kotlin.math.floor
import kotlin.math.roundToInt

class MedievalFactions : JavaPlugin() {
    private val territoryBypassWarnings by lazy { TerritoryBypassWarnings(this) }

    fun notifyTerritoryBypass(player: Player, mfPlayer: MfPlayer) {
        territoryBypassWarnings.notify(player, mfPlayer.isBypassWarningMuted)
    }

    fun resetTerritoryBypassWarning(playerId: UUID) {
        territoryBypassWarnings.reset(playerId)
    }

    fun forgetTerritoryBypassWarning(playerId: UUID) {
        territoryBypassWarnings.forget(playerId)
    }

    var disposableFixtureMutationFence: com.dansplugins.factionsystem.fixture.DisposableFixtureMutationFence? = null
        private set

    private var dataSource: DataSource? = null
    private var apiServer: MfApiServer? = null

    @Volatile
    private var activeConfigSnapshot: ConfigLifecycle.Snapshot? = null

    @Volatile
    private var lastConfigResult: ConfigLifecycle.Result? = null

    private lateinit var bundledConfigYaml: String

    private val nomadAddonFence by lazy { NomadAddonFence(dataFolder.toPath()) }
    private val patriamGovernanceGuard by lazy {
        com.dansplugins.factionsystem.safety.PatriamGovernanceGuard(
            com.dansplugins.factionsystem.safety.PatriamAddonFence(dataFolder.toPath()),
            { server.servicesManager.getRegistration(com.dansplugins.factionsystem.api.PatriamGovernanceAuthority::class.java) },
            logger
        )
    }
    private val nomadShutdownRequested = AtomicBoolean()

    lateinit var flags: MfFlags
    lateinit var factionPermissions: MfFactionPermissions
    lateinit var services: Services

    /**
     * [services] if it has been wired up yet, otherwise null.
     *
     * The services are constructed one at a time and only then collected into [services], so anything
     * a service does in its own constructor runs before that property exists - MfFactionService, for
     * one, reconciles every faction's neutrality flag from its init block, and that goes through
     * save. Code reachable from there must ask here instead of reading [services], which is lateinit
     * but not early enough.
     */
    val servicesOrNull: Services?
        get() = if (::services.isInitialized) services else null

    lateinit var truceService: MfTruceService
    private var powerScoreboard: MfPowerScoreboard? = null
    lateinit var language: Language

    /** Every consumer sees the one exact generation validated before startup. */
    override fun getConfig(): FileConfiguration =
        activeConfigSnapshot?.configuration() ?: super.getConfig()

    // A no-op until the config has been read, so a command arriving before
    // onEnable() finishes has something safe to report to.
    private var trace: TraceClient = TraceClient.disabled()

    private var welcomeFeature: AutoCloseable = AutoCloseable { }

    override fun onEnable() {
        server.pluginManager.registerEvents(
            com.dansplugins.factionsystem.safety.PatriamGovernanceGuardListener(patriamGovernanceGuard),
            this
        )
        // Arm before the addon can attempt enable: even its first config failure must fail closed.
        if (server.pluginManager.getPlugin("PatriamMFAddon") != null) armPatriamGovernanceGuard()
        if (!checkNomadAddon(requireEnabled = false)) return
        server.pluginManager.registerEvents(NomadAddonFenceListener(this), this)
        bundledConfigYaml = getResource("config.yml")?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }
            ?: run {
                logger.severe("The plugin jar does not contain config.yml; startup is blocked.")
                server.pluginManager.disablePlugin(this)
                return
            }
        val configFile = dataFolder.toPath().resolve("config.yml")
        if (ConfigLifecycle.isMf4Legacy(configFile)) {
            logger.severe("MF4 data conversion requires a separately requested migration; startup is blocked.")
            server.pluginManager.disablePlugin(this)
            return
        }

        if (!activatePreparedConfig(ConfigLifecycle.prepare(configFile, bundledConfigYaml))) return

        if (config.getBoolean("migrateMf4")) {
            logger.severe("MF4 data conversion requires a separately requested migration; startup is blocked.")
            server.pluginManager.disablePlugin(this)
            return
        }

        val storageType = config.getString("storage.type") ?: "database"
        if (storageType.equals("json", ignoreCase = true)) {
            val blocker = jsonStorageBlocker()
            if (blocker != null) {
                logger.severe(
                    "storage.type=json is unavailable while $blocker is installed: " +
                        "Patriam integrations require the database-backed durable war-end outbox and fixture service."
                )
                server.pluginManager.disablePlugin(this)
                return
            }
        }

        language = Language(this, config.getString("language") ?: "en-US")
        logger.info("Using storage type: $storageType")

        flags = MfFlags(this)
        factionPermissions = MfFactionPermissions(this)

        val gson = Gson()

        // Initialize repositories based on storage type
        val repositories = if (storageType.equals("json", ignoreCase = true)) {
            initializeJsonRepositories(gson)
        } else {
            initializeDatabaseRepositories(gson)
        }

        val mapService = if (server.pluginManager.getPlugin("dynmap") != null && config.getBoolean("dynmap.enableDynmapIntegration")) {
            DynmapService(this)
        } else {
            null
        }
        val warEndOutboxRepository: WarEndOutboxRepository = repositories.dslContext?.let(::JooqWarEndOutboxRepository)
            ?: object : WarEndOutboxRepository {
                override fun getUnacknowledged(consumerId: String): List<com.dansplugins.factionsystem.api.WarEndNotice> =
                    error("Durable war-end notices require database storage")

                override fun acknowledge(consumerId: String, noticeId: UUID): Boolean =
                    error("Durable war-end notices require database storage")
            }

        val playerService = MfPlayerService(this, repositories.playerRepository)
        val factionService = MfFactionService(this, repositories.factionRepository)
        val lawService = MfLawService(repositories.lawRepository)
        val factionRelationshipService = MfFactionRelationshipService(this, repositories.factionRelationshipRepository)
        val claimService = MfClaimService(this, repositories.claimedChunkRepository, setupRegionClaimGuard())
        val embassyService = MfEmbassyService(this, repositories.embassyRepository)
        val lockService = MfLockService(this, repositories.lockRepository)
        val interactionService = MfInteractionService(repositories.interactionStatusRepository)
        val notificationService = setupNotificationService()
        val gateService = MfGateService(this, repositories.gateRepository, repositories.gateCreationContextRepository)
        val chatService = MfChatService(this, repositories.chatMessageRepository)
        val duelService = MfDuelService(this, repositories.duelRepository, repositories.duelInviteRepository)
        val potionService = MfPotionService(this)
        val teleportService = MfTeleportService(this)
        val approvalRequestService = MfApprovalRequestService()
        val factionRivalService = MfFactionRivalService(this, repositories.factionRivalRepository)
        val lockedAreaService = MfLockedAreaService(this, repositories.lockedAreaRepository)

        services = Services(
            playerService,
            factionService,
            lawService,
            factionRelationshipService,
            claimService,
            embassyService,
            lockService,
            interactionService,
            notificationService,
            gateService,
            chatService,
            duelService,
            potionService,
            teleportService,
            mapService,
            approvalRequestService,
            warEndOutboxRepository,
            factionRivalService,
            lockedAreaService
        )
        truceService = MfTruceService({ config.getLong("factions.truceDurationMinutes") }, File(dataFolder, "truces.yml"))
        setupRpkLockService()

        repositories.dslContext?.let { dsl ->
            disposableFixtureMutationFence = com.dansplugins.factionsystem.fixture.DisposableFixtureMutationFence()
            server.servicesManager.register(
                com.dansplugins.factionsystem.api.DisposableFactionFixtureService::class.java,
                com.dansplugins.factionsystem.fixture.DefaultDisposableFactionFixtureService(this, dsl),
                this,
                org.bukkit.plugin.ServicePriority.Normal
            )
        }

        server.servicesManager.register(
            com.dansplugins.factionsystem.api.MedievalFactionsApi::class.java,
            com.dansplugins.factionsystem.api.impl.DefaultMedievalFactionsApi(this),
            this,
            org.bukkit.plugin.ServicePriority.Normal
        )

        server.servicesManager.register(
            com.dansplugins.factionsystem.api.NativeSiegeAuthority::class.java,
            com.dansplugins.factionsystem.siege.DefaultNativeSiegeAuthority(this),
            this,
            org.bukkit.plugin.ServicePriority.Normal
        )

        val metrics = Metrics(this, 8929)
        metrics.addCustomChart(
            SimplePie("language_used") {
                config.getString("language")
            }
        )
        metrics.addCustomChart(
            SimplePie("database_dialect") {
                config.getString("database.dialect")
            }
        )

        // The validated config generation contains the schema's explicit reporting choice.
        trace = TraceClient.builder(config.getString("usage-reporting.endpoint") ?: "https://trace.danielstephenson.dev", name)
            .key(config.getString("usage-reporting.key") ?: "")
            .enabled(config.getBoolean("usage-reporting.enabled", false))
            .build()
        trace.report("startup")
        // newer-release notice for operators: one async check; see update-check in config.yml
        MfUpdateNotifier(this).start()
        metrics.addCustomChart(
            SimplePie("average_claims") {
                factionService.factions
                    .map {
                        claimService.getClaimCount(it.id)
                    }
                    .average().roundToInt().toString()
            }
        )
        metrics.addCustomChart(
            SimplePie("total_claims") {
                factionService.factions.sumOf {
                    claimService.getClaimCount(it.id)
                }.toString()
            }
        )
        metrics.addCustomChart(
            SimplePie("initial_power") {
                config.getDouble("players.initialPower").toString()
            }
        )
        metrics.addCustomChart(
            SimplePie("max_power") {
                config.getDouble("players.maxPower").toString()
            }
        )
        metrics.addCustomChart(
            SimplePie("hours_to_reach_max_power") {
                config.getDouble("players.hoursToReachMaxPower").toString()
            }
        )
        metrics.addCustomChart(
            SimplePie("hours_to_reach_min_power") {
                config.getDouble("players.hoursToReachMinPower").toString()
            }
        )
        metrics.addCustomChart(
            SimplePie("limit_land") {
                config.getBoolean("factions.limitLand").toString()
            }
        )
        metrics.addCustomChart(
            SimplePie("allow_neutrality") {
                config.getBoolean("factions.allowNeutrality").toString()
            }
        )
        metrics.addCustomChart(
            SimplePie("dpc_api_opt_in") {
                config.getBoolean("dpc-api.enabled").toString()
            }
        )
        metrics.addCustomChart(
            SimplePie("dpc_api_login_reminder") {
                config.getBoolean("dpc-api.login-reminder").toString()
            }
        )
        metrics.addCustomChart(
            SimplePie("dpc_api_share_server_ip") {
                config.getBoolean("dpc-api.share-server-ip").toString()
            }
        )
        metrics.addCustomChart(
            SimplePie("dpc_api_discord_link_set") {
                (config.getString("dpc-api.discord-link")?.isNotEmpty() == true).toString()
            }
        )
        val addonDetector = MfAddonDetector.forPluginManager(server.pluginManager)
        metrics.addCustomChart(
            AdvancedPie("installed_addons") {
                addonDetector.installedAddonsChartData()
            }
        )
        // Runs on the first tick, after every plugin is enabled, so add-ons that load after MF
        // are seen. One-argument getter so the jar default applies if the key is missing.
        server.scheduler.runTask(
            this,
            Runnable {
                if (config.getBoolean("addons.suggestions")) {
                    logger.info(startupAddonsLine(addonDetector.detect(), language))
                }
            }
        )

        if (server.pluginManager.getPlugin("PlaceholderAPI") != null) {
            MedievalFactionsPlaceholderExpansion(this).register()
        }

        setupSlimefunProtection()
        warnIfEssentialsSpawnOverridesFactionHome()

        if (config.getBoolean("dynmap.onlyRenderTerritoriesUponStartup")) {
            logger.info(language["DynmapOnlyRenderTerritoriesUponStartupEnabled"])
        }

        if (mapService != null) {
            factionService.factions.forEach { faction ->
                mapService.scheduleUpdateClaims(faction)
            }
        }

        // Shared between the two entity interaction listeners so that a right-click raising both events
        // only produces a single message.
        val entityInteractionProtection = EntityInteractionProtection(this)
        val playerMoveListener = PlayerMoveListener(this)
        val worldActionProtection = WorldActionProtection(this)
        val growthBorderTrimmer = GrowthBorderTrimmer(this)

        listOf(
            com.dansplugins.factionsystem.api.impl.ApiFactionLifecycleListener(this),
            com.dansplugins.factionsystem.api.impl.ApiRelationshipListener(this),
            AreaEffectCloudApplyListener(this),
            AsyncPlayerChatListener(this),
            AsyncPlayerPreLoginListener(this),
            BlockBreakListener(this),
            BlockBurnListener(this),
            AdminFactionFireListener(this),
            BlockExplodeListener(this),
            BlockFertilizeListener(worldActionProtection, growthBorderTrimmer),
            BlockIgniteListener(worldActionProtection),
            BlockPistonExtendListener(this),
            BlockPistonRetractListener(this),
            BlockPlaceListener(this),
            CreatureSpawnListener(this),
            EntityDamageByEntityListener(this),
            EntityDamageListener(this),
            EmbassyBoundaryListener(this),
            EmbassyWarListener(this),
            EntityExplodeListener(this),
            MobGriefingListener(this),
            EntityLockListener(this),
            EntityPlaceListener(worldActionProtection),
            HangingPlaceListener(worldActionProtection),
            InventoryClickListener(this),
            InventoryMoveItemListener(this),
            LingeringPotionSplashListener(this),
            PlayerBucketListener(this),
            PlayerDeathListener(this),
            entityInteractionProtection,
            PlayerInteractAtEntityListener(this, entityInteractionProtection),
            PlayerInteractEntityListener(this, entityInteractionProtection),
            PlayerInteractListener(this),
            PlayerJoinListener(this),
            playerMoveListener,
            PlayerQuitListener(this, entityInteractionProtection),
            PlayerRespawnListener(this),
            PlayerTeleportListener(this),
            PortalCreateListener(this),
            PotionSplashListener(this),
            StructureGrowListener(growthBorderTrimmer)
        ).forEach { server.pluginManager.registerEvents(it, this) }

        try {
            playerMoveListener.registerStorageMountMovement()
        } catch (failure: IllegalStateException) {
            embassyService.blockNewAgreements("Embassies require Paper's storage-mount movement protection")
            logger.log(
                java.util.logging.Level.SEVERE,
                "Embassy offers and acceptance are unavailable: ${failure.message}",
                failure
            )
        }

        // Remove occupants who lose guest membership or remain inside when a war ends.
        server.scheduler.runTaskTimer(
            this,
            Runnable {
            playerMoveListener.sweepEmbassyOccupants()
        },
            20L,
            20L
        )

        registerCommand("faction", MfFactionCommand(this))
        server.scheduler.runTaskTimerAsynchronously(
            this,
            Runnable {
            val result = embassyService.sweep()
            if (result is dev.forkhandles.result4k.Failure) {
                logger.warning("Embassy expiry sweep failed: ${result.reason.message}")
            }
        },
            20L * 60L,
            20L * 60L * 20L
        )
        registerCommand("lock", MfLockCommand(this))
        registerCommand("unlock", MfUnlockCommand(this))
        registerCommand("accessors", MfAccessorsCommand(this))
        registerCommand("power", MfPowerCommand(this))
        registerCommand("gate", MfGateCommand(this))
        registerCommand("duel", MfDuelCommand(this))

        val powerUpdateIntervalMinutes = MfPowerUpdateSettings.intervalMinutes(config)
        server.scheduler.scheduleSyncRepeatingTask(this, {
            val onlinePlayers = server.onlinePlayers
            val onlineMfPlayerIds = onlinePlayers.map(MfPlayerId.Companion::fromBukkitPlayer)
            val disbandZeroPowerFactions = config.getBoolean("factions.zeroPowerFactionsGetDisbanded")
            val initialPower = config.getDouble("players.initialPower")
            server.scheduler.runTaskAsynchronously(
                this,
                Runnable {
                    onPowerCycle(
                        onlineMfPlayerIds,
                        initialPower,
                        onlinePlayers,
                        disbandZeroPowerFactions
                    )
                }
            )
        }, (powerUpdateIntervalMinutes - (LocalTime.now().minute % powerUpdateIntervalMinutes)) * 60 * 20L, powerUpdateIntervalMinutes * 60 * 20L)
        server.scheduler.scheduleSyncRepeatingTask(this, {
            val gates = gateService.gates.filter { gateService.disruptionMetadata(it.id) == null }
            gates.filter(MfGate::shouldOpen).forEach(MfGate::open)
            gates.filter(MfGate::shouldClose).forEach(MfGate::close)
        }, 20L, 20L)

        server.scheduler.scheduleSyncRepeatingTask(this, {
            gateService.getGatesByStatus(CLOSING).forEach(MfGate::continueClosing)
        }, 20L, 5L)
        server.scheduler.scheduleSyncRepeatingTask(this, {
            gateService.getGatesByStatus(OPENING).forEach(MfGate::continueOpening)
        }, 20L, 20L)

        val bossBars = mutableListOf<KeyedBossBar>()
        server.bossBars.forEach { bossBar ->
            if (bossBar.key.namespace.equals(name, ignoreCase = true)) {
                if (bossBar.key.key.startsWith("duel_")) {
                    val duelId = MfDuelId(bossBar.key.key.replaceFirst("duel_", ""))
                    val duel = duelService.getDuel(duelId)
                    if (duel == null) {
                        bossBars.add(bossBar)
                    }
                }
            }
        }
        bossBars.forEach { bossBar ->
            bossBar.removeAll()
            server.removeBossBar(bossBar.key)
        }

        server.scheduler.scheduleSyncRepeatingTask(this, {
            duelService.duels.forEach { duel ->
                if (Instant.now().isBefore(duel.endTime)) {
                    val bar = server.getBossBar(NamespacedKey(this, "duel_${duel.id.value}"))
                    bar?.progress = Duration.between(Instant.now(), duel.endTime).toMillis()
                        .toDouble() / Duration.parse(config.getString("duels.duration")).toMillis().toDouble()
                } else {
                    server.getBossBar(NamespacedKey(this, "duel_${duel.id.value}"))?.removeAll()
                    server.removeBossBar(NamespacedKey(this, "duel_${duel.id.value}"))
                    val notificationDistance = config.getInt("duels.notificationDistance")
                    val notificationDistanceSquared = notificationDistance * notificationDistance
                    val challengerBukkitPlayer = duel.challengerId.toBukkitPlayer().player
                    val nearbyPlayers = mutableSetOf<Player>()
                    if (challengerBukkitPlayer != null) {
                        challengerBukkitPlayer.activePotionEffects.clear()
                        challengerBukkitPlayer.fireTicks = 0
                        challengerBukkitPlayer.health = duel.challengerHealth
                        duel.challengerLocation?.toBukkitLocation()?.let(challengerBukkitPlayer::teleport)
                        nearbyPlayers += challengerBukkitPlayer.world.players
                            .filter { it.location.distanceSquared(challengerBukkitPlayer.location) <= notificationDistanceSquared }
                    }
                    val challengedBukkitPlayer = duel.challengedId.toBukkitPlayer().player
                    if (challengedBukkitPlayer != null) {
                        challengedBukkitPlayer.activePotionEffects.clear()
                        challengedBukkitPlayer.fireTicks = 0
                        challengedBukkitPlayer.health = duel.challengedHealth
                        duel.challengedLocation?.toBukkitLocation()?.let(challengedBukkitPlayer::teleport)
                        nearbyPlayers += challengedBukkitPlayer.world.players
                            .filter { it.location.distanceSquared(challengedBukkitPlayer.location) <= notificationDistanceSquared }
                    }
                    nearbyPlayers.forEach { notifiedPlayer ->
                        notifiedPlayer.sendMessage(
                            language[
                                "DuelTie",
                                duel.challengerId.toBukkitPlayer().name ?: language["UnknownPlayer"],
                                duel.challengedId.toBukkitPlayer().name ?: language["UnknownPlayer"]
                            ]
                        )
                    }
                    server.scheduler.runTaskAsynchronously(
                        this,
                        Runnable {
                            duelService.delete(duel.id).onFailure {
                                logger.log(SEVERE, "Failed to delete duel: ${it.reason.message}", it.reason.cause)
                                return@Runnable
                            }
                        }
                    )
                }
            }
        }, 20L, 20L)

        if (config.getBoolean("factions.actionBarTerritoryIndicator")) {
            server.scheduler.scheduleSyncRepeatingTask(this, {
                server.onlinePlayers.forEach { player ->
                    val chunk = player.location.chunk
                    val claim = claimService.getClaim(chunk)
                    val faction = claim?.let { factionService.getFaction(it.factionId) }
                    if (faction == null) {
                        player.spigot().sendMessage(
                            ACTION_BAR,
                            *TextComponent.fromLegacyText(
                                "${ChatColor.of(config.getString("wilderness.color"))}${language["Wilderness"]}"
                            )
                        )
                    } else {
                        player.spigot().sendMessage(
                            ACTION_BAR,
                            *TextComponent.fromLegacyText("${ChatColor.of(faction.flags[flags.color])}${faction.displayName}")
                        )
                    }
                }
            }, 5L, 20L)
        }

        powerScoreboard = MfPowerScoreboard(this).also { it.start() }

        val dpcApiService = MfDpcApiService(this)
        val syncIntervalMinutes = config.getInt("dpc-api.sync-interval-minutes", 10).coerceAtLeast(1)
        val syncIntervalTicks = syncIntervalMinutes.toLong() * 20L * 60L
        // Run on the main thread so the snapshot-collection phase can safely touch
        // Bukkit-managed faction state. The HTTP send inside syncFactions() is
        // dispatched via HttpClient.sendAsync and does not block the main thread.
        server.scheduler.runTaskTimer(
            this,
            Runnable { dpcApiService.syncFactions() },
            syncIntervalTicks,
            syncIntervalTicks
        )

        apiServer = MfApiServer(this).also { it.start() }

        // Publish only after every startup phase succeeded; a half-enabled plugin is unavailable.
        server.servicesManager.register(
            com.dansplugins.factionsystem.api.WildernessReservationApi::class.java,
            claimService.wildernessReservations,
            this,
            org.bukkit.plugin.ServicePriority.Normal
        )
        welcomeFeature = com.dansplugins.factionsystem.welcome.WelcomeFeatureIntegration.start(this)
    }

    /**
     * Publishes a small plugin-owned edit only if the physical file is still the active generation.
     * A refused write leaves both runtime configuration and the operator's newer bytes untouched.
     */
    @Synchronized
    internal fun updateOperatorConfig(updates: Map<String, Any?>): Boolean {
        val active = activeConfigSnapshot ?: return false
        val result = ConfigLifecycle.update(
            dataFolder.toPath().resolve("config.yml"),
            bundledConfigYaml,
            active,
            updates
        )
        lastConfigResult = result
        if (!result.compatible()) {
            logger.severe(
                "Config update blocked: ${result.detail()}. " +
                    "Runtime remains on last-known-good schema v${ConfigLifecycle.CURRENT_VERSION}."
            )
            return false
        }
        activeConfigSnapshot = result.snapshot()
        return true
    }

    internal fun configSchemaStatus(): String {
        val result = lastConfigResult
            ?: return "supported v${ConfigLifecycle.CURRENT_VERSION}, source unknown, installed unknown, active none, state unavailable"
        val source = if (result.sourceVersion() < 0) "unknown" else "v${result.sourceVersion()}"
        val installed = if (result.compatible()) "v${result.installedVersion()}" else "unknown"
        val active = if (activeConfigSnapshot == null) "none" else "v${ConfigLifecycle.CURRENT_VERSION}"
        return "supported v${ConfigLifecycle.CURRENT_VERSION}, source $source, installed $installed, " +
            "active $active, state ${result.state()}"
    }

    internal fun configLifecycleResult(): ConfigLifecycle.Result? = lastConfigResult

    /** Called by the separate addon before its first adopted faction is committed. */
    internal fun armNomadPersistenceGuard(): ApiResult {
        if (!isEnabled) return ApiResult.failure("MedievalFactions is not enabled")
        return try {
            nomadAddonFence.arm()
            ApiResult.success()
        } catch (failure: IOException) {
            ApiResult.failure("Could not durably arm the Nomad addon guard: ${failure.message}")
        }
    }

    internal fun armPatriamGovernanceGuard(): ApiResult = patriamGovernanceGuard.arm()

    internal fun requirePatriamAuthority() { patriamGovernanceGuard.requireAuthority() }

    internal fun requirePatriamRuler(playerId: java.util.UUID) {
        patriamGovernanceGuard.requireRuler(playerId)
    }

    internal fun patriamCommandRefusal(actor: java.util.UUID, verb: String): String? =
        patriamGovernanceGuard.commandRefusal(actor, verb)

    fun verifyNomadAddonAfterEnable() {
        checkNomadAddon(requireEnabled = true)
    }

    fun onNomadAddonDisabled() {
        if (nomadAddonFence.markerPresent()) {
            shutdownForNomad("PatriamNomads disabled while its durable guard is armed")
        }
    }

    private fun checkNomadAddon(requireEnabled: Boolean): Boolean {
        val addon = server.pluginManager.getPlugin("PatriamNomads")
        val issue = try {
            nomadAddonFence.startupIssue(
                addon != null,
                if (requireEnabled) addon?.isEnabled ?: false else null
            )
        } catch (failure: IOException) {
            shutdownForNomad("Nomad addon marker cannot be validated: ${failure.message}")
            return false
        }
        if (issue != null) {
            shutdownForNomad("$issue while its durable guard is armed")
            return false
        }
        return true
    }

    private fun shutdownForNomad(reason: String) {
        if (!serverStopping() && nomadShutdownRequested.compareAndSet(false, true)) {
            logger.severe("$reason; stopping server to preserve Nomad faction protections")
            server.shutdown()
        }
    }

    // MF's compatibility API omits Paper's isStopping method, but the live Paper runtime has it.
    // Resolve it here so a normal server stop does not request a second shutdown from onDisable.
    private fun serverStopping(): Boolean = try {
        server.javaClass.getMethod("isStopping").invoke(server) == true
    } catch (_: ReflectiveOperationException) {
        false
    }

    /** JSON omits Patriam's durable war-end outbox and disposable fixture service. */
    internal fun jsonStorageBlocker(): String? =
        listOf("PatriamMFAddon", "PatriamTesting").firstOrNull { server.pluginManager.getPlugin(it) != null }

    private fun activatePreparedConfig(result: ConfigLifecycle.Result): Boolean {
        lastConfigResult = result
        val source = if (result.sourceVersion() < 0) "unknown" else "v${result.sourceVersion()}"
        val installed = when {
            result.compatible() -> "v${result.installedVersion()}"
            result.sourceVersion() >= 0 -> "v${result.sourceVersion()}"
            else -> "unavailable"
        }
        val summary =
            "Medieval-Factions plugin ${description.version}, config supported v${ConfigLifecycle.CURRENT_VERSION}, " +
                "source $source, installed $installed, state ${result.state()}."
        if (!result.compatible()) {
            logger.severe("$summary Startup blocked: ${result.detail()}.")
            server.pluginManager.disablePlugin(this)
            return false
        }
        activeConfigSnapshot = result.snapshot()
        logger.info("$summary ${result.detail()}.")
        return true
    }

    private data class Repositories(
        val dslContext: DSLContext?,
        val playerRepository: MfPlayerRepository,
        val factionRepository: MfFactionRepository,
        val lawRepository: MfLawRepository,
        val factionRelationshipRepository: MfFactionRelationshipRepository,
        val claimedChunkRepository: MfClaimedChunkRepository,
        val embassyRepository: MfEmbassyRepository,
        val lockRepository: MfLockRepository,
        val interactionStatusRepository: MfInteractionStatusRepository,
        val gateRepository: MfGateRepository,
        val gateCreationContextRepository: MfGateCreationContextRepository,
        val chatMessageRepository: MfChatChannelMessageRepository,
        val duelRepository: MfDuelRepository,
        val duelInviteRepository: MfDuelInviteRepository,
        val factionRivalRepository: MfFactionRivalRepository,
        val lockedAreaRepository: MfLockedAreaRepository
    )

    private fun initializeDatabaseRepositories(gson: Gson): Repositories {
        dataSource = MfJdbc.openDataSource(
            config.getString("database.url") ?: "",
            config.getString("database.username"),
            config.getString("database.password"),
            logger,
            MfJdbc.loadHikariProperties(dataFolder, logger)
        )
        val oldClassLoader = Thread.currentThread().contextClassLoader
        Thread.currentThread().contextClassLoader = classLoader
        val flyway = Flyway.configure()
            .dataSource(dataSource!!)
            .locations("classpath:com/dansplugins/factionsystem/db/migration")
            .table("mf_schema_history")
            .baselineOnMigrate(true)
            .baselineVersion("0")
            .validateOnMigrate(false)
            .load()
        flyway.migrate()
        Thread.currentThread().contextClassLoader = oldClassLoader

        System.setProperty("org.jooq.no-logo", "true")
        System.setProperty("org.jooq.no-tips", "true")

        val dialect = MfJdbc.parseDialect(config.getString("database.dialect"))
        val jooqSettings = Settings().withRenderSchema(false)
        val dsl = DSL.using(
            dataSource,
            dialect,
            jooqSettings
        )

        return Repositories(
            dslContext = dsl,
            playerRepository = JooqMfPlayerRepository(this, dsl),
            factionRepository = JooqMfFactionRepository(this, dsl, gson),
            lawRepository = JooqMfLawRepository(dsl),
            factionRelationshipRepository = JooqMfFactionRelationshipRepository(dsl),
            claimedChunkRepository = JooqMfClaimedChunkRepository(dsl),
            embassyRepository = JooqMfEmbassyRepository(dsl),
            lockRepository = JooqMfLockRepository(dsl),
            interactionStatusRepository = JooqMfInteractionStatusRepository(dsl),
            gateRepository = JooqMfGateRepository(this, dsl),
            gateCreationContextRepository = JooqMfGateCreationContextRepository(dsl),
            chatMessageRepository = JooqMfChatChannelMessageRepository(dsl),
            duelRepository = JooqMfDuelRepository(dsl),
            duelInviteRepository = JooqMfDuelInviteRepository(dsl),
            factionRivalRepository = JooqMfFactionRivalRepository(dsl),
            lockedAreaRepository = JooqMfLockedAreaRepository(dsl)
        )
    }

    private fun initializeJsonRepositories(gson: Gson): Repositories {
        val storagePath = config.getString("storage.json.path") ?: "./medieval_factions_data"
        val storageManager = com.dansplugins.factionsystem.storage.json.JsonStorageManager(this, storagePath)

        logger.info("JSON storage path: $storagePath")

        return Repositories(
            dslContext = null,
            playerRepository = com.dansplugins.factionsystem.storage.json.JsonMfPlayerRepository(this, storageManager),
            factionRepository = com.dansplugins.factionsystem.storage.json.JsonMfFactionRepository(this, storageManager, gson),
            lawRepository = com.dansplugins.factionsystem.storage.json.JsonMfLawRepository(this, storageManager),
            factionRelationshipRepository = com.dansplugins.factionsystem.storage.json.JsonMfFactionRelationshipRepository(this, storageManager),
            claimedChunkRepository = com.dansplugins.factionsystem.storage.json.JsonMfClaimedChunkRepository(this, storageManager),
            embassyRepository = com.dansplugins.factionsystem.storage.json.JsonMfEmbassyRepository(storageManager),
            lockRepository = com.dansplugins.factionsystem.storage.json.JsonMfLockRepository(this, storageManager),
            interactionStatusRepository = com.dansplugins.factionsystem.storage.json.JsonMfInteractionStatusRepository(this, storageManager),
            gateRepository = com.dansplugins.factionsystem.storage.json.JsonMfGateRepository(this, storageManager),
            gateCreationContextRepository = com.dansplugins.factionsystem.storage.json.JsonMfGateCreationContextRepository(this, storageManager),
            chatMessageRepository = com.dansplugins.factionsystem.storage.json.JsonMfChatChannelMessageRepository(this, storageManager),
            duelRepository = com.dansplugins.factionsystem.storage.json.JsonMfDuelRepository(this, storageManager),
            duelInviteRepository = com.dansplugins.factionsystem.storage.json.JsonMfDuelInviteRepository(this, storageManager),
            factionRivalRepository = com.dansplugins.factionsystem.storage.json.JsonMfFactionRivalRepository(this, storageManager),
            lockedAreaRepository = com.dansplugins.factionsystem.storage.json.JsonMfLockedAreaRepository(storageManager)
        )
    }

    internal fun onPowerCycle(
        onlineMfPlayerIds: List<MfPlayerId>,
        initialPower: Double,
        onlinePlayers: Collection<Player>,
        disbandZeroPowerFactions: Boolean
    ) {
        val playerService = services.playerService
        val factionService = services.factionService

        val originalOnlinePlayerPower =
            onlineMfPlayerIds.associateWith { playerService.getPlayer(it)?.power ?: initialPower }
        playerService.updatePlayerPower(onlineMfPlayerIds).onFailure {
            logger.log(SEVERE, "Failed to update player power: ${it.reason.message}", it.reason.cause)
            return
        }
        val newOnlinePlayerPower =
            onlineMfPlayerIds.associateWith { playerService.getPlayer(it)?.power ?: initialPower }
        server.scheduler.runTask(
            this,
            Runnable {
                onlinePlayers.forEach { onlinePlayer ->
                    val playerId = MfPlayerId.fromBukkitPlayer(onlinePlayer)
                    val newPower = newOnlinePlayerPower[playerId] ?: initialPower
                    val originalPower = originalOnlinePlayerPower[playerId] ?: initialPower
                    val powerIncrease = floor(newPower).roundToInt() - floor(originalPower).roundToInt()
                    if (powerIncrease > 0) {
                        onlinePlayer.sendMessage("$GREEN${language["PowerIncreased", powerIncrease.toString()]}")
                    }
                }
            }
        )
        if (disbandZeroPowerFactions) {
            factionService.factions.forEach { faction ->
                if (faction.power <= 0.0) {
                    faction.sendMessage(
                        language["FactionDisbandedZeroPowerNotificationTitle"],
                        language["FactionDisbandedZeroPowerNotificationBody"]
                    )
                    factionService.delete(faction.id).onFailure {
                        logger.log(SEVERE, "Failed to delete faction: ${it.reason.message}", it.reason.cause)
                        return
                    }
                }
            }
        }
    }

    // WorldGuard is a soft dependency: its classes are only loaded when the plugin is enabled (#1630)
    private fun setupRegionClaimGuard(): MfRegionClaimGuard? {
        if (server.pluginManager.getPlugin("WorldGuard")?.isEnabled == true) {
            return MfWorldGuardClaimGuard(this)
        }
        if (config.getBoolean("worldGuard.blockClaimsInRegions")) {
            logger.warning("worldGuard.blockClaimsInRegions is enabled, but WorldGuard is not installed, so claims are not checked against regions.")
        }
        return null
    }

    private fun setupNotificationService(): MfNotificationService = when {
        server.pluginManager.getPlugin("Mailboxes") != null -> MailboxesNotificationService(this)
        server.pluginManager.getPlugin("rpk-notification-lib-bukkit") != null -> RpkNotificationService(this)
        else -> NoOpNotificationService()
    }

    override fun onDisable() {
        com.dansplugins.factionsystem.welcome.WelcomeFeatureIntegration.close(this, welcomeFeature)
        powerScoreboard?.stop()
        apiServer?.stop()
        apiServer = null
        servicesOrNull?.claimService?.wildernessReservations?.close()
        trace.close()

        // Close database connection if it was initialized
        dataSource?.let { ds ->
            if (ds is HikariDataSource) {
                logger.info("Closing database connection...")
                ds.close()
                logger.info("Database connection closed")
            }
        }
        if (nomadAddonFence.markerPresent()) {
            shutdownForNomad("MedievalFactions disabled while the Nomad addon guard is armed")
        }
    }

    // Every top-level command goes through here so that one usage event is reported
    // per use by a player. The event carries the command's declared name (so "/mf"
    // and "/f" both report as "faction"), never the sender or the arguments. Commands
    // run by the console, command blocks or other plugins are not reported: one
    // server's plugin dispatching /power every two ticks once sent ~500k events.
    // Tab completion is wired to the executor explicitly because wrapping it hides
    // the fact that it is also a TabCompleter from PluginCommand's fallback.
    private fun <T> registerCommand(name: String, executor: T) where T : CommandExecutor, T : TabCompleter {
        val command = getCommand(name) ?: return
        command.setExecutor { sender, cmd, label, args ->
            if (sender is Player) {
                trace.report("command", null, mapOf("name" to cmd.name))
            }
            executor.onCommand(sender, cmd, label, args)
        }
        command.tabCompleter = executor
    }

    // EssentialsX Spawn sets the respawn location after Medieval Factions unless its listener priority is
    // none or lowest. The file is read directly, so the check works even when EssentialsX enables later.
    private fun warnIfEssentialsSpawnOverridesFactionHome() {
        if (!config.getBoolean("factions.respawnAtFactionHome")) return
        if (server.pluginManager.getPlugin("EssentialsSpawn") == null) return
        val essentialsFolder = server.pluginManager.getPlugin("Essentials")?.dataFolder ?: File(dataFolder.parentFile, "Essentials")
        val priority = EssentialsSpawnRespawnCheck.readPriority(File(essentialsFolder, "config.yml"))
        if (EssentialsSpawnRespawnCheck.overridesFactionHome(priority)) {
            logger.warning(EssentialsSpawnRespawnCheck.warning(priority))
        }
    }

    // Slimefun is a soft dependency: its classes are only loaded when it is enabled and the option is on (#1750)
    private fun setupSlimefunProtection() {
        if (!config.getBoolean("slimefun.protection.enabled")) return
        if (server.pluginManager.getPlugin("Slimefun")?.isEnabled != true) {
            logger.warning("slimefun.protection.enabled is on, but Slimefun is not installed, so no Slimefun protection module was registered.")
            return
        }
        try {
            MfSlimefunProtectionModule.register(this, server.pluginManager, MfSlimefunProtectionPolicy(this))
            logger.info("Registered the Medieval Factions protection module with Slimefun.")
        } catch (e: LinkageError) {
            logger.log(Level.WARNING, "This Slimefun version's protection API is not supported, so Slimefun blocks are not protected by Medieval Factions.", e)
        }
    }

    private fun setupRpkLockService() {
        if (server.pluginManager.getPlugin("rpk-lock-lib-bukkit") != null) {
            MfRpkLockServiceSetup.setUp(
                Service::class.java,
                MedievalFactions::class.java,
                onIncompatible = { error ->
                    logger.warning(language["RpkLockServiceIncompatible"] + (error?.let { " ($it)" } ?: ""))
                }
            ) {
                MfRpkLockService(this)
            }
        }
    }
}

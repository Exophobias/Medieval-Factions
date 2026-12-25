> December 25, 2026. Alliance and peace tests use the displayed faction name. The
> peace command exercises the real directional relationship service through a recording
> repository, including a failed write, notices and truce timing. No rules changed.
>
> Patriam integration through upstream `ee3b3fcd` (source `11.5.1`). The retained
> `5.9.0-patriam.1-SNAPSHOT` Maven/API coordinate is a compatibility identity, not the upstream
> source release. Shipping plugin is `5.9.0-patriam.13-SNAPSHOT`; `/f version` and update notices use separate source metadata.
> Existing strict migrations and disabled-default trace 0.2 remain authoritative: upstream shared
> trace tags/install IDs are excluded. Schema 9 adds disabled-by-default home clearing. The existing database migrations through V916 are unchanged.
> World claim costs use Patriam's existing demesne curve, and the persistent home cooldown in minutes
> remains the sole cooldown. Native siege fences, durable succession, embassy protection and the
> stable consumer API remain authoritative when upstream implementations overlap them.
> The optional home clear follows committed claim removal or transfer. It serializes with other
> faction saves, changes only the current matching home, and schedules player notifications
> separately. Disbanding keeps the atomic parent-first cascade. Existing strict YAML admission
> still rejects invalid configs before opening storage. The respawn priority fix and read-only
> EssentialsX Spawn warning apply to opt-in faction-home respawns. See the claim, faction,
> relationship, config, and respawn regression suites.
> December 5: ordinary `/f role set` now requires `SET_MEMBER_ROLE` for both the member's
> current role and the destination role. Explicit `mf.force.role`, bypass, the command's server
> permission, and target-membership checks retain their existing behavior. Added upstream role
> persistence and duel tests are adapted to Patriam mutation fences; no config or data schema changes.

> December 13, 2026. The law remove button and command share the two-node check and retain
> faction role checks. `mf.checkaccess` remains an alternative to `mf.accessors.list` with an
> explicit operator default. `MfDuelService` keeps the fixture guard and serializes writes so
> readers see one committed invite per direction, even during overlapping saves. Slimefun
> skips the territory check only for unambiguous hostile mob targets on the main thread.
> The placeholder tests retain real flags, display names, canonical lookups and effective power.
> Upstream #2255 documents the ordinary break-alliance path. A failed directional delete
> can still produce a partial result and a success message, as recorded in the command test.

# Medieval Factions

> ### This is the Patriam fork
>
> It is not upstream [Dans-Plugins/Medieval-Factions](https://github.com/Dans-Plugins/Medieval-Factions),
> and it is **not interchangeable with it**. It adds a stable consumer API, a cancellable claim event,
> and an optional demesne curve, and Patriam's own plugins link against that API -- so a stock
> Medieval-Factions jar will not run them, and the failure arrives later and somewhere else than the
> mistake that caused it.
>
> The version string is marked `-patriam` and `/f version` says which build a server is running. Its
> database migrations are numbered from **900**; new upstream migrations are rebased above the
> installed maximum (11.x additions use **911–916**). Once they have
> been applied, going back to a stock build is not supported.
>
> Operator configuration uses an independent top-level `config-version`. Existing MF5-era files
> without it are schema 0 and are upgraded automatically from the current bundled template, so new
> defaults keep their documented positions while explicit values, credentials, and extension keys
> are retained. Schema 8 added the upstream 11 gameplay options. Schema 9 adds `factions.clearHomeOnChunkLoss` with a default of `false`. No migration backup is
> created. Ambiguous/future schemas and YAML nulls block startup before the database is opened.
> Automatic MF4 conversion is blocked because its historical importer creates a backup.
>
> This fork targets Minecraft 26.3 and 26.4 and requires Java 25 or newer.
>
> Before the separate PatriamNomads addon records its first adopted faction, it durably arms
> `plugins/MedievalFactions/nomad-addon-required.marker`. Future MF startups stop the server if
> PatriamNomads or its `camps` directory is missing, and a later startup check requires the addon
> to be enabled. The marker intentionally remains after the last Nomad disbands until an audited
> retirement can prove all Nomad identities and camp records are gone. Do not delete it to bypass
> a failed startup.
>
> The read-only `MedievalFactionsApi.hasFactionRelationships(FactionId)` query detects any
> incoming or outgoing relationship row, including unmirrored offers and partial writes. Nomad
> adoption uses this query before conversion and after draining admitted relationship mutations,
> so existing alliances and other relationship types cannot carry into a new Nomad identity.
> This addition changes neither configuration nor stored-data schemas; the API Maven coordinate
> remains `5.9.0-patriam.1-SNAPSHOT`.
>
> Everything below this box is upstream's README.

![Medieval Factions banner: a Strata render of a test-server world with the real claims of its five factions tinted and outlined in their colours](docs/images/banner.jpg)

![A Minecraft world rendered in 3D with translucent blue columns over the 29 chunks claimed by the faction Riverhold and orange columns over the 13 chunks claimed by Ashford](docs/images/claims-render.png)

![The /f map command showing Riverhold's territory in blue and Ashford's in orange around the player](docs/images/faction-map.png)

*Two factions' territory, claimed in game with Medieval Factions 7.0.0 on a local Paper 1.21.11 test server (seed 8675309), then exported from the world folder and Medieval Factions' JSON storage with [Minecraft-USD-Exporter](https://github.com/Dans-Plugins/Minecraft-USD-Exporter) and rendered in Blender. Below it, the real `/f map` output for the same claims, drawn as Minecraft-style chat (it was received by a scripted bot client).*

## Description 
Medieval Factions is a system of mechanics that allows for the simulation of sovereign nations in Minecraft. Players can create nations, claim territory, engage in warfare or politics, write laws or hold dueling tournaments, and generally are able to attempt to recreate society somewhat.

A list of features can be found [here](https://github.com/Dans-Plugins/Medieval-Factions/wiki/Features).

The development of the fifth major version of MF was led by [alyphen](https://github.com/alyphen) (creator of [RPKit](https://github.com/RP-Kit/RPKit/wiki)). Huge thanks to her!

## Installation
### First Time Installation
1) You can download the plugin from [this page](https://www.spigotmc.org/resources/medieval-factions-sovereign-nation-simulator.79941/updates).
2) Once downloaded, place the jar in the plugins folder of your server files.
3) Restart your server.
4) (Optional) Configure your preferred storage backend in `config.yml` (database or JSON).

### Supported Minecraft Versions
This Patriam fork targets **Paper 26.3 and 26.4 with Java 25**, as listed in [`minecraft-versions.json`](minecraft-versions.json). Its shipping test/build gate checks each target API; upstream support for older Minecraft versions does not apply to this fork.

### Storage Options
Medieval Factions supports two data storage backends:
- **Database Storage** (default) - Uses embedded H2, or a MariaDB/MySQL server
- **JSON Storage** - Stores data in JSON files for simpler setups

See [Configuration Guide](CONFIG.md#storage-configuration) for details on choosing and configuring your storage backend.

### Web Maps
- **Dynmap**: built in. Install [Dynmap](https://www.spigotmc.org/resources/dynmap.274/) and claimed land appears on its map.
- **BlueMap**: install [BlueMap](https://bluemap.bluecolored.de/) together with the [Bluemap_MedievalFactions](https://github.com/Dans-Plugins/Bluemap_MedievalFactions) add-on, and faction claims are drawn as overlays on the BlueMap web map.

### Expansions
Each of these add-ons requires Medieval Factions and adds something to it. The current stable release of every one was enabled against Medieval Factions 7.0.0 by the [dependents gate](https://github.com/Dans-Plugins/release-gates/actions/runs/36957984824) before 7.0.0 was published.

| Expansion | What it adds | Verified with MF 7.0.0 |
|---|---|---|
| [Currencies](https://github.com/Dans-Plugins/Currencies) ([SpigotMC](https://www.spigotmc.org/resources/96381/)) | Factions mint their own currencies, for local economies | v3.0.0 |
| [Fiefs](https://github.com/Dans-Plugins/Fiefs) ([SpigotMC](https://www.spigotmc.org/resources/98559/)) | Sub-factions (fiefs) inside a faction | v0.12.1 |
| [Democracy](https://github.com/Dans-Plugins/Democracy) ([SpigotMC](https://www.spigotmc.org/resources/139167/)) | Elections for faction leadership | v0.3.0 |
| [Bluemap_MedievalFactions](https://github.com/Dans-Plugins/Bluemap_MedievalFactions) | Faction claims on a [BlueMap](https://bluemap.bluecolored.de/) web map | v1.0 |

Currencies 2.x does not enable on Medieval Factions 5.8 or newer. Use Currencies 3.0.0 or later.

In game, operators can run `/mf addons` to see which of these, and of the plugins below, are installed, and whether each installed version is the verified one. See [COMMANDS.md](COMMANDS.md#faction-addons-or-mf-addons).

### Works Well With
- [Medieval Roleplay Engine](https://github.com/Dans-Plugins/Medieval-Roleplay-Engine) ([SpigotMC](https://www.spigotmc.org/resources/79993/)): character cards, local chat, emotes and messenger birds. It is a companion plugin for faction roleplay and runs alongside Medieval Factions.
- [Mailboxes](https://github.com/Dans-Plugins/Mailboxes) ([SpigotMC](https://www.spigotmc.org/resources/96611/)): persistent messages. When it is installed, Medieval Factions delivers faction notifications through it.
- [Medieval Economy](https://github.com/Dans-Plugins/Medieval-Economy) ([SpigotMC](https://www.spigotmc.org/resources/81836/)): a coinpurse and a physical currency item.

Every plugin is listed on [dansplugins.com](https://dansplugins.com), and [Dan's Plugin Manager](https://github.com/Dans-Plugins/Dans-Plugin-Manager) can install them in game with `/dpm get <plugin>`.

## Usage

### Documentation
- [User Guide](USER_GUIDE.md) - Getting started and common scenarios
- [FAQ](FAQ.md) - Answers to frequently asked questions
- [Who can do what](BEHAVIOUR.md) - What each kind of player can do in faction territory, observed by bots on every release
- [Commands Reference](COMMANDS.md) - Complete list of all commands
- [Configuration Guide](CONFIG.md) - Detailed config options
- [Faction Flags](FACTION_FLAGS.md) - Faction flag reference
- [Database Querying Guide](DATABASE_QUERYING.md) - How to query the database directly
- [REST API Usage Guide](API_USAGE.md) - The opt-in HTTP API for integrating other plugins and tools

### Screenshots

| Seen at an angle | Seen from above (north up) |
|---|---|
| ![A 3D render of grassland and forest: a diamond-shaped blue territory on the left and a diamond-shaped orange territory on the right, each tinted and outlined in its faction's colour](docs/images/gallery/two-factions-oblique.jpg) | ![The same two territories from directly above: Westmarch in blue on the open grassland, Eastholm in orange at the forest edge, touching in the middle](docs/images/gallery/two-factions-top-down.jpg) |

![The /f map output for the same claims: a grid of green wilderness squares with Westmarch's 13 chunks in blue and Eastholm's 13 in orange, the player's chunk marked](docs/images/gallery/two-factions-map.png)

*Two factions, Westmarch and Eastholm, each ran `/f claim 2` (13 chunks in a circle) side by side, played by scripted bot clients on a throwaway Spigot 1.21.1 server running Medieval Factions 10.2.1-SNAPSHOT (main at e1b6bf1f) on a copy of a preview world. The world folder and the plugin's JSON storage were then exported with [Minecraft-USD-Exporter](https://github.com/Dans-Plugins/Minecraft-USD-Exporter) and rendered headless with [Strata](https://github.com/Preponderous-Software/strata); the territory drawn is what the plugin stored. Below, the real `/f map` output the bot received for the same claims, drawn as Minecraft chat.*

### Wiki & Additional Resources
- [Wiki Guide](https://github.com/Dans-Plugins/Medieval-Factions/wiki/Guide)
- [FAQ](https://github.com/Dans-Plugins/Medieval-Factions/wiki/FAQ)
- [List of Placeholders](https://github.com/Dans-Plugins/Medieval-Factions/wiki/Placeholders)

## Support
You can find the support discord server [here](https://discord.gg/xXtuAQ2).

### Experiencing a bug?
Please fill out a bug report [here](https://github.com/Dans-Plugins/Medieval-Factions/issues/new/choose).

- [Known Bugs](https://github.com/Dans-Plugins/Medieval-Factions/issues?q=is%3Aopen+is%3Aissue+label%3Abug)

## Contributing
- [CONTRIBUTING.md](CONTRIBUTING.md)
- [Notes for Developers](https://github.com/Dans-Plugins/Medieval-Factions/wiki/Developer-Notes)

## Testing
### Unit Tests
To run the unit tests, you can use the following command:

Linux:
```bash
./gradlew clean test
```
Windows:
```cmd
.\gradlew.bat clean test
```

If you see BUILD SUCCESSFUL, then the tests have passed.

### Looking to create an add-on plugin?
I recommend using [FactionsBridge](https://www.spigotmc.org/resources/factionsbridge.89716/) by [Retrix_Solutions](https://www.spigotmc.org/resources/authors/retrix_solutions.491191/). It would make your add-on plugin usable across a number of factions implementations.

To build directly on Medieval Factions, the [expansions above](#expansions) are working examples. Their source shows how each one hooks into Medieval Factions' services, events and permissions. A clearer API for expansion permissions is tracked in [#1683](https://github.com/Dans-Plugins/Medieval-Factions/issues/1683).

## Development
### Test Server with Plugin Hot-Reloading
For development purposes, a Docker-based test server is available with integrated plugin hot-reloading capabilities using ServerUtils (a modern Plugman alternative).

#### Setup
1. Copy `sample.env` to `.env` and configure as needed. Optional plugins (Currencies, Dynmap, BlueMap, PlaceholderAPI, ServerUtils, Slimefun) are switched on with their `*_ENABLED` variables; Slimefun is off by default.
2. Build the plugin: `./gradlew build`
3. Start the test server: `./up.sh`

#### Plugin Hot-Reloading
After making changes to the plugin code, you can quickly reload it without restarting the server:

**Option 1: Using the reload script (recommended)**
```bash
./reload-plugin.sh
```

**Option 2: Manual reload**
1. Build the plugin: `./gradlew build`
2. Copy the new jar to the running container
3. Use ServerUtils commands in-game or console:
   - `/serverutils reload MedievalFactions` - Reload the plugin
   - `/serverutils unload MedievalFactions` - Unload the plugin
   - `/serverutils load MedievalFactions` - Load the plugin
   - `/serverutils list` - List all plugins

This significantly speeds up the development cycle by eliminating the need for full server restarts during testing.

#### Stopping the Test Server
```bash
./down.sh
```

## Authors and acknowledgement
### Developers
| Name                                                                          | Main Contributions                                                                                                                          |
|-------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------|
| Daniel Stephenson                                                             | Original creator                                                                                                                            |
| [Ren Binden](https://github.com/alyphen)                                      | Created Medieval Faction 5                                                                                                                  |
| [Pasarus](https://github.com/Pasarus)                                         | Overhauled the Storage Manager to use UUIDs and JSON and made other improvements to the plugin                                              |
| Caibinus                                                                      | Implemented Duels, Gates and Dynmap Integration                                                                                             |
| [Callum](https://www.spigotmc.org/resources/authors/retrix_solutions.491191/) | Created event classes, overhauled the Command System, implemented PlaceholderAPI integration and made many other improvements to the plugin |
| Richardhyy                                                                    | Fixed some encoding issues                                                                                                                  |
| Mitras2                                                                       | Implemented ActionBar territory alerts                                                                                                      |
| [Kaonami](https://github.com/Daniels7k)                                       | Fixed a typo in the README                                                                                                                  |
| GoodLucky777                                                                  | Fixed a bug and a few typos in the code                                                                                                     |
| Elafir                                                                        | Made it possible to control gates with redstone                                                                                             |
| [Deej](https://github.com/Mr-Deej)                                            | Added checks to several commands                                                                                                            |
| VoChiDanh                                                                     | Refactored parts the PersistentData class in an attempt to resolve java compatibility issues                                                |
| Kyrenic                                                                       | Implemented contiguous claims config option                                                                                                 |
| [Tems](https://github.com/Tems-py)                                            | Fixed claim protection issues                                                                                                               |
| MestreWilll                                                                   | Contributed Brazilian Portueguese translation                                                                                               |  

### Translators
| Name                                                             | Language(s)          |
|------------------------------------------------------------------|----------------------|
| Khanter                                                          | Spanish              |
| Neh                                                              | Spanish              |
| Johnny                                                           | Spanish              |
| lilhamoood                                                       | Spanish              |
| 1barab1                                                          | Russian              |
| 2kManfridi                                                       | Russian              |
| [Kaonami](https://github.com/Daniels7k)                          | Portuguese Brazilian |
| [graffity_X](https://www.spigotmc.org/members/kicker765.946561/) | German               |
| JustGllenn                                                       | Dutch                |
| TDL                                                              | Dutch                |
| [n0virus](https://www.youtube.com/c/n0virus)                     | Dutch                |
| MestreWilll                                                      | Brazilian Portuguese |   

I created this plugin because I wanted to use the original [Factions](https://www.spigotmc.org/resources/factions.1900/) plugin for an upcoming server of mine, but it wasn't updated for the version of minecraft I was going to be using. I decided to take inspiration from the concept of factions - groups of players that can claim land - and create my own factions plugin.

The first release version, [v1.7](https://github.com/Dans-Plugins/Medieval-Factions/releases/tag/v1.7), was released on SpigotMC in June 2020 and looked much different than the plugin does today.

I am extremely grateful to those that have donated their time improving the project, one way or another. The plugin wouldn't be where it is today without the contributions of others.

## License

This project is licensed under the [GNU General Public License v3.0](LICENSE) (GPL-3.0).

You are free to use, modify, and distribute this software, provided that:
- Source code is made available under the same license when distributed.
- Changes are documented and attributed.
- No additional restrictions are applied.

See the [LICENSE](LICENSE) file for the full text of the GPL-3.0 license.

## Project Status
This project is in active development.

### bStats
You can view the bStats page for the plugin [here](https://bstats.org/plugin/bukkit/Medieval%20Factions/8929).

## Usage reporting

Usage reporting is on by default: when the plugin is enabled, and each time one of its commands is used, it sends its name, version and the command's name (`startup` and `command` events; aliases such as `/mf` report under the command's declared name) to https://trace.danielstephenson.dev so it is known which plugins are actually in use. Nothing about players, worlds or IPs is sent, and nothing typed after a command. The plugin says on every startup whether reporting is on. Each event also carries a random server ID (the `server-id` line in `plugins/trace/config.yml`) so
servers can be counted rather than events. It identifies no person, account or IP address; delete
the line to get a new one.

To turn it off:

- `usage-reporting.enabled: false` in this plugin's `config.yml`
- for every plugin on the server that reports to trace: `enabled: false` in `plugins/trace/config.yml` (written by the first such plugin to start)
- the environment variable `TRACE_USAGE_REPORTING=off` or `DO_NOT_TRACK=1`

Details: https://github.com/Stephenson-Software/trace#usage-reporting

See [Native siege policy, fenced effects and durable gate actuator protocol](docs/PATRIAM-SIEGE-AUTHORITY.md).


### Optional Patriam feature page

With PatriamWelcome 2.1.1, **Realms** shows current owner status and the same permission-filtered command help used in chat, with separate staff pages. Only your current realm is projected; role view-info and Bukkit info permissions still apply. Power and land statistics additionally require the native power permission. No member names or online presence are published.

Welcome remains optional: only the guarded adapter links its API, and its service is withdrawn before owner shutdown. Each navigation and action requests current authority again. Parameterized help is documentation; fixed actions retain the owner command’s execution checks. No configuration or gameplay storage schema changes.

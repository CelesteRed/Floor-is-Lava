# LavaRising 2.10.0

A Paper lava rising minigame plugin with lobby flow, fresh arena search, gamemode voting, DecentHolograms leaderboards, FancyNpcs celebration NPCs, and configurable round pacing. Built against the Paper `26.2` API and running on Paper `26.3`.

## What's New in 2.10.0

A new round flow. A full round now takes about 13–15 minutes instead of climbing slowly to Y=319.

- **Grace period:** the lava waits 5 minutes before it rises (`gracePeriodSeconds`, set per gamemode, default `round.gracePeriodSeconds`). PVP is off; Lucky Lava Rush loot still drops. The action bar counts down, with reminders at 1:00, 0:30 and the last 10 seconds.
- **Constant speed:** the lava rises 1 second per block in every phase.
- **Shrinking border:** the border stays at 100 blocks, then shrinks to 85 at lava Y=64, 65 at Y=100 and 45 at Y=150 (`border.phases`).
- **Sudden death at Y=200:** the lava pauses, PVP is forced on, the border closes to 20 blocks and a 5-minute countdown starts (`suddenDeath`). Then the lava rises to Y=204, so the lowest health burns first and the last player alive wins. Anyone still alive 60 seconds after the lava tops out makes the round a draw.
- **Build cap:** no blocks or buckets above `round.buildCapY` (Y=200) during a round. Totem platforms are capped at the same height.
- **Speed vote during grace:** a vote that passes during the grace period ends it early instead of doubling the lava speed. No vote opens during sudden death.
- **Config upgrade:** existing configs migrate to `configVersion: 19` and get the new sections written out.

## What's New in 2.9.0

- **Start rules:** rounds need 2 players. Admins can force-start with fewer; a solo round ends when the lava reaches the top or the player dies (no leaderboard win).
- **Event mode** (`/lava event on|off`): while an admin is online, only admins can start rounds.
- **New vote menu:** a large chest with gamemodes spaced apart, vote bars and the leading mode highlighted. Admins edit it in-game with `/lava gui`.
- **Lava speed vote:** 3 minutes into a round, players can vote (`/lava speedup` or the clickable message). At 80% yes, the lava rises twice as fast.
- **Per-gamemode lava start:** `startLavaY` in a gamemode file. Lucky Lava Rush and Range Rampage start at Y=0, Tiny at Y=32.
- **Spectating:** players who die, and players who join mid-round, spectate the arena until the round ends.
- **Team Chaos:** a 10-second countdown before the wall falls.
- **Voice chat:** with Simple Voice Chat installed, groups without an admin in them are deleted after each round.
- **Lucky Lava Rush overhaul:** see [Lucky Lava Rush](#lucky-lava-rush).

## Dependencies

Install these server plugins before starting LavaRising:

| Dependency | Required | Used for | Link |
| --- | --- | --- | --- |
| Paper `26.2+` (tested on `26.3`) | Yes | Server runtime | [Paper downloads](https://papermc.io/downloads/paper) |
| DecentHolograms `2.10.0+` | Yes | Wins, kills, and rounds leaderboards | [SpigotMC](https://www.spigotmc.org/resources/decentholograms-1-8-26-1-2-papi-support-no-dependencies.96927/) / [Modrinth](https://modrinth.com/project/w02MKsTg) / [Wiki](https://wiki.decentholograms.eu/) |
| FancyNpcs `2.10.0+` | Yes | Winner and top-killer celebration NPCs | [Modrinth](https://modrinth.com/project/EeyAn23L) |
| Simple Voice Chat `2.6+` | Optional | Clearing voice chat groups after each round | [Modrinth](https://modrinth.com/plugin/simple-voice-chat) |
| Geyser + Floodgate | Optional | Bedrock-player detection for the low-gravity fallback | [GeyserMC downloads](https://geysermc.org/download/) / [Floodgate setup](https://geysermc.org/wiki/floodgate/setup/) |

Floodgate is optional, but if you want Bedrock low-gravity detection, Floodgate must be available to the backend server running LavaRising.

## Installation

1. Build the plugin (see [Building](#building)) and put `LavaRising-2.10.0.jar` in your server `plugins` folder.
2. Put DecentHolograms and FancyNpcs in the same `plugins` folder.
3. Start the server once so LavaRising creates its config files.
4. Build your lobby in the generated lobby dimension.
5. Stand at the lobby spawn and run `/lava setlobby`.
6. Optional: stand at the celebration spot and run `/lava setcelebration`.
7. Optional: place leaderboards and celebration NPC slots with the commands below.

## Permissions

| Permission | Default | Meaning |
| --- | --- | --- |
| `lavarising.start` | Everyone | Allows `/start` when no admin is online and public starts are enabled. |
| `lavarising.admin` | OP | Allows all admin commands. |

Admins are players who are OP or have `lavarising.admin`.

## Player Commands

```text
/start
/start <gamemode>
/lava start
/lava speedup
```

`/lava speedup` votes to speed up the lava once the vote has opened (3 minutes into a round). If it passes during the grace period, the grace period ends early.

`/start` is a shortcut for `/lava start`. If gamemode voting is enabled, `/lava start` opens the vote menu. Admins can use `/lava start <gamemode>` to force a mode.

The lobby action bar shows the player count, for example `Players: 1/2`. Once enough players are in, it adds `Starting...` and a gamemode vote opens on its own. With event mode on and an admin online, it shows `Event: waiting for an admin to start` instead.

## Admin Commands

```text
/lava start [gamemode]
/lava stop
/lava reset
/lava status
/lava bypass [seconds|clear]
/lava revive <player|@a|@r|@s|@p> [anchor]
/lava setlobby
/lava setcelebration
/lava hideNPC
/lava reload
/lava event [on|off]
/lava gui [edit|preview|title <text>|reset]
/admin start [gamemode]
/lava start force [gamemode]
```

| Command | What it does |
| --- | --- |
| `/lava start [gamemode]` | Starts the vote or forces a gamemode if one is provided. |
| `/lava stop` | Stops the current round and sends players back to lobby. |
| `/lava reset` | Stops and resets the current round. |
| `/lava status` | Shows plugin version, state, lobby, game world, lava Y, PVP, and speed. |
| `/lava bypass [seconds\|clear]` | Overrides lava speed. Example: `/lava bypass 0.25`. |
| `/lava revive <player|selector> [anchor]` | Revives a player, optionally onto an alive anchor player. |
| `/lava setlobby` | Saves your current location and facing direction as the lobby spawn. |
| `/lava setcelebration` | Saves your current location and facing direction as the post-round celebration spawn. |
| `/lava hideNPC` | Hides current LavaRising celebration NPCs, even when `keepCelebrationNPC` is true. |
| `/lava reload` | Reloads config, gamemode files, and celebration NPC placements. |
| `/admin start [gamemode]` / `/lava start force [gamemode]` | Starts a round even with fewer players than `start.minPlayers` (down to 1). |
| `/lava event [on\|off]` | Event mode: while an admin is online, only admins can start rounds. |
| `/lava gui` | Opens the vote menu editor: move/swap modes, enable/disable them, set icons, change the background, preview, save. |
| `/lava gui title <text>` | Sets the vote menu title (`&` colour codes). `/lava gui reset` restores the default layout. |

## Config Commands

```text
/lava get <config.path>
/lava set <config.path> <value>
```

Examples:

```text
/lava get round.phase.3
/lava set round.phase.3 1.0
/lava set round.milestones.y60 &a&lY=60 &aPVP is now ON!{rate}
/lava set celebration.keepCelebrationNPC true
```

Useful config paths:

```text
start.minPlayers
start.eventMode
start.countdownSeconds
start.gamemodeVote
start.voteSeconds
round.giveBlocks
round.blockGiveRate
round.maxGivenBlocks
round.killClaimTime
round.phase.1
round.phase.2
round.phase.3
round.phase.4
round.phase.5
round.maxLavaY
round.buildCapY
round.gracePeriodSeconds
round.deathmatchStartY
round.milestones.y0
round.milestones.y60
round.milestones.y100
round.milestones.deathmatch
deathmatch.borderRadius
deathmatch.borderShrinkSeconds
suddenDeath.seconds
suddenDeath.borderDiameter
suddenDeath.borderShrinkSeconds
suddenDeath.stalemateSeconds
celebration.seconds
celebration.lobbyCelebration
celebration.keepCelebrationNPC
celebration.world
celebration.x
celebration.y
celebration.z
celebration.yaw
celebration.pitch
speedVote.enabled
speedVote.afterSeconds
speedVote.percent
speedVote.speedMultiplier
speedVote.cooldownSeconds
speedVote.maxSpeedups
voiceGroups.clearAfterRound
spectators.enabled
```

## Leaderboards

Leaderboards use DecentHolograms.

```text
/lava setleaderboard <wins|kills|rounds>
/lava set leaderboard <wins|kills|rounds> [x y z]
/lava leaderboard list
/lava leaderboard add <wins|kills|rounds>
/lava leaderboard clear
/lava leaderboard set <player> <wins|kills|rounds> <amount>
```

Use `/lava setleaderboard <type>` while standing at the desired hologram location, or use `/lava set leaderboard <type> [x y z]` for explicit coordinates. Coordinates support `~`, `~1`, and absolute numbers.

## Celebration NPCs

Celebration NPCs use FancyNpcs. They appear at the configured slots during the winner celebration and use the winning player or top killers' skins.

```text
/lava set leaderboardnpc <winner|1kill|2kill|3kill> <dancing|still|crouching> [x y z]
/lava hideNPC
```

NPC modes:

| Mode | Behavior |
| --- | --- |
| `dancing` | Alternates crouching and punching. |
| `still` | Stands still. |
| `crouching` | Stays crouched. |

Set `celebration.keepCelebrationNPC: true` to keep celebration NPCs visible until the next celebration replaces them. Set it to `false` to remove them after the celebration timer. `/lava hideNPC` always hides the current LavaRising celebration NPCs. Celebration NPCs are also hidden on server restart/shutdown.

## Gamemodes

Gamemode files live in:

```text
plugins/LavaRising/gamemodes/<mode>.yml
```

Current gamemode ids:

```text
classic
lucky-lava-rush
hardcore-massacre
range-rampage
sand-mayhem
tiny
low-gravity
juggernaut
team-chaos
```

Each gamemode file can control whether the mode is enabled, its display name/color/icon, description, building block, whether free building blocks are given, custom kill/death messages, and mode-specific mechanics.

Credited kills use the active gamemode's `deathMessages` list:

```yaml
deathMessages:
  - "{killer} totally just killed {victim}"
  - "{victim} was taken out by {killer}"
```

Placeholders: `{killer}`, `{victim}`, `{gamemode}`, and `{mode}`. Existing gamemode files are backfilled with default `deathMessages` when the key is missing.

Each gamemode can also choose whether its results count toward the persistent lobby leaderboards:

```yaml
countWin: true
countKill: true
countRound: true
```

Set any of those to `false` in a gamemode file to keep that stat from being recorded for rounds played in that mode.

Each gamemode can start the lava at its own height (defaults to `round.startLavaY`):

```yaml
startLavaY: 0
```

No-block rounds announce:

```text
NO BLOCKS ARE GIVEN THIS ROUND, GATHER YOUR OWN!
```

## Lucky Lava Rush

Random loot is handed out every `luckyIntervalSeconds`, one item at a time, from rarity tiers in `gamemodes/lucky-lava-rush.yml`.

- **Early game** (until the lava reaches `tierLock.untilLavaY`, default Y=60): building blocks are rare and ULTRA items can't drop.
- **Building blocks:** after a block, each drop has `buildBlocks.sameBlockChance` % to be the same block again, so it stacks.
- **Pity:** after `pity.afterDrops` drops without an ULTRA, better tiers get more likely every drop until an ULTRA drops.
- **Hidden caps** (`itemCaps`): totem, mace, elytra and water bucket 1 each, fire charges 8. Swap Snowballs are topped up to 3. A capped drop is re-rolled into something else.
- **Armor** (`MATCHED_ARMOR`, `armorMatch`): the same level as the player's best armor or one below, with a rare one-level upgrade. The ladder is leather < gold < chainmail < iron. Leather and chainmail only drop in the early game; diamond armor is ULTRA.
- **Special items:**
  - Fireballs launch where you look and throw nearby players (Hypixel-style fireball jumps).
  - Ender pearls carry the thrower, who can't get off until the pearl lands.
  - Swap Snowballs swap places with the player you hit (after PVP turns on).
  - Spawn eggs spawn a mob named after its owner, or fly as a thrown egg and spawn where it lands. Dangerous mobs vanish after 30 seconds, and summoned mobs never attack their owner.
  - Enchanted golden apples give 1 minute of protection effects.
  - Totems put you on a block 10 above the lava at a random spot inside the border, without fire resistance.
  - Splash potions include Levitation; bows come with 1 durability and usually an arrow; elytras have 10% durability and a rocket.
- **Loot entries:** besides material names and `"*"` (every block), items can be `splash:<PotionType or effect>[:seconds]`, `SWAP_SNOWBALL` and `MATCHED_ARMOR`.
- **Per-tier window:** a tier with `availableUntilLavaY` stops dropping once the lava reaches that Y.

## Round Flow

- Players join the lobby while no round is active.
- `/lava start` opens a gamemode vote unless voting is disabled or an admin forces a mode.
- The plugin searches for a fresh arena and shows `[ searching... ]` in the action bar.
- Once an arena is found, it shows `[ found! ]`, teleports participants, and starts the countdown.
- The grace period runs first (`gracePeriodSeconds` in the gamemode file, else `round.gracePeriodSeconds`): no lava and no PVP.
- Lava rises through five configurable speed phases: `round.phase.1` through `round.phase.5` (all 1 second per block by default).
- PVP turns on at `round.pvpEnableY`.
- The border shrinks at each `border.phases` entry's `lavaY`.
- Sudden death starts at `round.deathmatchStartY` (Y=200): the lava holds for `suddenDeath.seconds` while the border closes to `suddenDeath.borderDiameter`.
- The lava then rises to `round.maxLavaY` (Y=204), above `round.buildCapY` (Y=200), and the lowest health burns first. Survivors after `suddenDeath.stalemateSeconds` mean a draw.
- The winner celebration runs at the configured celebration location.
- Players return to lobby after cleanup.

## Milestone Messages

Milestone chat messages are configurable in `config.yml`:

```yaml
round:
  milestones:
    y0: "{white}{bold}Y=0 {gray}Lava is rising out of the caves.{rate}"
    y60: "{green}{bold}Y=60 {green}Lava reached the surface - PVP is now ON!{rate}"
    y100: "{red}{bold}Y=100 {gray}Lava is climbing into the sky.{rate}"
    deathmatch: "{dark_red}{bold}SUDDEN DEATH {red}The border closes in!"
```

Placeholders:

| Placeholder | Meaning |
| --- | --- |
| `{rate}` | Adds the current phase rate, like `(1 block / 3s)`. |
| `{speed}` | Raw phase speed in seconds. |
| `{y}` | Milestone Y level. |

Color tags include `{white}`, `{gray}`, `{dark_gray}`, `{green}`, `{red}`, `{dark_red}`, `{yellow}`, `{aqua}`, `{gold}`, `{bold}`, and `{reset}`. Regular `&` color codes also work.

## Bedrock Low-Gravity Fallback

Low Gravity includes an optional Bedrock fallback in `gamemodes/low-gravity.yml`:

```yaml
bedrockFallback:
  enabled: true
  jumpBoostLevel: 3
  slowFallingLevel: 1
  maxFallSpeed: 0.12
  velocityIntervalTicks: 2
```

When Floodgate is present, LavaRising detects Bedrock players and applies potion/velocity help so low gravity feels closer to Java behavior.

## Notes

- Runtime arena history is stored in `data.yml`.
- Leaderboard data is stored by LavaRising and displayed through DecentHolograms.
- Celebration NPC placements are stored in `celebration-npcs.yml`.
- The lobby is a dedicated empty dimension by default. Build your own lobby and run `/lava setlobby`.
- Dropped-item clearing on lava rise is disabled by default.
- Fast lava speeds use the performance settings in `config.yml` so bypass speeds are not capped by normal lava batching.
- The vote menu layout is stored in `vote-gui.yml`.

## Building

```text
mvn package
```

The jar is written to `target/`. The tests in `src/test/java` are plain `main()` programs using Mockito (no JUnit). To run one after building:

```text
java -javaagent:mockito-core-5.25.0.jar -cp target/classes:target/test-classes:<paper-api and dependency jars> com.lavarising.v2.LavaLootRulesTest
```

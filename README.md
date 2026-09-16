# LavaRising 2.8.0

A Paper `26.1.2` lava rising minigame plugin with lobby flow, fresh arena search, gamemode voting, DecentHolograms leaderboards, FancyNpcs celebration NPCs, and configurable round pacing.

## Dependencies

Install these server plugins before starting LavaRising:

| Dependency | Required | Used for | Link |
| --- | --- | --- | --- |
| Paper `26.1.2` | Yes | Server runtime | [Paper downloads](https://papermc.io/downloads/paper) |
| DecentHolograms `2.10.0+` | Yes | Wins, kills, and rounds leaderboards | [SpigotMC](https://www.spigotmc.org/resources/decentholograms-1-8-26-1-2-papi-support-no-dependencies.96927/) / [Modrinth](https://modrinth.com/project/w02MKsTg) / [Wiki](https://wiki.decentholograms.eu/) |
| FancyNpcs `2.10.0+` | Yes | Winner and top-killer celebration NPCs | [Modrinth](https://modrinth.com/project/EeyAn23L) |
| Geyser + Floodgate | Optional | Bedrock-player detection for the low-gravity fallback | [GeyserMC downloads](https://geysermc.org/download/) / [Floodgate setup](https://geysermc.org/wiki/floodgate/setup/) |

Floodgate is optional, but if you want Bedrock low-gravity detection, Floodgate must be available to the backend server running LavaRising.

## Installation

1. Put `LavaRising-2.8.0-paper26.1.2.jar` in your server `plugins` folder.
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
```

`/start` is a shortcut for `/lava start`. If gamemode voting is enabled, `/lava start` opens the vote menu. Admins can use `/lava start <gamemode>` to force a mode.

When no admin is online, the lobby action bar shows:

```text
Players: #/# | do '/start'!
```

When an admin is online, the lobby player-count action bar is hidden for stream mode.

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
round.milestones.y0
round.milestones.y60
round.milestones.y100
round.milestones.deathmatch
deathmatch.borderRadius
deathmatch.borderShrinkSeconds
celebration.seconds
celebration.lobbyCelebration
celebration.keepCelebrationNPC
celebration.world
celebration.x
celebration.y
celebration.z
celebration.yaw
celebration.pitch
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

No-block rounds announce:

```text
NO BLOCKS ARE GIVEN THIS ROUND, GATHER YOUR OWN!
```

## Round Flow

- Players join the lobby while no round is active.
- `/lava start` opens a gamemode vote unless voting is disabled or an admin forces a mode.
- The plugin searches for a fresh arena and shows `[ searching... ]` in the action bar.
- Once an arena is found, it shows `[ found! ]`, teleports participants, and starts the countdown.
- Lava rises through five configurable speed phases: `round.phase.1` through `round.phase.5`.
- PVP turns on at `round.pvpEnableY`.
- Deathmatch starts at `round.deathmatchStartY`.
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
    deathmatch: "{dark_red}{bold}DEATHMATCH {red}The border is closing in!"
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

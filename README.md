<div align="center">
 <img src="assets/icon.png" width="160" alt="GrimBNHS logo"/>
 <h1>GrimBNHS</h1>
 <p><b>Grim, but not hs.</b></p>
 <p>A fork of <a href="https://github.com/GrimAnticheat/Grim">GrimAC</a> by <a href="https://github.com/JokiiiBoy">JokiiiBoy</a> that closes bypasses the original still has.</p>
 <a href="https://discord.gg/4MHBbZe5SE"><img alt="Join our Discord" src="https://img.shields.io/badge/Discord-join-55FFFF?style=for-the-badge&logo=discord&logoColor=white"/></a>
</div>

> [!WARNING]
> **This is a work in progress, and some of it isn't tested yet.** The new checks were tried against one cheat client and
> scripted players, not on a server full of real people. Expect missing checks and maybe some false flags, and don't add
> automatic bans for the new checks yet. See [Not covered](#not-covered) for what is known to be missing or untested.

Found a bypass, got flagged while playing legit, or have a question? **[Join the GrimBNHS Discord](https://discord.gg/4MHBbZe5SE).**

**Official partner server:** `citypvp.de` runs this anticheat, join to see it in action.

## Who made this

I'm a cheat developer. I also fix anticheats now, because somebody had to.

Most anticheats are written by people guessing what a cheat does. I didn't have to guess. I turned mine on, walked
straight through Grim, and then closed the door behind me.

**Dear Grim devs:** it's a great movement simulation, honestly. You can predict where a player will be to the
millionth of a block. You just forgot to check whether there was *a wall* between them and the person they were hitting.

| | Grim | GrimBNHS |
|---|---|---|
| Hitting people through a solid wall | "looks fine to me" | blocked |
| Opening a chest or blowing up crystals through a wall | "long arms" | blocked |
| Hitting people from 6 blocks away, because you sit in a boat | "it's a nice boat" | blocked |
| Attacking with your shield up | flags it, if you turn on experimental checks | blocked |
| Killaura, standing still | "what a focused player" | flagged, then blocked |
| Bridging 18 blocks with Scaffold | "nice bridge!" | 0 blocks |
| Perfect horse jump, every time | "talented horse" | set back |
| NoSlow | flags it, then lets you keep the distance | actually stops it |
| Tested against a real cheat | you tell me | by the person with the cheat |

Pull requests are open. The cheat client stays with me. Good luck.

## What this fork changes

The changes come from running a cheat client that gets past Grim against a local Paper 26.3 server, module by module,
next to the same actions done legitimately.

### NoSlow

Grim flagged the "2 Tick" and "1.19" NoSlow modes, but its setbacks didn't stop them. The first tick without slowdown
isn't flagged, so it was saved as a good position, and every setback went there: the cheater kept the distance they
gained. Setbacks now go to the position from before that tick.

Distance covered in 3 seconds while eating:

| | Grim | This fork |
|---|---|---|
| Legit player (varies between runs) | 1.7 blocks | 2.2 blocks |
| NoSlow "2 Tick" | 5.6 blocks | 1.7 blocks |
| NoSlow "1.19" | 3.6 blocks | 1.1 blocks |

The "Slot Change" mode switches to another slot and back within a tick. That stops the server from using the item, so it
never finished eating anything, but it often wasn't flagged. The new `PacketOrderQ` check flags it when it's done 3 times in a
row. It needs 1.21.2+ clients and servers.

### Killaura

Grim had no check for how a killaura aims, so one with realistic rotations and a single target got no flags at all.
The new `AimCenter` check looks for what gives it away: it always turns to the exact center of the hitbox. That still
holds when it aims ahead of a moving target, because the point it aims at is on the target's path.

Turns that went within 0.2 degrees of the center, against a strafing player:

| | Matching turns | Most in 20 turns |
|---|---|---|
| Killaura | 70 of 75 | 19 |
| Scripted player following the center closely | 27 of 144 | 9 |

It takes 14 of the last 20 turns to flag. When nobody moves there are no turns, so it also flags 10 hits in a row at the
exact center, or 7 with the same number of ticks between them. The legit side of this was measured with scripted
players, so check the alerts on your server before you add a punishment for it.

Killauras that add noise to their aim never stay at the exact center, so `AimCenter` misses them. The new `AimSnap` check
looks at how they move instead. Their aim drifts off, and then jumps back to the target within a single tick, or bounces
back and forth every tick if the noise is strong. It flags when 16 of the last 20 jumps landed on the target or just ahead
of it, or at 9 bounces within 40 ticks. Out of 9000 simulated people, including ones with very good aim and ones with low
FPS, the most were 14 jumps and 6 bounces.

> [!WARNING]
> The two `AimSnap` rules below are still being tested. Only one real player has been recorded so far, so they could flag
> legit players. Their alerts say "still being tested". Don't ban or kick for `AimSnap` yet.

Killauras that turn at the speed of recorded mouse movements only go a part of the way back to the target, so they don't
land on it. Those turns still go straight to the exact center, so it also flags when 17 of the last 20 did. Out of about
9900 simulated people the most was 15. This catches them while both players stand still, but not reliably when someone
moves.

They also follow the height of someone who jumps or gets knocked up. It flags when the aim was at least 6 degrees too high
or too low in 40 ticks, and made up for 35% or more of that within the same tick in 30 of them. In a recorded fight the
killaura got to 36, and the same player without it to 8. Out of 60000 simulated people with normal reactions the most was
25. Fights where nobody leaves the ground can still get past this.

Damage dealt in about 16 seconds with "Human Aiming", in single runs:

| Target, noise | Without the check | This fork |
|---|---|---|
| Standing, 2° | 182 | 69, then blocked |
| Strafing, 2° | 189 | 7, then blocked |
| Standing, 6° | 182 | 0 |
| Strafing, 4° | 131 | 56 |
| Strafing, 6° | 70 | 42 |

Only one real player was tested so far. It needs 1.21.2+ clients and servers.

### Hitting through walls

Grim checked the distance and the aim of a hit, but not whether a block was in the way. The new `WallHitboxes` check
does. If no part of the target can be seen, the hit is cancelled as well. Hitting over, past and through a gap in a wall
still works. Since 2.3.85 it also covers end crystals.

The same goes for blocks. The new `WallPlace` and `WallBreak` checks stop players from opening chests, placing blocks and
crystals, or mining through a wall. Only full blocks count as a wall.

| Through a wall | Without the checks | This fork |
|---|---|---|
| Crystal aura, 8 seconds | 271 damage, 64 crystals | 8 damage (same as without the cheat), 0 crystals |
| Opening a chest, mining a bed | works | blocked |

### Vehicles

Grim didn't check the distance of hits if the attacker or the target sat in a vehicle, so 5 to 6 blocks worked from a boat.
Those hits are now checked by `Reach` and `WallHitboxes` too, and blocked. From one boat to another, 2.95 blocks still hit
and 3.2 didn't. On animals and in shared vehicles the exact seat isn't known, so those allow 0.15 to 0.7 blocks more.

### Attacking with a shield up

`MultiActionsA`, which flags and blocks attacks while using an item, was experimental and off by default. It's on now. An
attack cheat with its shield up dealt 47 damage in about 7 seconds without it, and nothing with it.

### Crystal aura

Crystal auras snap back and forth between a crystal and its block, and click in the same tick as they turn. The new
`CrystalPlace` check flags when 15 of the last 16 crystal clicks were made during a turn of at least 8 degrees that
started and stopped within that one tick. Out of 20000 simulated crystal players the most was 9 at 30 FPS or more, and 14
at 10 to 20 FPS. Real players weren't tested yet.

It needs 16 clicks first, so the first seconds of a fight still get through. Against a strafing player a crystal aura dealt
18 to 33 damage in 12 seconds with it, and 17 to 63 without. Against a target that stands still it still dealt up to 162
damage in 10 seconds.

### Lag reach

Grim trusts the client about when packets arrived. A cheat can hold them back while its target walks away, and hit it
where it was. The new `LagReach` check looks at when those delays start: the cheat has to start when the target
leaves its reach, real lag starts at any time. It flags when 9 of the last 10 delays during a fight did. In the test all 18
delays matched, and without the cheat there were none. Real players with a bad connection weren't tested yet.

### Jumping against knockback

Jumping in the same tick as a hit makes the knockback smaller. People can't do that every time. The new `KnockbackJump`
check flags 14 such jumps in the last 16 hits from the front. It only alerts, because nothing else about it is different
from a normal jump.

`CrystalPlace`, `LagReach` and `KnockbackJump` need 1.21.2+ clients and servers.

### Blocked attacks

Flags alone don't save the person getting hit. After 4 flags in 10 seconds from `AimCenter`, `AimSnap`, `Reach`, `Hitboxes`,
`WallHitboxes`, `CrystalPlace` or `LagReach`, all attacks are blocked for 5 seconds, and every new flag starts the 5 seconds
again. Keep cheating and you never hit anyone. Players with `grim.nomodifypacket` are exempt.

### Perfect horse jump

The strength of a horse jump depends only on how many ticks the jump key was held, and clients since 1.21.2 say when it's
pressed and released. The new `VehicleJump` check works out the real strength. If the client claims another one, the
jump is cancelled and the player is set back.

### FastBreak

When a block came back in the same spot, like in a cobblestone generator or a regenerating mine, the time a player
waited before mining it again counted as mining time. That let them break it too fast without a flag. The time now
starts when they start to mine.

### Scaffold

A scaffold that keeps the player moving straight while it turns around in the air ("Telly" with a movement fix) got no
flags. To do that it has to go through every movement key direction, undoing each tick of the turn. The new
`AimMoveFix` check looks for that, sets the player back and stops them from placing blocks for 5 seconds. It needs
1.21.2+ clients and servers, because older ones don't tell which keys are pressed.

Blocks bridged over a gap in 3.5 seconds:

| | Without the check | This fork |
|---|---|---|
| Telly | 18 | 0 |
| Telly, turning around at once | 16 | 4 |
| Normal | 7 | 0 |

Scripted players who turn around in the air while bridging, or turn fast with random keys, weren't flagged.
Up to 2.3.84, mashing the movement keys while turning fast did flag, and so did spectators. Now the keys have to keep the
same walking direction for the whole turn, and spectators are skipped.

Scaffolds that turn around once and then only walk backwards got no flags either. Two new checks look for those, and stop
them from placing blocks for 5 seconds:

- `CursorPlace`: the client also sends which point of the block it clicked. For a real client that point is always
  exactly where it looks. Scaffolds that make it up were off by half a block or more. It flags from 0.1 blocks.
- `BridgePlace`: walking off the edge at full speed without sneaking, with exactly one click for every block, 12 times
  in a row. Or 5 times, if they turn right after each block and don't move the mouse at all until the next one.

| Normal scaffold, rotation mode | Without the checks, 3.5 seconds | This fork, 5 seconds |
|---|---|---|
| Backwards | 13 blocks, no flags | 6 blocks, then falls |
| Simple | 13 blocks, no flags | 0 to 2 blocks, then falls |
| Accure | 12 blocks, no flags | 6 to 13 blocks, then falls |

Scripted players who bridged sneaking, bridged without sneaking at 20 clicks per second, towered up, or turned and placed
at the same moment weren't flagged. Neither were 3000 simulated fast clickers. Real players weren't tested yet. Mods that
place blocks for the player, like Litematica's easy place, could be flagged by `CursorPlace`. Both checks need 1.21.2+
clients and servers.

### SafeWalk

SafeWalk stops the player at an edge without sneaking. Grim only flagged the last small step before the edge, and then
nothing, because a player who stands still sends no position. The new `SafeWalkPlace` check looks for players who hold a
movement key towards a drop, with nothing in the way, and still don't move there. They get moved over the edge like they
would be without the cheat, and can't place blocks for 5 seconds.

| Walking into an edge with SafeWalk | Without the check | This fork |
|---|---|---|
| Stayed on the block | 7 of 10 | 0 of 10 |

Scripted players who sneaked at the edge, tapped sneak or the movement keys there, or were stopped by a wall or a fence
weren't flagged. Real players weren't tested yet. It needs 1.21.2+ clients and servers.

### FastPlace

Holding the use key uses an item every 4 ticks. Without that delay a cheat threw 47 experience bottles in 3.5 seconds, and
got no flags. The new `FastPlace` check flags using an item exactly once in every tick for 3 seconds, and stops the player
from placing blocks for 5 seconds. It can't be faster, because people who click about 20 times per second get close to that
for a while. An auto clicker with exactly 20 clicks per second is flagged too.

### Chest stealer and inventory manager

Both got no flags while standing still. Two new checks look for them, and block inventory clicks for 5 seconds:

- `MultiActionsI`: clicking slots that are too far apart for the time in between, 6 times within 16 clicks. It flagged
  91% of 4000 simulated stolen chests with 20 items, and none of 4000 simulated people who are faster than real ones.
- `MultiActionsH`: turning, attacking, mining or using items after clicking in an inventory that was never closed, 3 times
  with less than 30 seconds in between. The mouse can't do that while an inventory is open. Since 2.3.85, pressing a
  movement key counts too, so it also catches auto totem and auto armor while walking.

Mods that sort the inventory, or refill the hand without opening it, could be flagged by these. Real players weren't tested
yet. All three checks need 1.21.2+ clients and servers.

### Auto walk and Baritone

Baritone walked straight through Grim without a single flag. Bots like it follow a path of blocks: each tick they look at
the exact center of the next one and walk forward. The new `AimPath` check counts how many of the last 20 turns ended
there. It flags at 17, or at 13 if the turns are smooth and the pitch never moves.

A normal setback doesn't bother a bot, it just walks on. So `AimPath` and `AimMoveFix` always set the player back to the
same spot, until there were no flags for 5 seconds.

Distance on an 80 block course with obstacles, and how many of the last 20 turns matched at most:

| | Matching turns | Without the check | This fork |
|---|---|---|---|
| Baritone 1.20.0 | 20 | 80 blocks | 15 blocks |
| Pathfinder with smooth turns | 12 to 17 | 80 blocks | 8 to 80 blocks, depending on the route |

The smooth one also changes its keys in corners, so in this test `AimMoveFix` was the check that stopped it.
`AimMoveFix` is less strict since then, so the smooth one gets to the end more often. It's still flagged.

3000 simulated people, walking for a minute each, weren't flagged. Real players weren't tested yet. It needs 1.21.2+
clients and servers.

### Not covered

- `BridgePlace` needs a few blocks before it flags, so short bridges still work.
- `FastPlace` needs 3 seconds before it flags, so short bursts still work.
- Chest stealers with a long delay between the items look like a person.
- Cheats that really press sneak at the edge look the same as a person sneaking, so they aren't flagged.
- Pathfinders with smooth turns are flagged, but often late. On some routes they still got to the end of the course.
- Killaura against targets that jump, or that move straight towards or away from the attacker, is only flagged if it
  hits the exact center on both axes.
- Killaura with noise in its aim is flagged less against targets that move randomly, or when both players move. It still
  deals damage there.
- An auto walk that only holds the forward key looks the same as a person holding it, so it isn't flagged.
- Trigger bots send the same inputs a good player would, so they aren't flagged.
- Jump resets are only flagged if they work almost every time. With a lower chance they look like a good player.
- Cheats that place obsidian around the player ("Surround") aren't flagged.
- Crystal auras that turn slowly or click later than they turn aren't flagged, unless they go through walls.
- Elytra cheats, and vehicle cheats other than reach and the horse jump, weren't tested.

## Upgrading

The plugin is called `GrimBNHS` now, so its settings are in `plugins/GrimBNHS`. Copy your old `plugins/GrimAC` folder there
to keep them, and remove the old jar.

The main command is `/grimbnhs`. `/grim` and `/grimac` still work, permissions and the plugin API are the same, and other
plugins still find it as `GrimAC`.

## About Grim

GrimAC is an open source Minecraft anticheat designed to support the latest versions of Minecraft.
It currently supports Minecraft versions 1.8–26.3. Geyser players are fully exempt from the anticheat to prevent false positives.
This project is considered feature-complete for the 2.0 (open-source) branch. If you would like a bug fix or enhancement and cannot sponsor the work, pull requests are welcome.
A premium version is planned, which will offer additional subscription-based paid checks, such as heuristics.

## Downloads

Get the Bukkit jar from the [latest release](https://github.com/JokiiiBoy/Grim-but-not-hs/releases/latest). There is no
prebuilt Fabric jar, [compile it](#compiling-from-source) if you need one. The builds on
[Modrinth](https://modrinth.com/plugin/grimac) are the original Grim, without the changes above.

Version 2.3.85 isn't released yet. Until then, `FastPlace`, `MultiActionsH`, `MultiActionsI`, `WallPlace`, `WallBreak`,
`CrystalPlace`, `LagReach`, `KnockbackJump`, the vehicle reach check and the less strict `AimMoveFix` are only in the source
code, so you have to [compile it](#compiling-from-source) to get them.

## Requirements & Installation

- Java 17 or higher. *For more details, see [Updating-to-Java-17](https://github.com/GrimAnticheat/Grim/wiki/Updating-to-Java-17).*
- A Spigot, Paper, Folia, or Fabric server environment. *For more details, see [Supported-environments](https://github.com/GrimAnticheat/Grim/wiki/Supported-environments).*

If you use a proxy such as Velocity or BungeeCord:
- If you use Geyser, Floodgate must be installed on the backend server (where Grim is) so Grim can access the Floodgate API.
- If you use ViaVersion, it must be installed on the backend server (where Grim is) ONLY.
  Grim does not support having ViaVersion installed on the proxy, even if it is also installed on the backend.

## Resources

These belong to the original Grim. Please don't report problems with this fork to them.

- For documentation and examples visit the [Wiki](https://github.com/GrimAnticheat/Grim/wiki).
- For answers to commonly asked questions visit the [FAQ](https://github.com/GrimAnticheat/Grim/wiki/FAQ).
- For community support and project discussion join our [Discord](https://discord.grim.ac).

## Pull Requests

See [Contributing](CONTRIBUTING.md) for more information about contributing and what our guidelines
are.

## Developer Plugin API

Grim's plugin API allows you to integrate Grim into your own plugins. Visit
the [plugin API repository](https://github.com/GrimAnticheat/GrimAPI) for the source code and more
information.

## Compiling From Source

1. `git clone https://github.com/JokiiiBoy/Grim-but-not-hs.git`
2. `cd Grim-but-not-hs`
3. `./gradlew build`
4. The final jars will compile into the `<platform>/build/libs` folders

## Grim Supremacy

What makes Grim stand out against other anticheats?

### Movement Simulation Engine

* We have a 1:1 replication of the player's possible movements
    * This covers everything from basic walking, swimming, knockback, cobwebs, to bubble columns
    * It even covers riding entities from boats to pigs to striders
* Built upon covering edge cases to confirm accuracy
* 1.13+ clients on 1.13+ servers, 1.12- clients on 1.13+ servers, 1.13+ clients on 1.12- servers,
  and 1.12- clients on 1.12- servers are all supported regardless of the large technical changes
  between these versions.
* The order of collisions depends on the client version and is correct
* Accounts for minor bounding box differences between versions, for example:
    * Single glass panes will be a + shape for 1.7-1.8 players and * for 1.9+ players
    * 1.13+ clients on 1.8 servers see the + glass pane hitbox due to ViaVersion
    * Many other blocks have this extreme attention to detail.
    * Waterlogged blocks do not exist for 1.12 or below players
    * Blocks that do not exist in the client's version use ViaVersion's replacement block
    * Block data that cannot be translated to previous versions is replaced correctly
    * All vanilla collision boxes have been implemented

### Fully asynchronous and multithreaded design

* All movement checks and the overwhelming majority of listeners run on the Netty thread
* The anticheat can scale to many hundreds of players, if not more
* Thread safety is carefully thought out
* The next core allows for this design

### Full world replication

* The anticheat keeps a replica of the world for each player
* The replica is created by listening to chunk data packets, block places, and block changes
* On all versions, chunks are compressed to 16-64 kb per chunk using palettes
* Using this cache, the anticheat can safely access the world state
* Per player, the cache allows for multithreaded design
* Sending players fake blocks with packets is safe and does not lead to falses
* The world is recreated for each player to allow lag compensation
* Client sided blocks cause no issues with packet based blocks. Block glitching does not false the
  anticheat.

### Latency compensation

* World changes are queued until they reach the player
* This means breaking blocks under a player does not false the anticheat
* Everything from flying status to movement speed will be latency compensated

### Inventory compensation

* The player's inventory is tracked to prevent ghost blocks at high latency, and other errors

### Secure by design, not obscurity

* All systems are designed to be highly secure and mathematically impossible to bypass
* For example, the prediction engine knows all possible movements and cannot be bypassed

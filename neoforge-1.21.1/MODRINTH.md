# Bounty Hunting

**Put a price on another player's head. The world watches for them, and whoever takes them down collects.**

Bounty Hunting turns grudges into contracts. Anyone can post a reward in items on another player, and from that moment every careless move the target makes is reported to the whole server. There's no jail and no exile: the hunt ends the way hunts should, with the target dead and the hunter paid.

## Posting a bounty

- **`/bounty`** opens the board: every open bounty, its reward and its trail.
- **`/bounty place <player>`** posts one. What you offer has to be in your inventory, and it's taken when the bounty goes up, so every reward on the board is real.
- The owner can **raise the reward** at any time (`/bounty modify`), and the server hears about it every time the price goes up.
- With Warmod installed, a bounty can also be posted **on behalf of a nation or a faction** you lead (`/bounty place <player> nation <name>`).
- The owner can **cancel** it at any time, and everything goes back to whoever put it up.

## The hunt

The target gets **spotted** whenever they draw attention. Each sighting is announced with coordinates:

- seen by another player within 48 blocks, or by a villager within 16 blocks with line of sight;
- entering a nation's land;
- lighting TNT or an End portal, summoning a boss, or blowing up a bed, a respawn anchor or an End crystal;
- killing a player.

Every sighting also puts the target **in combat** through Warmod's combat tag. While tagged, they **glow** and show up on **Dynmap**, and logging out kills them. When the tag runs out, they go back into the shadows until the next mistake.

From the board, hunters can take a **trail compass** that points to the last sighting, and read the full sighting log.

## Collecting

- If **another player** kills the target, the bounty is claimed in that player's name and they collect the reward from the board.
- If the target dies to the **environment** (a fall, lava, mobs…), the bounty stays open. The price is for a hunter, not for bad luck.
- With Character Creator installed, death already costs the character a life, so Bounty Hunting adds no punishment of its own.

## Fair play

- **No bounties during war.** A player whose nation is at war can't have a price put on their head, and open bounties are withdrawn when a war starts: that fight belongs to Warmod.
- **No bounties on new characters.** With Character Creator installed, a character that still has its new-character protection can't be targeted.

## Requirements

- Minecraft **1.21.1**
- **NeoForge** 21.1 or newer

Optional, used when present:
- **Warmod**: combat tag, nation and faction bounties, and the war rules.
- **Dynmap**: tagged targets on the web map.
- **Character Creator**: protection for new characters.

Licensed MIT.

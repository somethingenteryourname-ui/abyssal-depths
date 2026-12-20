# Abyssal Depths

A Fabric mod for Minecraft **1.21.11** that turns the oceans into real oceans.

- **The world goes down to y -512** instead of -64, with bedrock and a lava sea at the very bottom.
- **Much bigger caves** all the way down, plus huge abyssal caverns between about -100 and -490, with more ores spread over the extra depth.
- **Oceans like a real ocean.** Shallow coasts drop down a continental slope to an abyssal plain hundreds of blocks deep, with trenches near y -445. Kelp and seagrass only grow where light reaches. The deep floor has glow lichen, sea pickles, hydrothermal vents and whale-fall skeletons.
- **A whole deep-sea food chain:** Lanternfish (schools that glow), Jellyfish (3 colours, they sting), Anglerfish, Gulper Eel, Giant Isopod, Dumbo Octopus, Vampire Squid, Manta Ray, Abyssal Shark and Hadal Snailfish. Each lives at its own depth.
- **Massive sea monsters** roam the abyss: the **Megalodon** (280 health), the **Kraken** (420) and the **Leviathan** (650, a huge serpent with a long body).
- **Boss structures** on the sea floor. Each boss sleeps in its arena until you come close, then wakes up with a roar and a boss bar. It gets more dangerous at 2/3 and 1/3 health. If everyone leaves, it heals and goes back to sleep.

| Structure | Where | Boss | Health |
|---|---|---|---|
| Sunken Citadel | shallower oceans | Drowned Warlord (calls drowned, throws tridents) | 450 |
| Bone Reef | deep oceans | Megalodon Alpha (summons sharks) | 700 |
| Kraken's Grotto | deep oceans | Kraken Matriarch (whirlpools, ink) | 900 |
| Leviathan's Sanctum | deep oceans | Elder Leviathan (summons sharks and eels) | 1024, with a tough hide |

  The structures also have loot chests. Abyssal Ruins are smaller ruins with loot and no boss, found all over the sea floor.

- **Loot:** the Crown of the Drowned Warlord gives Conduit Power under water. The Megalodon Tooth Sword is stronger than netherite. Abyssal Hearts craft Abyssal Pearls (10 minutes of Water Breathing and Night Vision). You also get Megalodon Teeth, Kraken Ink and Leviathan Scales.
- **Ocean monuments** sit on the new deep floor. Strongholds and trial chambers keep their usual depth, but under a deep ocean they move down into the rock below the sea floor, so they never float or flood.

## Using it on your survival world

The mod changes **only chunks you have never been to**:

- **New world:** the whole world is deep.
- **World you already played:** everything you explored stays exactly as it was, your builds included. Under those old areas the mod adds solid deepslate (with some ores) from the old bottom at -64 down to the new bedrock at -512. The old bedrock layer at -64 becomes normal rock, so you can dig further down from your base. There are never holes. Unexplored places generate the new way, so where an old shallow ocean meets a new deep one there can be a tall underwater cliff.

**Make a backup of your world before adding the mod.** Once a world has been played with the mod, keep the mod installed. Removing it later would cut off everything below y -64.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) 0.18.2 or newer for Minecraft 1.21.11.
2. Put `abyssal-depths-1.0.0.jar` and [Fabric API](https://modrinth.com/mod/fabric-api) in your `mods` folder.
3. On a server, the server **and** every player need the mod.

## Good to know

- The world is 832 blocks tall instead of 384, so new chunks take longer to generate and use more memory. Give Minecraft at least 4 GB of RAM. A render distance of 12 or less is a good idea.
- Don't use it with superflat worlds, or with other mods that change the overworld's height or terrain shape.
- Summon any creature with `/summon abyssaldepths:<name>`, for example `megalodon`, `kraken_matriarch` or `elder_leviathan`. Spawn eggs are in the Abyssal Depths creative tab.

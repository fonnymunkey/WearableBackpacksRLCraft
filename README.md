# Wearable Backpacks: RLCraft Edition (Forge 1.20.1)

A Forge 1.20.1 port of [fonnymunkey's **Wearable Backpacks: RLCraft Edition**][RLE] (1.12.2),
which is itself a fork of [copygirl's **Wearable Backpacks**][WB]. It aims to play
exactly like the 1.12.2 version.

- Mod id `wearablebackpacks`, version `1.0.4`, Minecraft 1.20.1, Forge 47+
- Needs Curios 5.14+
- Jar: `WearableBackpacks-RLCraft-1.20.1-<version>.jar`

Backpacks are portable, wearable chests. There's only one at a time, it has to be placed down to be
opened, and it's worn on your back where other players can get into it.

## How it works

- **Craft** a backpack from leather, a gold ingot and wool (same recipe as 1.12.2).
- **Place** it by right clicking the top of a block, then right click it to open it.
- **Wear** it by breaking the placed backpack while sneaking. It goes in the Curios **back** slot,
  so your chest armor and body slot stay free (1.12.2: the Baubles body slot).
- **Take it off** by sneaking and right clicking the ground with an empty hand.
- **Share** it: other players can open your backpack by right clicking your back.
- **Die** and the backpack places itself down near where you died, contents and all, and can't be
  blown up for the first half second.
- **Dye** it like leather armor, and wash the dye off in a water cauldron.
- **Mobs** (zombies, skeletons, zombified piglins, husks and strays by default) can spawn wearing
  backpacks filled from the `wearablebackpacks:backpack/default` loot table. Backpacks dropped by mobs
  despawn after 5 minutes with no player nearby.
- **Encumbered**: wearing a backpack gives you the Encumbered effect (see below), like 1.12.2.

## Differences from 1.12.2

- Curios **back** slot instead of the Baubles body slot, so a worn backpack no longer blocks other
  body items. Any item Curios allows in every slot (the `curios:curio` tag) also fits the back slot.
  The mod gives players that slot itself
  (`data/wearablebackpacks/curios/entities/backpack.json`).
- Settings are Forge configs. Gameplay is in `serverconfig/wearablebackpacks-server.toml` (per world,
  synced to players), the mob lists in `config/wearablebackpacks-common.toml`, and the glint setting in
  `config/wearablebackpacks-client.toml`. The defaults are the 1.12.2 RLCraft Edition's usual configured values.
- The two 1.12.2 list files (`wearablebackpacksentities.cfg`, `wearablebackpacksentitybackpacks.cfg`)
  are now the `entities` and `entityBackpacks` lists in the common config, with the same line formats.
  Entity IDs follow 1.20.1 (`zombie_pigman` is now `zombified_piglin`).
- **Encumbered** is this mod's own effect (`wearablebackpacks:encumbered`). In 1.12.2 the
  backpack usually applied RLMixins' Encumbered effect, which isn't available on 1.20.1. This is a new
  implementation with the same numbers per level: -5% movement speed, -10% mining speed, -15% attack
  speed and 0.005 exhaustion per tick. Its icon is new too. The worn effect can be changed or turned
  off with `potionEffectName` and `doPotionEffect`.
- The enchantment glint setting only turns the glint on or off (any value above 0 shows the normal
  glint), and Quark rune colors aren't used.
- The 1.12.2 custom in-game config screen is gone. Use the Forge config files, or a config screen mod
  like Configured.
- Deaths that another mod cancels (revive mods) leave the backpack on the player.

## For modpack makers

- Custom backpack size: item NBT `backpack:{size:[columns,rows]}` (up to 17 x 6).
- The mob loot table `wearablebackpacks:backpack/default` can be overridden with a datapack.
- Any living mob can be added to the `entities` list; its backpack is drawn on its back.
- Players wear the backpack in Curios' `back` slot only if Curios allows it there: keep
  `wearablebackpacks:backpack` in the `#curios:back` item tag and give players a back slot. Otherwise it's
  worn in the mod's own hidden slot (a warning in the log says so). Changes are in [CHANGELOG.md](CHANGELOG.md).

## Building

`./gradlew build` (Java 17). The jar ends up in `build/libs/`. Curios comes from
`https://maven.theillusivec4.top/`.

## Testing

Dev-only tests live in `src/gametest/` and are never packed into the release jar.

- `./gradlew runGameTestServer` runs 13 GameTests and exits non-zero if any fail. They cover:
  - placing from hand
  - opening and closing (lid users)
  - sneak-break to equip into the Curios back slot
  - sneak + right click to take it off
  - a full back slot
  - death placement, and keepInventory
  - opening from behind but not from the front
  - Encumbered
  - contents dropping if the backpack vanishes from the slot
  - explosion protection on death backpacks
  - crafting, dyeing and cauldron washing
  - mobs spawning with loot-filled backpacks
- `./gradlew runClientTest` needs a display (e.g. `xvfb-run -a ./gradlew runClientTest`). It builds a flat
  world with:
  - placed backpacks (one with its lid open)
  - zombies, a baby zombie and a skeleton wearing backpacks
  - the player wearing and holding one

  It saves screenshots to `run/screenshots/wbtest_*.png`, then quits.

## License

[MIT](LICENSE), like the original. Feel free to redistribute, include in modpacks, modify and fork.

## Credits

**Wearable Backpacks** by [copygirl](https://github.com/copygirl) and
[asiekierka](https://github.com/asiekierka), with
[InsomniaKitten](https://github.com/InsomniaKitten) and contributors including
[ChloeDawn](https://github.com/ChloeDawn), [IwoPlaza](https://github.com/iwoplaza),
[ichttt](https://github.com/ichttt), [GoblinBob](https://github.com/GoblinBob) and Diego Ramos.

**RLCraft Edition** by [fonnymunkey](https://github.com/fonnymunkey), with fixes by
[Nischhelm](https://github.com/Nischhelm). Source:
[fonnymunkey/WearableBackpacksRLCraft](https://github.com/fonnymunkey/WearableBackpacksRLCraft).

**Translations** (carried over from the original): German - Vexatos; Chinese - 3TUSK;
Dutch - TDarkShadow; Russian - kirill3345, dangranos, raspopov; Korean - tinywolf3;
Portuguese - wenlfs, eduardogomesv, DaDodger; Spanish - Dorzar; Italian - Insane-96;
Danish - Zerotiger; Slovenian - SFort; Polish - Pabilo8; Slovak - rufo123.

**Forge 1.20.1 port** by Flankrat.

The Encumbered effect's numbers come from RLMixins by fonnymunkey; the code and icon here are new.

[WB]: https://github.com/copygirl/WearableBackpacks
[RLE]: https://www.curseforge.com/minecraft/mc-mods/wearable-backpacks-rlcraft-edition

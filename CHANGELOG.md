# Changelog

## 1.0.4
- **Backpacks no longer get thrown out of the Curios back slot when you join again.** The mod put the
  backpack into the back slot directly, which skips Curios' own check. If a modpack's tags or slot rules
  don't allow the backpack there (for example a script that empties `#curios:back`), it sat in the slot
  anyway until the player logged out. On the next join Curios loaded the slot, rejected the backpack and
  moved it into the inventory, and its contents spilled on the ground. Now the backpack only goes into the
  back slot when Curios says it may (`CuriosApi.isStackValid`); otherwise it's worn in the mod's own
  hidden slot, like on mobs, and a warning in the log says the backpack isn't in `#curios:back`.

## 1.0.3
- Death placement keeps 1.12.2's spot; in water a placed backpack is waterlogged instead of deleting the
  water source.
- Backpacks placed on death in mid-air now visibly fall like sand (`wearablebackpacks:falling_backpack`)
  and turn into the placed backpack where they land. They can't be opened, hit or blown up while falling.
- New `voidBehavior` server config for a backpack with nothing below it: `FLOAT` (default, like 1.12.2),
  `BOTTOM` or `FALL`.
- Fixes from two code reviews:
  - placed backpacks mark their chunk as changed, so moved items are saved;
  - a cancelled placement no longer duplicates the backpack;
  - config reloads no longer race the server thread;
  - edited NBT (a huge or negative `Size`) can't crash the server or lose a backpack;
  - a BlockEntityTag on a worn backpack no longer strands its contents;
  - dropped stacks are no longer shared with the backpack's slots;
  - a worn backpack's screen closes when the backpack is swapped;
  - keepInventory and Curios' keepCurios agree;
  - loot isn't rolled at (0,0,0) when no player is involved;
  - players who start seeing an open worn backpack see it open;
  - mob conversions (skeleton to stray, zombie to drowned and the like) keep the worn backpack (a small
    mixin on `Mob.convertTo`);
  - keepInventory respawns keep the backpack's contents;
  - no viewing another player's backpack across dimensions;
  - an opened mob backpack can't despawn;
  - bad loot table IDs no longer crash opening a backpack;
  - creative equipping on mobs and swapping backpacks no longer crash or delete items;
  - capes show again after a backpack is taken off.

## 1.0.2
- Worn in Curios' own "back" slot instead of the body slot, so it no longer takes the slot that body items
  (cloaks, shields) use.

## 1.0.1
- Worn in the Curios "body" slot, like 1.12.2's Baubles body slot.

## 1.0.0
- Port of Wearable Backpacks: RLCraft Edition 3.2.8 (1.12.2) to Forge 1.20.1, worn in a Curios slot, with
  its own Encumbered effect, Forge configs, dev-only GameTests and a client screenshot harness.

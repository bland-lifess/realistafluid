# Realistic Fluids (Fabric, Minecraft 26.2)

Mass-conserving water and lava, viscous slow lava, evaporating puddles, shoreline foam, waterfall
spray, wobbling bubbles, new water/lava textures, and an in-game settings screen (Mod Menu).

**Status: written against the official Fabric 26.2 template and docs, but never compiled or launched.**
See "Verify first" below. Build it, and if something doesn't match 26.2 the compiler or Mixin will
name the exact line.

## Build

Requires JDK 25.

    ./gradlew build          # jar ends up in build/libs/
    ./gradlew runClient      # test in a dev client

`gradle.properties` holds the versions (copied from FabricMC/fabric-example-mod, branch 26.2).
Mod Menu is only needed to compile the settings entrypoint; set `modmenu_version=` (blank) to build
without it, or bump it to the newest build that supports 26.2.

## What it does

**Simulation (server side, `sim/FluidSimulator.java`)**
- Replaces vanilla's per-block fluid tick for `minecraft:water` and `minecraft:lava` through one
  mixin. No blocks or fluids are registered, so buckets, commands, other mods, entity physics and
  shader-pack block IDs behave as before.
- Each cell holds vanilla's 1..8 level. Sources and waterfall columns are infinite emitters (rivers
  stay continuous). All other fluid conserves volume: it falls, then equalises sideways.
- Water reaches 7 blocks like vanilla; overworld lava reaches 3 like vanilla but is thick
  (1 unit per step, 60 tick delay) and cools away; nether lava reaches 7, 24 tick delay.
- Unfed flowing water evaporates, so draining a source clears the area; sources never evaporate.
- Water touching lava, waterlogged blocks, and water beside waterloggable blocks (stairs, slabs,
  fences...) fall back to vanilla logic so obsidian/cobblestone and waterlogging still work.
- No recursion: at most 7 block reads per update, nothing runs for settled fluid.

**Visuals (client side)**
- `assets/minecraft/textures/block/water_*.png, lava_*.png`: generated, seamless, interpolated
  animated textures (water is near-white so biome tint still works).
- Particles (normal vanilla particle pipeline): shoreline foam, foam streaks on moving water,
  waterfall impact spray, seabed bubbles, wobbling bubbles that pop into foam at the surface,
  swelling lava bubbles. The vanilla bubble sprite is also replaced.

## Iris / shader packs

Because the vanilla blocks are untouched, packs still see `minecraft:water` and `minecraft:lava`
with their usual IDs and render them in their own water pass. The mod uses no raw OpenGL and no
custom render passes.

Mod Menu > Realistic Fluids > **Water visuals**:
- **Shader water** (default): when Iris reports an active shader pack, the mod draws none of its
  own foam/bubble/lava effects, so the pack's water owns the look. Without a pack, mod effects show.
- **Mod water**: the mod's effects are always drawn, even under a pack.

Limit: the water/lava *textures* are plain resource overrides, so they apply in both modes. Most
packs generate water procedurally and ignore them. The mod cannot make a pack stop rendering water
through its own program without hooking Iris internals.

## Config

`config/realisticfluids.json` (also editable in-game): tick delays, lava thickness
(`lavaMaxFlowPerStep`), evaporation, effect density/radius, per-effect toggles.
`waterTickDelay` is the main speed/cost knob (vanilla uses 5; default here is 2).

## Tools

- `tools/generate_textures.py` regenerates every texture (needs `pillow numpy`).
- `tools/sim_model.py` is a line-for-line Python model of the simulator. It checks termination,
  mass conservation, reach and evaporation in seconds without launching the game.

## Verify first (assumptions I could not check against 26.2 sources)

Checked against Fabric's 26.2 reference code: build files and versions, particle registration
(`ParticleProviderRegistry`, `FabricParticleTypes`), `Identifier`, `GameRules` package, screen API
(`GuiGraphicsExtractor`, `minecraft.gui.setScreen`), `ClientTickEvents`.

Inferred, most likely places for a compile error:
1. `FlowingFluidMixin`: `FlowingFluid#tick(ServerLevel, BlockPos, BlockState, FluidState)`.
2. `LavaFluidMixin`: `LavaFluid#getTickDelay(LevelReader)`.
3. Particle classes: `SingleQuadParticle` constructor, `getLayer()` / `Layer.TRANSLUCENT`,
   `ParticleProvider#createParticle(..., RandomSource)`, `setSpriteFromAge`.
4. Small vanilla calls: `FluidState#getHeight/getFlow`, `BlockState#blocksMotion`.
5. The Mod Menu version in `gradle.properties`.

## Known limits

- Minecraft stores only 8 levels per block, so this is a volume-conserving cellular model, not a
  true pressure solver. There is no upward flow (communicating vessels / U-tubes).
- Settling one source's 7-block spread takes ~2000 block writes (vanilla: ~110) because levels
  relax back and forth. Each write is a client chunk update. This is the real cost, not the CPU
  per update. Raise `waterTickDelay` if a server struggles.
- Foam/bubbles are camera-facing particles, not geometry. No wave displacement or refraction
  (that is what shader packs are for).
- Not tested in multiplayer or with other fluid-altering mods.

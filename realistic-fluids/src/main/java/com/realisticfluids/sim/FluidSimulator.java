package com.realisticfluids.sim;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

import com.realisticfluids.config.RealisticFluidsConfig;

/**
 * Replacement for vanilla's per-block fluid tick (hooked from FlowingFluidMixin).
 *
 * <h2>Model</h2>
 * Every fluid cell holds an integer amount 1..8 (vanilla's own "level" representation, so
 * the blocks, renderer, entity physics, buckets, commands and shader packs all keep working).
 * <ul>
 *   <li><b>Sources</b> and <b>supplied columns</b> (a flowing cell with the same fluid directly
 *       above it, i.e. a waterfall) are <i>emitters</i>: effectively full and never depleted.
 *       That keeps rivers and waterfalls continuous and cheap, exactly like vanilla.</li>
 *   <li>Everything else is <b>mass-conserving</b>. Fluid falls into the cell below until that
 *       cell is full, then equalises sideways: a cell hands units to a lower neighbour whenever
 *       the difference is at least {@code minDiff}. Water uses minDiff 2 (reach 7 blocks, like
 *       vanilla); overworld lava uses 3 (reach 3, like vanilla) and moves at most
 *       {@code lavaMaxFlowPerStep} units per update, which is what makes it thick.</li>
 *   <li>Flowing fluid that is no longer fed slowly evaporates (water) or cools (lava),
 *       so puddles and trails disappear without any global bookkeeping.</li>
 * </ul>
 * Each update reads at most 7 blocks and never recurses (vanilla runs a breadth-first slope
 * search up to 4 deep per update). Work only happens for cells that have a scheduled tick,
 * and a cell only schedules neighbours when something actually changed, so settled fluid
 * costs nothing.
 *
 * <h2>Compatibility</h2>
 * No blocks or fluids are registered. Anything this class does not fully understand
 * (waterlogged blocks, water next to waterloggable blocks, water touching lava) falls back to
 * vanilla by returning {@code false}, so vanilla's lava/water reactions, waterlogging, etc. are
 * untouched.
 */
public final class FluidSimulator {
	private static final int FULL = 8;

	private static final int BLOCKED = 0;
	private static final int OPEN = 1;
	private static final int FLOW = 2;
	private static final int SOURCE = 3;
	/** A non-LiquidBlock holding our fluid (waterlogged block, kelp...). Counts as a full, inert cell. */
	private static final int FIXED = 4;
	/** Holds a different fluid. We bail out to vanilla so its water/lava reactions run. */
	private static final int OTHER = 5;

	private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

	private FluidSimulator() {
	}

	/** Tick delay used for lava when the simulation is on (also used by LavaFluidMixin). */
	public static int lavaTickDelay(LevelReader level) {
		RealisticFluidsConfig cfg = RealisticFluidsConfig.get();
		if (level instanceof Level l && l.dimension() == Level.NETHER) {
			return cfg.lavaTickDelayNether;
		}
		return cfg.lavaTickDelayOverworld;
	}

	/**
	 * @return true if this tick was fully handled here and vanilla must be skipped.
	 */
	public static boolean tick(ServerLevel level, BlockPos pos, BlockState blockState, FluidState fluidState) {
		if (!(blockState.getBlock() instanceof LiquidBlock)) {
			return false; // waterlogged block etc.: vanilla
		}
		RealisticFluidsConfig cfg = RealisticFluidsConfig.get();
		Fluid type = fluidState.getType();
		if (type == Fluids.WATER || type == Fluids.FLOWING_WATER) {
			if (!cfg.simulateWater) return false;
			return new Run(level, pos, Fluids.WATER, Fluids.FLOWING_WATER, true, cfg).execute();
		}
		if (type == Fluids.LAVA || type == Fluids.FLOWING_LAVA) {
			if (!cfg.simulateLava) return false;
			return new Run(level, pos, Fluids.LAVA, Fluids.FLOWING_LAVA, false, cfg).execute();
		}
		return false; // modded fluids: not ours
	}

	// ------------------------------------------------------------------------------------------

	private static final class Cell {
		final BlockPos pos;
		final BlockState state;
		final int kind;
		final int mass;
		final boolean falling;
		final boolean waterloggable;

		int newMass;
		boolean newSource;
		boolean newFalling;
		boolean dirty;

		Cell(BlockPos pos, BlockState state, int kind, int mass, boolean falling, boolean waterloggable) {
			this.pos = pos;
			this.state = state;
			this.kind = kind;
			this.mass = mass;
			this.falling = falling;
			this.waterloggable = waterloggable;
			this.newMass = mass;
			this.newFalling = falling;
		}

		boolean isFluid() {
			return kind == FLOW || kind == SOURCE || kind == FIXED;
		}

		/** Can take more fluid right now (counting changes already planned this update). */
		boolean accepts() {
			return kind == OPEN || (kind == FLOW && newMass < FULL);
		}
	}

	private static final class Run {
		final ServerLevel level;
		final BlockPos pos;
		final FlowingFluid still;
		final FlowingFluid flowing;
		final boolean water;
		final RealisticFluidsConfig cfg;

		final int minDiff;
		final int maxFlow;
		final int maxFall;
		final int delay;
		/** Delay for waking neighbours: half of {@code delay}, so a change propagates faster than a cell re-ticks. */
		final int nbDelay;

		Cell c;
		Cell d;
		Cell u;
		final Cell[] side = new Cell[4];

		Run(ServerLevel level, BlockPos pos, FlowingFluid still, FlowingFluid flowing, boolean water, RealisticFluidsConfig cfg) {
			this.level = level;
			this.pos = pos;
			this.still = still;
			this.flowing = flowing;
			this.water = water;
			this.cfg = cfg;
			if (water) {
				minDiff = 2;
				maxFlow = FULL;
				maxFall = FULL;
				delay = cfg.waterTickDelay;
			} else {
				boolean nether = level.dimension() == Level.NETHER;
				minDiff = nether ? 2 : 3;
				maxFlow = cfg.lavaMaxFlowPerStep;
				maxFall = cfg.lavaMaxFallPerStep;
				delay = lavaTickDelay(level);
			}
			nbDelay = Math.max(1, delay / 2);
		}

		// ---- reading the world ----

		Cell read(BlockPos p) {
			BlockState s = level.getBlockState(p);
			FluidState fs = s.getFluidState();
			if (!fs.isEmpty()) {
				Fluid t = fs.getType();
				if (t == still || t == flowing) {
					if (s.getBlock() instanceof LiquidBlock) {
						if (fs.isSource()) {
							return new Cell(p, s, SOURCE, FULL, false, false);
						}
						return new Cell(p, s, FLOW, fs.getAmount(), fs.getValue(FlowingFluid.FALLING), false);
					}
					return new Cell(p, s, FIXED, FULL, false, false);
				}
				return new Cell(p, s, OTHER, 0, false, false);
			}
			if (s.isAir()) {
				return new Cell(p, s, OPEN, 0, false, false);
			}
			if (s.getBlock() instanceof LiquidBlockContainer) {
				// Waterloggable but not (yet) holding fluid: vanilla knows how to fill these.
				return new Cell(p, s, BLOCKED, 0, false, true);
			}
			if (canHoldFluid(s)) {
				return new Cell(p, s, OPEN, 0, false, false);
			}
			return new Cell(p, s, BLOCKED, 0, false, false);
		}

		/** Mirrors vanilla FlowingFluid.canHoldFluid for blocks that are not LiquidBlockContainers. */
		static boolean canHoldFluid(BlockState s) {
			Block b = s.getBlock();
			if (b instanceof DoorBlock
					|| s.is(BlockTags.SIGNS)
					|| s.is(Blocks.LADDER)
					|| s.is(Blocks.SUGAR_CANE)
					|| s.is(Blocks.BUBBLE_COLUMN)
					|| s.is(Blocks.NETHER_PORTAL)
					|| s.is(Blocks.END_PORTAL)
					|| s.is(Blocks.END_GATEWAY)
					|| s.is(Blocks.STRUCTURE_VOID)) {
				return false;
			}
			return !s.blocksMotion();
		}

		// ---- the update ----

		boolean execute() {
			c = read(pos);
			if (c.kind != FLOW && c.kind != SOURCE) {
				return false;
			}
			d = read(pos.below());
			u = read(pos.above());
			for (int i = 0; i < 4; i++) {
				side[i] = read(pos.relative(HORIZONTAL[i]));
			}

			// Let vanilla handle anything we don't model: lava<->water reactions, waterlogging.
			if (u.kind == OTHER || d.kind == OTHER) return false;
			for (Cell s : side) {
				if (s.kind == OTHER) return false;
			}
			if (water) {
				if (d.waterloggable) return false;
				for (Cell s : side) {
					if (s.waterloggable) return false;
				}
			}

			final boolean sourceCell = c.kind == SOURCE;
			final boolean supplied = u.kind == SOURCE || u.kind == FIXED || (u.kind == FLOW && u.mass > 0);
			final boolean emitter = sourceCell || supplied;

			// 1. Two adjacent sources over solid ground make a new source (water only, gamerule-gated).
			if (!sourceCell && water && level.getGameRules().get(GameRules.WATER_SOURCE_CONVERSION)) {
				int sources = 0;
				for (Cell s : side) {
					if (s.kind == SOURCE || s.kind == FIXED) sources++;
				}
				boolean ground = d.kind == SOURCE || d.kind == FIXED || d.state.isFaceSturdy(level, d.pos, Direction.UP);
				if (sources >= 2 && ground) {
					c.newSource = true;
					c.newMass = FULL;
					c.newFalling = false;
					c.dirty = true;
					finish(false);
					return true;
				}
			}

			int m = sourceCell ? FULL : c.mass;

			// 2. A flowing cell under the same fluid is a full falling column cell (vanilla behaviour).
			if (supplied && !sourceCell) {
				m = FULL;
				if (c.mass != FULL || !c.falling) {
					c.newMass = FULL;
					c.newFalling = true;
					c.dirty = true;
				}
			}

			// 3. Gravity.
			final boolean downWasOpen = d.accepts();
			if (m > 0 && downWasOpen) {
				int room = FULL - d.newMass;
				int t = emitter ? room : Math.min(m, room);
				t = Math.min(t, maxFall);
				if (t > 0) {
					d.newMass += t;
					d.newFalling = emitter || (m - t) > 0;
					d.dirty = true;
					if (!emitter) {
						m -= t;
						c.newMass = m;
						c.dirty = true;
					}
				}
			}

			// 4. Sideways equalisation, only once we can't fall any further. A column that is
			//    pouring into open space doesn't also spread sideways (matches vanilla waterfalls).
			if (m > 0 && !d.accepts() && !(emitter && downWasOpen)) {
				int start = level.getRandom().nextInt(4);
				for (int k = 0; k < 4; k++) {
					Cell s = side[(start + k) & 3];
					if (!s.accepts()) continue;
					int diff = m - s.newMass;
					if (diff < minDiff) continue;
					int t = emitter ? diff - (minDiff - 1) : (diff - (minDiff - 1) + 1) / 2;
					t = Math.min(t, maxFlow);
					if (!emitter) t = Math.min(t, m);
					if (t <= 0) continue;
					s.newMass += t;
					s.newFalling = false;
					s.dirty = true;
					if (!emitter) {
						m -= t;
						c.newMass = m;
						c.dirty = true;
					}
				}
			}

			if (anyDirty()) {
				finish(false);
				return true;
			}

			// 5. Nothing moved. Unsupported, unfed flowing fluid slowly dries up / cools.
			if (cfg.evaporation && !emitter && m > 0 && !fedFromSide(m)) {
				double chance = water ? cfg.evaporationChanceWater : cfg.evaporationChanceLava;
				int interval = water ? cfg.evaporationIntervalTicks : cfg.evaporationIntervalTicks * 5;
				if (level.getRandom().nextDouble() < chance) {
					c.newMass = m - 1;
					c.dirty = true;
					finish(true);
				} else {
					level.scheduleTick(pos, c.state.getFluidState().getType(), interval);
				}
			}
			return true;
		}

		boolean anyDirty() {
			if (c.dirty || d.dirty) return true;
			for (Cell s : side) {
				if (s.dirty) return true;
			}
			return false;
		}

		/** True if a side neighbour holds more than we do (or is a source) so we are still being fed. */
		boolean fedFromSide(int m) {
			for (Cell s : side) {
				if (s.kind == SOURCE || s.kind == FIXED) return true;
				if (s.kind == FLOW && s.mass > m) return true;
			}
			return false;
		}

		// ---- writing back ----

		void finish(boolean evaporationOnly) {
			apply(c);
			apply(d);
			for (Cell s : side) {
				apply(s);
			}
			if (evaporationOnly) {
				int interval = water ? cfg.evaporationIntervalTicks : cfg.evaporationIntervalTicks * 5;
				if (c.newMass > 0) {
					level.scheduleTick(pos, flowing, interval);
				}
				// Wake neighbours at the slow interval: one of them may just have become the new
				// highest cell and is now eligible to dry up. Without this, puddles get stranded.
				for (Direction dir : Direction.values()) {
					BlockPos np = pos.relative(dir);
					FluidState nfs = level.getFluidState(np);
					if (nfs.isEmpty()) continue;
					Fluid t = nfs.getType();
					if (t == still || t == flowing) {
						level.scheduleTick(np, t, interval);
					}
				}
				return;
			}
			notifyAround(c);
			notifyAround(d);
			for (Cell s : side) {
				notifyAround(s);
			}
		}

		void apply(Cell cell) {
			if (!cell.dirty) return;
			if (cell.newMass <= 0 && !cell.newSource) {
				level.setBlock(cell.pos, Blocks.AIR.defaultBlockState(), 3);
				return;
			}
			FluidState ns = cell.newSource
					? still.getSource(false)
					: flowing.getFlowing(Math.min(cell.newMass, FULL), cell.newFalling);
			boolean fresh = cell.kind == OPEN;
			if (fresh && !cell.state.isAir() && water) {
				// Same as vanilla: flowing water breaks (and drops) plants, torches, redstone...
				BlockEntity be = cell.state.hasBlockEntity() ? level.getBlockEntity(cell.pos) : null;
				Block.dropResources(cell.state, level, cell.pos, be);
			}
			boolean typeChanged = fresh || cell.newSource != (cell.kind == SOURCE);
			// Flag 3 (neighbour updates) only when a cell appears or becomes a source;
			// plain level changes only need to reach clients.
			level.setBlock(cell.pos, ns.createLegacyBlock(), typeChanged ? 3 : 2);
		}

		/** Schedule a tick on a changed cell and on any fluid next to it, so the change can propagate. */
		void notifyAround(Cell cell) {
			if (!cell.dirty) return;
			if (cell.newMass > 0 || cell.newSource) {
				FlowingFluid f = cell.newSource ? still : flowing;
				level.scheduleTick(cell.pos, f, delay);
			}
			for (Direction dir : Direction.values()) {
				BlockPos np = cell.pos.relative(dir);
				FluidState nfs = level.getFluidState(np);
				if (nfs.isEmpty()) continue;
				Fluid t = nfs.getType();
				if (t == still || t == flowing) {
					level.scheduleTick(np, t, nbDelay);
				}
			}
		}
	}
}

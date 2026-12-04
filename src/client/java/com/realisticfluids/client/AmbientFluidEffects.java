package com.realisticfluids.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

import com.realisticfluids.ModParticles;
import com.realisticfluids.config.RealisticFluidsConfig;

/**
 * Spawns shoreline foam, flowing-water streaks, waterfall spray, seabed bubbles and lava bubbles
 * around the player. Everything is a normal particle, so it goes through whatever pipeline the
 * game (and any shader pack) already uses for particles; no custom render passes, no raw GL.
 *
 * Cost is bounded by the "effect density" setting: a fixed number of random column scans and
 * random point probes per tick, all within a configurable radius of the player.
 */
public final class AmbientFluidEffects {
	private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

	private AmbientFluidEffects() {
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || mc.player == null || mc.isPaused()) return;

		RealisticFluidsConfig cfg = RealisticFluidsConfig.get();
		if (!cfg.visualsActive(IrisCompat.shaderPackActive())) return;
		if (!cfg.foam && !cfg.bubbles && !cfg.lavaEffects) return;

		RandomSource rnd = level.getRandom();
		int px = mc.player.getBlockX();
		int py = mc.player.getBlockY();
		int pz = mc.player.getBlockZ();
		int r = cfg.effectRadius;
		int vr = Math.max(6, r / 2);
		int samples = cfg.effectDensity.samplesPerTick;

		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos nb = new BlockPos.MutableBlockPos();

		// 1) Surface effects: scan a random column from above to find the first non-air block.
		for (int i = 0; i < samples; i++) {
			int x = px + rnd.nextInt(2 * r + 1) - r;
			int z = pz + rnd.nextInt(2 * r + 1) - r;
			for (int y = py + vr; y >= py - vr; y--) {
				pos.set(x, y, z);
				BlockState bs = level.getBlockState(pos);
				if (bs.isAir()) continue;
				FluidState fs = bs.getFluidState();
				if (!fs.isEmpty()) {
					if (fs.is(FluidTags.WATER)) {
						if (cfg.foam) waterSurface(level, pos, nb, fs, rnd);
					} else if (fs.is(FluidTags.LAVA)) {
						if (cfg.lavaEffects) lavaSurface(level, pos, fs, rnd);
					}
				}
				break;
			}
		}

		// 2) Cheap point probes for things that are not at the surface: waterfall impacts, seabed bubbles.
		int probes = samples * 4;
		for (int i = 0; i < probes; i++) {
			pos.set(px + rnd.nextInt(2 * r + 1) - r, py + rnd.nextInt(2 * vr + 1) - vr, pz + rnd.nextInt(2 * r + 1) - r);
			FluidState fs = level.getFluidState(pos);
			if (fs.isEmpty() || !fs.is(FluidTags.WATER)) continue;

			boolean falling = isFalling(fs);
			nb.setWithOffset(pos, Direction.DOWN);
			FluidState belowFs = level.getFluidState(nb);

			if (falling && cfg.foam) {
				boolean belowFalling = belowFs.is(FluidTags.WATER) && isFalling(belowFs);
				if (!belowFalling) {
					waterfallImpact(level, pos, nb, belowFs, rnd);
				}
			} else if (!falling && cfg.bubbles && belowFs.isEmpty() && rnd.nextFloat() < 0.04F) {
				// Resting on the bottom with water above us: release a bubble.
				BlockState below = level.getBlockState(nb);
				if (!below.isAir()) {
					nb.setWithOffset(pos, Direction.UP);
					if (level.getFluidState(nb).is(FluidTags.WATER)) {
						level.addParticle(ModParticles.BUBBLE,
								pos.getX() + 0.2D + rnd.nextDouble() * 0.6D, pos.getY() + 0.1D, pos.getZ() + 0.2D + rnd.nextDouble() * 0.6D,
								0.0D, 0.0D, 0.0D);
					}
				}
			}
		}
	}

	private static boolean isFalling(FluidState fs) {
		return fs.getType() instanceof FlowingFluid && !fs.isSource() && fs.getValue(FlowingFluid.FALLING);
	}

	private static void waterSurface(ClientLevel level, BlockPos pos, BlockPos.MutableBlockPos nb, FluidState fs, RandomSource rnd) {
		if (isFalling(fs)) return; // handled by the waterfall probes
		double surfaceY = pos.getY() + fs.getHeight(level, pos) + 0.01D;
		Vec3 flow = fs.getFlow(level, pos);

		// Shoreline: water touching a solid wall gets a rim of foam.
		Direction shore = null;
		int shoreSides = 0;
		for (Direction dir : HORIZONTAL) {
			nb.setWithOffset(pos, dir);
			BlockState ns = level.getBlockState(nb);
			if (ns.getFluidState().isEmpty() && ns.isFaceSturdy(level, nb, dir.getOpposite())) {
				shoreSides++;
				if (shore == null || rnd.nextInt(shoreSides) == 0) shore = dir;
			}
		}
		if (shore != null) {
			if (rnd.nextFloat() < 0.45F) {
				double ox = 0.5D + shore.getStepX() * 0.42D + (shore.getStepX() == 0 ? (rnd.nextDouble() - 0.5D) * 0.9D : (rnd.nextDouble() - 0.5D) * 0.12D);
				double oz = 0.5D + shore.getStepZ() * 0.42D + (shore.getStepZ() == 0 ? (rnd.nextDouble() - 0.5D) * 0.9D : (rnd.nextDouble() - 0.5D) * 0.12D);
				level.addParticle(ModParticles.FOAM, pos.getX() + ox, surfaceY, pos.getZ() + oz,
						flow.x * 0.04D, 0.0D, flow.z * 0.04D);
			}
			return;
		}

		// Moving water carries streaks of foam along with it.
		if (!fs.isSource() && flow.horizontalDistanceSqr() > 0.01D && rnd.nextFloat() < 0.25F) {
			level.addParticle(ModParticles.FOAM,
					pos.getX() + rnd.nextDouble(), surfaceY, pos.getZ() + rnd.nextDouble(),
					flow.x * 0.06D, 0.0D, flow.z * 0.06D);
		}
	}

	private static void waterfallImpact(ClientLevel level, BlockPos pos, BlockPos.MutableBlockPos below, FluidState belowFs, RandomSource rnd) {
		double y;
		if (belowFs.is(FluidTags.WATER)) {
			y = below.getY() + belowFs.getHeight(level, below) + 0.02D; // lands on a pool
		} else if (!level.getBlockState(below).isAir()) {
			y = pos.getY() + 0.05D; // lands on ground
		} else {
			return; // still falling through open air
		}
		int n = 1 + rnd.nextInt(3);
		for (int i = 0; i < n; i++) {
			level.addParticle(ModParticles.FOAM,
					pos.getX() + 0.5D + (rnd.nextDouble() - 0.5D) * 0.6D, y, pos.getZ() + 0.5D + (rnd.nextDouble() - 0.5D) * 0.6D,
					(rnd.nextDouble() - 0.5D) * 0.08D, 0.0D, (rnd.nextDouble() - 0.5D) * 0.08D);
		}
		if (rnd.nextFloat() < 0.5F) {
			level.addParticle(ModParticles.BUBBLE, pos.getX() + 0.5D, y - 0.1D, pos.getZ() + 0.5D, 0.0D, 0.0D, 0.0D);
		}
	}

	private static void lavaSurface(ClientLevel level, BlockPos pos, FluidState fs, RandomSource rnd) {
		if (rnd.nextFloat() < 0.06F) {
			double y = pos.getY() + fs.getHeight(level, pos) + 0.02D;
			level.addParticle(ModParticles.LAVA_BUBBLE,
					pos.getX() + 0.15D + rnd.nextDouble() * 0.7D, y, pos.getZ() + 0.15D + rnd.nextDouble() * 0.7D,
					0.0D, 0.0D, 0.0D);
		}
	}
}

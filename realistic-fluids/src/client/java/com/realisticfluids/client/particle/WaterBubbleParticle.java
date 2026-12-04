package com.realisticfluids.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.material.FluidState;

import com.realisticfluids.ModParticles;

/**
 * A rising air bubble: bigger bubbles rise faster, every bubble wobbles sideways, and when it
 * reaches the surface it pops into a little foam.
 */
public class WaterBubbleParticle extends SingleQuadParticle {
	private final float phase;
	private final float wobble;

	protected WaterBubbleParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
		super(level, x, y, z, sprites.first());
		this.gravity = 0.0F;
		this.friction = 1.0F;
		this.hasPhysics = false;
		// Mostly tiny bubbles, occasionally a big one.
		float r = this.random.nextFloat();
		this.quadSize = 0.025F + r * r * r * 0.11F;
		this.lifetime = 80 + this.random.nextInt(80);
		this.phase = this.random.nextFloat() * 6.2831855F;
		this.wobble = 0.004F + this.random.nextFloat() * 0.006F;
		this.xd = xd * 0.2D;
		this.yd = 0.02D + this.quadSize * 0.35D + Math.max(0.0D, yd) * 0.2D;
		this.zd = zd * 0.2D;
		this.setAlpha(0.9F);
	}

	@Override
	public void tick() {
		// Gentle sideways wobble, applied before the base class moves us.
		this.xd = Math.sin(this.age * 0.35F + this.phase) * this.wobble;
		this.zd = Math.cos(this.age * 0.29F + this.phase) * this.wobble;
		super.tick();
		if (this.removed) return;

		BlockPos bp = BlockPos.containing(this.x, this.y + 0.04, this.z);
		FluidState fs = this.level.getFluidState(bp);
		boolean inWater = fs.is(FluidTags.WATER) && (this.y + 0.04) < bp.getY() + fs.getHeight(this.level, bp);
		if (!inWater) {
			// Surface reached: pop.
			if (this.level.getFluidState(bp.below()).is(FluidTags.WATER)) {
				this.level.addParticle(ModParticles.FOAM, this.x, this.y, this.z, 0.0D, 0.0D, 0.0D);
			}
			this.remove();
		}
	}

	@Override
	protected SingleQuadParticle.Layer getLayer() {
		return SingleQuadParticle.Layer.TRANSLUCENT;
	}

	public static class Provider implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet sprites;

		public Provider(SpriteSet sprites) {
			this.sprites = sprites;
		}

		@Override
		public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
				double xd, double yd, double zd, RandomSource random) {
			return new WaterBubbleParticle(level, x, y, z, xd, yd, zd, this.sprites);
		}
	}
}

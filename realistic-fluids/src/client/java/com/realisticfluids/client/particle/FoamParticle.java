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

/**
 * A soft patch of foam that drifts with the current and only exists while it is floating over water.
 * Frames in particles/foam.json go from dense to broken-up as it ages.
 */
public class FoamParticle extends SingleQuadParticle {
	private final SpriteSet sprites;

	protected FoamParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
		super(level, x, y, z, sprites.first());
		this.sprites = sprites;
		this.xd = xd;
		this.yd = yd;
		this.zd = zd;
		this.gravity = 0.0F;
		this.friction = 0.97F;
		this.hasPhysics = false;
		this.quadSize = 0.09F + this.random.nextFloat() * 0.12F;
		this.lifetime = 50 + this.random.nextInt(70);
		this.setSpriteFromAge(sprites);
		this.setAlpha(0.0F);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.removed) return;
		this.setSpriteFromAge(this.sprites);

		float fadeIn = Math.min(1.0F, this.age / 8.0F);
		float fadeOut = Math.min(1.0F, (this.lifetime - this.age) / (this.lifetime * 0.35F));
		this.setAlpha(0.85F * fadeIn * fadeOut);

		// Foam only lives on water: vanish if we drifted over dry land or air.
		BlockPos below = BlockPos.containing(this.x, this.y - 0.05, this.z);
		if (!this.level.getFluidState(below).is(FluidTags.WATER)) {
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
			return new FoamParticle(level, x, y, z, xd, yd, zd, this.sprites);
		}
	}
}

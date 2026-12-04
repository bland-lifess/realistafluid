package com.realisticfluids.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;

/** A gas bubble that swells on the surface of lava, then bursts and flings a spark of lava. */
public class LavaBubbleParticle extends SingleQuadParticle {
	private final SpriteSet sprites;

	protected LavaBubbleParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
		super(level, x, y, z, sprites.first());
		this.sprites = sprites;
		this.gravity = 0.0F;
		this.friction = 0.9F;
		this.hasPhysics = false;
		this.quadSize = 0.10F + this.random.nextFloat() * 0.10F;
		this.lifetime = 24 + this.random.nextInt(24);
		this.xd = (this.random.nextDouble() - 0.5D) * 0.004D;
		this.zd = (this.random.nextDouble() - 0.5D) * 0.004D;
		this.setSpriteFromAge(sprites);
	}

	@Override
	public void tick() {
		if (this.age == this.lifetime - 1) {
			// The pop: a spark of lava and a wisp of smoke.
			for (int i = 0; i < 2; i++) {
				this.level.addParticle(ParticleTypes.LAVA, this.x, this.y, this.z, 0.0D, 0.0D, 0.0D);
			}
			this.level.addParticle(ParticleTypes.SMOKE, this.x, this.y + 0.05D, this.z, 0.0D, 0.02D, 0.0D);
		}
		super.tick();
		if (!this.removed) {
			this.setSpriteFromAge(this.sprites);
		}
	}

	/** Swells from a small blister to its full size over its lifetime. */
	@Override
	public float getQuadSize(float partialTicks) {
		float t = Math.min(1.0F, (this.age + partialTicks) / this.lifetime);
		return this.quadSize * (0.35F + 0.65F * t);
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
			return new LavaBubbleParticle(level, x, y, z, xd, yd, zd, this.sprites);
		}
	}
}

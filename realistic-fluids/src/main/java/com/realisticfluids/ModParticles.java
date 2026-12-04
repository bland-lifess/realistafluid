package com.realisticfluids;

import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/** Particle types. Textures live in assets/realisticfluids/particles/*.json. */
public final class ModParticles {
	public static final SimpleParticleType FOAM = FabricParticleTypes.simple();
	public static final SimpleParticleType BUBBLE = FabricParticleTypes.simple();
	public static final SimpleParticleType LAVA_BUBBLE = FabricParticleTypes.simple();

	private ModParticles() {
	}

	public static void register() {
		register("foam", FOAM);
		register("bubble", BUBBLE);
		register("lava_bubble", LAVA_BUBBLE);
	}

	private static void register(String name, SimpleParticleType type) {
		Registry.register(BuiltInRegistries.PARTICLE_TYPE, Identifier.fromNamespaceAndPath(RealisticFluids.MOD_ID, name), type);
	}
}

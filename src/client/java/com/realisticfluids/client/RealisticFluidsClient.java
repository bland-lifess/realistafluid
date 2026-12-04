package com.realisticfluids.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;

import com.realisticfluids.ModParticles;
import com.realisticfluids.client.particle.FoamParticle;
import com.realisticfluids.client.particle.LavaBubbleParticle;
import com.realisticfluids.client.particle.WaterBubbleParticle;

public class RealisticFluidsClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ParticleProviderRegistry.getInstance().register(ModParticles.FOAM, FoamParticle.Provider::new);
		ParticleProviderRegistry.getInstance().register(ModParticles.BUBBLE, WaterBubbleParticle.Provider::new);
		ParticleProviderRegistry.getInstance().register(ModParticles.LAVA_BUBBLE, LavaBubbleParticle.Provider::new);

		ClientTickEvents.END_CLIENT_TICK.register(AmbientFluidEffects::tick);
	}
}

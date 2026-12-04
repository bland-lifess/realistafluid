package com.realisticfluids;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.realisticfluids.config.RealisticFluidsConfig;

public class RealisticFluids implements ModInitializer {
	public static final String MOD_ID = "realisticfluids";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		RealisticFluidsConfig.load();
		ModParticles.register();
		LOGGER.info("Realistic Fluids loaded (water sim: {}, lava sim: {})",
				RealisticFluidsConfig.get().simulateWater, RealisticFluidsConfig.get().simulateLava);
	}
}

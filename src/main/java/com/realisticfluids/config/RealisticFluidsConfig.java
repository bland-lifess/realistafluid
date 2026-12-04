package com.realisticfluids.config;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import com.realisticfluids.RealisticFluids;

/** Plain JSON config at config/realisticfluids.json. Edited in-game through Mod Menu. */
public final class RealisticFluidsConfig {
	/** Who draws the water/lava "look" while a shader pack is running. */
	public enum VisualMode {
		/** A shader pack, if one is active, owns water visuals. The mod adds no foam/bubbles on top. */
		SHADER,
		/** The mod's foam, bubbles and lava effects are always drawn, even under a shader pack. */
		MOD
	}

	public enum EffectDensity {
		LOW(10), MEDIUM(24), HIGH(48);

		public final int samplesPerTick;

		EffectDensity(int samplesPerTick) {
			this.samplesPerTick = samplesPerTick;
		}
	}

	// ---- simulation (server side) ----
	public boolean simulateWater = true;
	public boolean simulateLava = true;
	/** Ticks between updates of one water cell. Vanilla: 5. Lower = faster spreading, more work while water moves. */
	public int waterTickDelay = 2;
	/** Vanilla: 30 overworld, 10 nether. */
	public int lavaTickDelayOverworld = 60;
	public int lavaTickDelayNether = 24;
	/** Max fluid units (of 8) lava can move into one neighbour per update. Lower = thicker lava. */
	public int lavaMaxFlowPerStep = 1;
	/** Max units lava falls per update. */
	public int lavaMaxFallPerStep = 3;
	/** Unsupported flowing fluid slowly dries up (water) or cools (lava). Sources never do. */
	public boolean evaporation = true;
	public int evaporationIntervalTicks = 20;
	public double evaporationChanceWater = 0.40;
	public double evaporationChanceLava = 0.30;

	// ---- visuals (client side) ----
	public VisualMode visualMode = VisualMode.SHADER;
	public EffectDensity effectDensity = EffectDensity.MEDIUM;
	public boolean foam = true;
	public boolean bubbles = true;
	public boolean lavaEffects = true;
	public int effectRadius = 20;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static volatile RealisticFluidsConfig instance = new RealisticFluidsConfig();

	public static RealisticFluidsConfig get() {
		return instance;
	}

	/** True if the mod should draw its own water/lava effects right now. */
	public boolean visualsActive(boolean shaderPackActive) {
		return visualMode == VisualMode.MOD || !shaderPackActive;
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("realisticfluids.json");
	}

	public static void load() {
		Path p = path();
		if (Files.exists(p)) {
			try (Reader r = Files.newBufferedReader(p)) {
				RealisticFluidsConfig loaded = GSON.fromJson(r, RealisticFluidsConfig.class);
				if (loaded != null) {
					loaded.sanitize();
					instance = loaded;
				}
			} catch (Exception e) {
				RealisticFluids.LOGGER.warn("Could not read {}; using defaults", p, e);
			}
		}
		save();
	}

	public static void save() {
		Path p = path();
		try {
			Files.createDirectories(p.getParent());
			try (Writer w = Files.newBufferedWriter(p)) {
				GSON.toJson(instance, w);
			}
		} catch (IOException e) {
			RealisticFluids.LOGGER.warn("Could not write {}", p, e);
		}
	}

	private void sanitize() {
		waterTickDelay = clamp(waterTickDelay, 1, 100);
		lavaTickDelayOverworld = clamp(lavaTickDelayOverworld, 1, 400);
		lavaTickDelayNether = clamp(lavaTickDelayNether, 1, 400);
		lavaMaxFlowPerStep = clamp(lavaMaxFlowPerStep, 1, 8);
		lavaMaxFallPerStep = clamp(lavaMaxFallPerStep, 1, 8);
		evaporationIntervalTicks = clamp(evaporationIntervalTicks, 5, 2000);
		evaporationChanceWater = Math.max(0.0, Math.min(1.0, evaporationChanceWater));
		evaporationChanceLava = Math.max(0.0, Math.min(1.0, evaporationChanceLava));
		effectRadius = clamp(effectRadius, 4, 48);
		if (visualMode == null) visualMode = VisualMode.SHADER;
		if (effectDensity == null) effectDensity = EffectDensity.MEDIUM;
	}

	private static int clamp(int v, int lo, int hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}

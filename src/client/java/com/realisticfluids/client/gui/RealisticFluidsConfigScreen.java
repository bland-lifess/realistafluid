package com.realisticfluids.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import com.realisticfluids.client.IrisCompat;
import com.realisticfluids.config.RealisticFluidsConfig;
import com.realisticfluids.config.RealisticFluidsConfig.EffectDensity;
import com.realisticfluids.config.RealisticFluidsConfig.VisualMode;

/**
 * Opened from Mod Menu. Plain vanilla widgets (buttons that cycle values), no config library needed.
 * Visual settings take effect immediately; simulation settings apply to the running world as well
 * (single player) and are saved to config/realisticfluids.json when this screen closes.
 */
public class RealisticFluidsConfigScreen extends Screen {
	private static final int COL_W = 150;
	private static final int ROW_H = 24;

	private final Screen parent;

	public RealisticFluidsConfigScreen(Screen parent) {
		super(Component.literal("Realistic Fluids"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		RealisticFluidsConfig cfg = RealisticFluidsConfig.get();
		int left = this.width / 2 - COL_W - 5;
		int right = this.width / 2 + 5;
		int y = 52;

		// Left column: how it looks.
		this.addRenderableWidget(Button.builder(visualModeLabel(cfg), b -> {
			cfg.visualMode = cfg.visualMode == VisualMode.SHADER ? VisualMode.MOD : VisualMode.SHADER;
			b.setMessage(visualModeLabel(cfg));
		}).bounds(left, y, COL_W, 20).build());

		this.addRenderableWidget(Button.builder(label("Effect density", cfg.effectDensity.name()), b -> {
			EffectDensity[] all = EffectDensity.values();
			cfg.effectDensity = all[(cfg.effectDensity.ordinal() + 1) % all.length];
			b.setMessage(label("Effect density", cfg.effectDensity.name()));
		}).bounds(left, y + ROW_H, COL_W, 20).build());

		this.addRenderableWidget(toggle(left, y + ROW_H * 2, "Foam", () -> cfg.foam, v -> cfg.foam = v));
		this.addRenderableWidget(toggle(left, y + ROW_H * 3, "Bubbles", () -> cfg.bubbles, v -> cfg.bubbles = v));
		this.addRenderableWidget(toggle(left, y + ROW_H * 4, "Lava effects", () -> cfg.lavaEffects, v -> cfg.lavaEffects = v));

		// Right column: how it behaves.
		this.addRenderableWidget(toggle(right, y, "Water simulation", () -> cfg.simulateWater, v -> cfg.simulateWater = v));
		this.addRenderableWidget(toggle(right, y + ROW_H, "Lava simulation", () -> cfg.simulateLava, v -> cfg.simulateLava = v));
		this.addRenderableWidget(toggle(right, y + ROW_H * 2, "Puddle evaporation", () -> cfg.evaporation, v -> cfg.evaporation = v));

		this.addRenderableWidget(Button.builder(Component.literal("Done"), b -> this.onClose())
				.bounds(this.width / 2 - 100, this.height - 28, 200, 20).build());
	}

	private static Component visualModeLabel(RealisticFluidsConfig cfg) {
		return label("Water visuals", cfg.visualMode == VisualMode.SHADER ? "Shader water" : "Mod water");
	}

	private static Component label(String name, String value) {
		return Component.literal(name + ": " + value);
	}

	private interface BoolGetter {
		boolean get();
	}

	private interface BoolSetter {
		void set(boolean v);
	}

	private static Button toggle(int x, int y, String name, BoolGetter getter, BoolSetter setter) {
		return Button.builder(label(name, getter.get() ? "ON" : "OFF"), b -> {
			setter.set(!getter.get());
			b.setMessage(label(name, getter.get() ? "ON" : "OFF"));
		}).bounds(x, y, COL_W, 20).build();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);

		centered(graphics, "Realistic Fluids", 16, 0xFFFFFFFF);
		centered(graphics, "Look", 40, 0xFFAAAAAA, this.width / 2 - COL_W / 2 - 5);
		centered(graphics, "Behaviour", 40, 0xFFAAAAAA, this.width / 2 + COL_W / 2 + 5);

		String shaderState = !IrisCompat.irisInstalled()
				? "Iris not installed"
				: (IrisCompat.shaderPackActive() ? "Iris shader pack: active" : "Iris installed, no shader pack active");
		int base = 52 + ROW_H * 5 + 8;
		centered(graphics, shaderState, base, 0xFF88CCFF);
		centered(graphics, "Shader water: an active shader pack draws all water effects.", base + 12, 0xFFAAAAAA);
		centered(graphics, "Mod water: foam, bubbles and lava effects are always drawn.", base + 24, 0xFFAAAAAA);
	}

	private void centered(GuiGraphicsExtractor g, String text, int y, int color) {
		centered(g, text, y, color, this.width / 2);
	}

	private void centered(GuiGraphicsExtractor g, String text, int y, int color, int cx) {
		g.text(this.font, text, cx - this.font.width(text) / 2, y, color, true);
	}

	@Override
	public void onClose() {
		RealisticFluidsConfig.save();
		this.minecraft.gui.setScreen(this.parent);
	}
}

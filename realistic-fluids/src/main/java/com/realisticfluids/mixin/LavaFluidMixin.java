package com.realisticfluids.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.material.LavaFluid;

import com.realisticfluids.config.RealisticFluidsConfig;
import com.realisticfluids.sim.FluidSimulator;

/** Makes every place vanilla schedules a lava tick use the (slower) configured delay. */
@Mixin(LavaFluid.class)
public abstract class LavaFluidMixin {
	@Inject(method = "getTickDelay", at = @At("HEAD"), cancellable = true)
	private void realisticfluids$tickDelay(LevelReader level, CallbackInfoReturnable<Integer> cir) {
		if (RealisticFluidsConfig.get().simulateLava) {
			cir.setReturnValue(FluidSimulator.lavaTickDelay(level));
		}
	}
}

package com.realisticfluids.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;

import com.realisticfluids.sim.FluidSimulator;

/**
 * The single hook into vanilla fluid physics: every scheduled fluid tick for water/lava is offered to
 * {@link FluidSimulator} first. If it returns true the vanilla algorithm is skipped for that tick.
 */
@Mixin(FlowingFluid.class)
public abstract class FlowingFluidMixin {
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void realisticfluids$tick(ServerLevel level, BlockPos pos, BlockState blockState, FluidState fluidState, CallbackInfo ci) {
		if (FluidSimulator.tick(level, pos, blockState, fluidState)) {
			ci.cancel();
		}
	}
}

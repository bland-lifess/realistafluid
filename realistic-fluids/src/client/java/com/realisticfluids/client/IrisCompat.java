package com.realisticfluids.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Detects whether an Iris shader pack is currently running, via reflection so Iris is never a
 * compile-time or load-time dependency. (IrisApi#isShaderPackInUse has been stable for years.)
 */
public final class IrisCompat {
	private static final boolean IRIS_PRESENT = FabricLoader.getInstance().isModLoaded("iris");
	private static MethodHandle inUse;
	private static boolean resolved;

	private IrisCompat() {
	}

	public static boolean irisInstalled() {
		return IRIS_PRESENT;
	}

	public static boolean shaderPackActive() {
		if (!IRIS_PRESENT) return false;
		if (!resolved) {
			resolved = true;
			try {
				Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
				Object instance = api.getMethod("getInstance").invoke(null);
				inUse = MethodHandles.publicLookup()
						.findVirtual(api, "isShaderPackInUse", MethodType.methodType(boolean.class))
						.bindTo(instance);
			} catch (Throwable t) {
				inUse = null;
			}
		}
		if (inUse == null) return false;
		try {
			return (boolean) inUse.invoke();
		} catch (Throwable t) {
			return false;
		}
	}
}

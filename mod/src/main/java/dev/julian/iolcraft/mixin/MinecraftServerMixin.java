package dev.julian.iolcraft.mixin;

import dev.julian.iolcraft.Offers;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every ~20 s refresh the offers shown above the IOL villagers. */
@Mixin(MinecraftServer.class)
public class MinecraftServerMixin {
	@Inject(method = "tickServer", at = @At("TAIL"))
	private void iolcraft$tick(BooleanSupplier hasTime, CallbackInfo ci) {
		Offers.tick((MinecraftServer) (Object) this);
	}
}

package dev.julian.iolcraft.mixin;

import dev.julian.iolcraft.Board;
import dev.julian.iolcraft.Halls;
import dev.julian.iolcraft.Monument;
import dev.julian.iolcraft.Offers;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Refresh villager offers (~20 s) and look for villages without an IOL hall (~10 s). */
@Mixin(MinecraftServer.class)
public class MinecraftServerMixin {
	@Inject(method = "tickServer", at = @At("TAIL"))
	private void iolcraft$tick(BooleanSupplier hasTime, CallbackInfo ci) {
		Offers.tick((MinecraftServer) (Object) this);
		dev.julian.iolcraft.Orders.tick((MinecraftServer) (Object) this);
		Halls.tick((MinecraftServer) (Object) this);
		Monument.tick((MinecraftServer) (Object) this);
		Board.tick((MinecraftServer) (Object) this);
	}
}

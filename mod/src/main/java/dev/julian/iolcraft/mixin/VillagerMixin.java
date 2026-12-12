package dev.julian.iolcraft.mixin;

import dev.julian.iolcraft.Offers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Right-click on an IOL agent villager: vanilla trade screen for sell offers, menu/line otherwise. */
@Mixin(Villager.class)
public class VillagerMixin {
	@Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
	private void iolcraft$interact(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		Villager self = (Villager) (Object) this;
		if (!(player instanceof ServerPlayer serverPlayer) || !Offers.isAgent(self)) {
			return;
		}
		if (hand != InteractionHand.MAIN_HAND) {
			cir.setReturnValue(InteractionResult.PASS);
			return;
		}
		if (Offers.interact(serverPlayer, self)) {
			cir.setReturnValue(InteractionResult.SUCCESS);
		}
	}
}

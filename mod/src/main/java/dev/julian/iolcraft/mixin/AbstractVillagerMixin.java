package dev.julian.iolcraft.mixin;

import dev.julian.iolcraft.Offers;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A vanilla trade with an IOL agent finished: send the limit order to IOL (and undo it if refused). */
@Mixin(AbstractVillager.class)
public class AbstractVillagerMixin {
	@Inject(method = "notifyTrade", at = @At("TAIL"))
	private void iolcraft$traded(MerchantOffer offer, CallbackInfo ci) {
		Object self = this;
		if (self instanceof Villager villager && Offers.isAgent(villager) && !villager.level().isClientSide()) {
			Offers.onTrade(villager, offer);
		}
	}
}

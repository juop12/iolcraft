package dev.julian.iolcraft.mixin;

import dev.julian.iolcraft.Certificates;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Certificates are papers, but no villager trade may take one as payment (e.g. "24 paper -> emerald"). */
@Mixin(MerchantOffer.class)
public class MerchantOfferMixin {
	@Inject(method = "satisfiedBy", at = @At("HEAD"), cancellable = true)
	private void iolcraft$noCertificates(ItemStack a, ItemStack b, CallbackInfoReturnable<Boolean> cir) {
		if (Certificates.isCertificate(a) || Certificates.isCertificate(b)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "take", at = @At("HEAD"), cancellable = true)
	private void iolcraft$noCertificatesTaken(ItemStack a, ItemStack b, CallbackInfoReturnable<Boolean> cir) {
		if (Certificates.isCertificate(a) || Certificates.isCertificate(b)) {
			cir.setReturnValue(false);
		}
	}
}

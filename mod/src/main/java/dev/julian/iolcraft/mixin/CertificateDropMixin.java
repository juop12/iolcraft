package dev.julian.iolcraft.mixin;

import dev.julian.iolcraft.Certificates;
import dev.julian.iolcraft.Vault;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Certificates can't be thrown or dropped (Q, dragging out of the inventory, dying): the item goes to
 * the player's Bóveda instead, where it can be taken back.
 */
@Mixin(ServerPlayer.class)
public class CertificateDropMixin {
	@Inject(method = "drop(Lnet/minecraft/world/item/ItemStack;ZLnet/minecraft/util/Prediction;)Lnet/minecraft/world/entity/item/ItemEntity;",
			at = @At("HEAD"), cancellable = true)
	private void iolcraft$keepCertificate(ItemStack stack, boolean throwRandomly, Prediction prediction,
			CallbackInfoReturnable<ItemEntity> cir) {
		if (!Certificates.isCertificate(stack)) {
			return;
		}
		ServerPlayer self = (ServerPlayer) (Object) this;
		if (Vault.Stash.add(self, stack)) {
			self.sendSystemMessage(Component.literal("Los certificados no se tiran: lo guardé en tu Bóveda IOL.")
					.withStyle(ChatFormatting.YELLOW));
			cir.setReturnValue(null);
		}
	}
}

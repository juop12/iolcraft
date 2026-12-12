package dev.julian.iolcraft.mixin;

import dev.julian.iolcraft.Vault;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Right-click on a gold block inside the Bóveda opens the vault menu (sneak keeps vanilla behaviour). */
@Mixin(ServerPlayerGameMode.class)
public class VaultBlockMixin {
	@Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
	private void iolcraft$vault(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand,
			BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
		if (player.isShiftKeyDown() || !(level instanceof ServerLevel server)
				|| !Vault.isVaultBlock(server, hit.getBlockPos(), level.getBlockState(hit.getBlockPos()))) {
			return;
		}
		if (hand == InteractionHand.MAIN_HAND) {
			Vault.openMenu(player);
		}
		cir.setReturnValue(InteractionResult.SUCCESS);
	}
}

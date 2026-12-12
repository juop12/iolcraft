package dev.julian.iolcraft.mixin;

import dev.julian.iolcraft.Terminal;
import dev.julian.iolcraft.Vault;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Vault lever (operators only) switches the orders mode. Right-click on a lodestone opens the Terminal IOL (sneak + click keeps vanilla behaviour). */
@Mixin(ServerPlayerGameMode.class)
public class ServerPlayerGameModeMixin {
	@Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
	private void iolcraft$terminal(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand,
			BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
		if (level instanceof ServerLevel server && Vault.isVaultLever(server, hit.getBlockPos(), level.getBlockState(hit.getBlockPos()))) {
			if (hand == InteractionHand.MAIN_HAND) {
				Vault.use(server, hit.getBlockPos(), player);
			}
			cir.setReturnValue(InteractionResult.SUCCESS);
			return;
		}
		if (level instanceof ServerLevel sl && level.getBlockState(hit.getBlockPos()).getBlock() == Blocks.BELL
				&& stack.getItem() == net.minecraft.world.item.Items.EMERALD) {
			if (hand == InteractionHand.MAIN_HAND) {
				dev.julian.iolcraft.Halls.forceBuild(sl, player, hit.getBlockPos());
			}
			cir.setReturnValue(InteractionResult.SUCCESS);
			return;
		}
		if (player.isShiftKeyDown() || level.getBlockState(hit.getBlockPos()).getBlock() != Blocks.LODESTONE) {
			return;
		}
		if (hand == InteractionHand.MAIN_HAND) {
			Terminal.open(player);
		}
		cir.setReturnValue(InteractionResult.SUCCESS);
	}
}

package dev.julian.iolcraft.mixin;

import dev.julian.iolcraft.Terminal;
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

/** Right-click on a lodestone opens the Terminal IOL (sneak + click keeps vanilla behaviour). */
@Mixin(ServerPlayerGameMode.class)
public class ServerPlayerGameModeMixin {
	@Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
	private void iolcraft$terminal(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand,
			BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
		if (player.isShiftKeyDown() || level.getBlockState(hit.getBlockPos()).getBlock() != Blocks.LODESTONE) {
			return;
		}
		if (hand == InteractionHand.MAIN_HAND) {
			Terminal.open(player);
		}
		cir.setReturnValue(InteractionResult.SUCCESS);
	}
}

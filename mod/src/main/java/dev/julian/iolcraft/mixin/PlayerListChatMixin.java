package dev.julian.iolcraft.mixin;

import dev.julian.iolcraft.VillagerChat;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every player chat message passes here: villagers within 6 blocks answer it. */
@Mixin(PlayerList.class)
public class PlayerListChatMixin {
	@Inject(
			method = "broadcastChatMessage(Lnet/minecraft/network/chat/PlayerChatMessage;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/network/chat/ChatType$Bound;)V",
			at = @At("HEAD"),
			cancellable = true)
	private void iolcraft$onPlayerChat(PlayerChatMessage message, ServerPlayer sender, ChatType.Bound chatType, CallbackInfo ci) {
		if (VillagerChat.onChat(sender, message.signedContent())) {
			ci.cancel(); // CONFIRMAR / CANCELAR answers are not broadcast
		}
	}
}

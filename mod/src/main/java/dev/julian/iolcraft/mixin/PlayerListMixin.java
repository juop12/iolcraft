package dev.julian.iolcraft.mixin;

import dev.julian.iolcraft.Building;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** First time a player joins a world: build the Edificio IOL in front of them. */
@Mixin(PlayerList.class)
public class PlayerListMixin {
	private static final String BUILT_TAG = "iolcraft_building_built";

	@Inject(method = "placeNewPlayer", at = @At("TAIL"))
	private void iolcraft$onJoin(Connection connection, ServerPlayer player, CommonListenerCookie cookie, CallbackInfo ci) {
		if (player.entityTags().contains(BUILT_TAG)) {
			return;
		}
		player.addTag(BUILT_TAG);
		Building.build(player);
	}
}

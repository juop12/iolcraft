package dev.julian.iolcraft.mixin;

import dev.julian.iolcraft.Building;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.storage.LevelResource;
import java.nio.file.Files;
import java.nio.file.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Once per WORLD (marker file in the save folder): build the Edificio IOL in front of the first player. */
@Mixin(PlayerList.class)
public class PlayerListMixin {
	private static final String BUILT_TAG = "iolcraft_building_built";

	@Inject(method = "placeNewPlayer", at = @At("TAIL"))
	private void iolcraft$onJoin(Connection connection, ServerPlayer player, CommonListenerCookie cookie, CallbackInfo ci) {
		Path marker = player.level().getServer().getWorldPath(LevelResource.ROOT).resolve("iolcraft_building_built");
		if (Files.exists(marker) || player.entityTags().contains(BUILT_TAG)) {
			return;
		}
		try {
			Files.writeString(marker, player.getName().getString());
		} catch (java.io.IOException e) {
			return; // can't remember it: don't risk building again on every join
		}
		player.addTag(BUILT_TAG);
		Building.build(player);
	}
}

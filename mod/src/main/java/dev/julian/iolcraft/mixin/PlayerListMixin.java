package dev.julian.iolcraft.mixin;

import dev.julian.iolcraft.IolCraft;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Runs on the (integrated) server when a player joins a world. */
@Mixin(PlayerList.class)
public class PlayerListMixin {
	private static final String FIRST_JOIN_DONE_TAG = "iolcraft_piston_given";

	@Inject(method = "placeNewPlayer", at = @At("TAIL"))
	private void iolcraft$onJoin(Connection connection, ServerPlayer player, CommonListenerCookie cookie, CallbackInfo ci) {
		player.sendSystemMessage(Component.literal("[IOL Craft] Welcome! Look in front of you."));

		// The tag is saved with the player, so this runs once per player per world.
		if (player.entityTags().contains(FIRST_JOIN_DONE_TAG)) {
			return;
		}
		iolcraft$placePiston(player);
		iolcraft$spawnChiquiThanos(player);
		player.addTag(FIRST_JOIN_DONE_TAG);
	}

	private static void iolcraft$placePiston(ServerPlayer player) {
		ServerLevel level = player.level();
		BlockPos pos = player.blockPosition().relative(player.getDirection(), 2);
		for (int i = 0; i < 3 && !level.getBlockState(pos).isAir(); i++) {
			pos = pos.above();
		}
		if (level.getBlockState(pos).isAir()) {
			level.setBlockAndUpdate(pos, Blocks.PISTON.defaultBlockState());
			IolCraft.LOGGER.info("[iolcraft] placed piston at {} for {}", pos, player.getName().getString());
		} else {
			IolCraft.LOGGER.warn("[iolcraft] no free spot for the piston near {}", pos);
		}
	}

	/**
	 * Spawns Chiqui Thanos 2 blocks to the player's right, facing the same way.
	 * It is a vanilla mannequin (player-shaped entity) wearing the skin at
	 * assets/iolcraft/textures/entity/chiqui_thanos.png, so no custom entity is needed.
	 * Uses the vanilla /summon command; its result (or error) goes to the game log.
	 */
	private static void iolcraft$spawnChiquiThanos(ServerPlayer player) {
		ServerLevel level = player.level();
		MinecraftServer server = level.getServer();
		Direction right = player.getDirection().getClockWise();
		Vec3 pos = player.position().add(right.getStepX() * 2, 0, right.getStepZ() * 2);
		String command = String.format(Locale.ROOT,
				"summon minecraft:mannequin %.2f %.2f %.2f {"
						+ "profile:{texture:\"iolcraft:entity/chiqui_thanos\"},"
						+ "CustomName:\"Chiqui Thanos\",CustomNameVisible:1b,"
						+ "hide_description:1b,Rotation:[%.1ff,0f]}",
				pos.x, pos.y, pos.z, player.getYRot());
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withLevel(level), command);
		IolCraft.LOGGER.info("[iolcraft] ran: {}", command);
	}
}

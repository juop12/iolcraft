package dev.julian.iolcraft;

import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;

/**
 * The Bóveda IOL: a secret vault under each hall. Its lever (a wall lever on gilded blackstone)
 * switches the backend's orders mode: ON = orders go to the IOL simulator, OFF = DEMO (validated,
 * never sent). Vanilla redstone lights the lamps around it. Only the world owner / operators can pull
 * it, and the backend additionally only accepts the change from its own machine.
 */
public final class Vault {
	private Vault() {}

	/** True for the vault's lever: a wall lever attached to gilded blackstone. */
	public static boolean isVaultLever(ServerLevel level, BlockPos pos, BlockState state) {
		if (state.getBlock() != Blocks.LEVER || state.getValue(FaceAttachedHorizontalDirectionalBlock.FACE) != AttachFace.WALL) {
			return false;
		}
		BlockPos attached = pos.relative(state.getValue(FaceAttachedHorizontalDirectionalBlock.FACING).getOpposite());
		return level.getBlockState(attached).is(Blocks.GILDED_BLACKSTONE);
	}

	private static boolean isOperator(MinecraftServer server, ServerPlayer player) {
		return server.isSingleplayerOwner(player.nameAndId()) || server.getPlayerList().isOp(player.nameAndId());
	}

	public static void use(ServerLevel level, BlockPos pos, ServerPlayer player) {
		MinecraftServer server = level.getServer();
		if (!isOperator(server, player)) {
			player.sendSystemMessage(Component.literal("Solo el dueño del mundo puede usar la palanca.").withStyle(ChatFormatting.RED));
			return;
		}
		BlockState state = level.getBlockState(pos);
		((LeverBlock) Blocks.LEVER).pull(state, level, pos, player);
		boolean simulator = level.getBlockState(pos).getValue(LeverBlock.POWERED);
		JsonObject body = new JsonObject();
		body.addProperty("player", player.getPlainTextName());
		body.addProperty("mode", simulator ? "simulator" : "off");
		BackendClient.post("/mode", body).whenComplete((result, error) -> server.execute(() -> {
			if (error != null || result == null || !result.has("mode")) {
				IolCraft.LOGGER.warn("[iolcraft] vault lever: backend refused the mode change", error);
				player.sendSystemMessage(Component.literal("La bóveda no responde: el modo no cambió.").withStyle(ChatFormatting.RED));
				setLever(level, pos, !simulator);
				return;
			}
			boolean nowSim = "simulator".equals(result.get("mode").getAsString());
			setLever(level, pos, nowSim);
			message(player, nowSim);
		}));
	}

	/** After a hall is built: put its lever where the backend's current mode is. */
	public static void sync(ServerLevel level, BlockPos pos) {
		MinecraftServer server = level.getServer();
		BackendClient.get("/mode").whenComplete((result, error) -> server.execute(() -> {
			if (error == null && result != null && result.has("mode")) {
				setLever(level, pos, "simulator".equals(result.get("mode").getAsString()));
			}
		}));
	}

	private static void setLever(ServerLevel level, BlockPos pos, boolean powered) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() == Blocks.LEVER && state.getValue(LeverBlock.POWERED) != powered) {
			((LeverBlock) Blocks.LEVER).pull(state, level, pos, null);
		}
	}

	private static void message(ServerPlayer player, boolean simulator) {
		player.sendSystemMessage(simulator
				? Component.literal("Modo SIMULADOR: las órdenes van al simulador de IOL.").withStyle(ChatFormatting.GOLD)
				: Component.literal("Modo DEMO: las órdenes se validan pero no se envían.").withStyle(ChatFormatting.AQUA));
	}
}

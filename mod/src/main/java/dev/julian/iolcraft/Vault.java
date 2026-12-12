package dev.julian.iolcraft;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;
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

	// ================================================================ Bóveda menu + stash

	/** The Bóveda "block": any gold block inside a vault (a gilded-blackstone lever block within 8). */
	public static boolean isVaultBlock(ServerLevel level, BlockPos pos, BlockState state) {
		if (!state.is(Blocks.GOLD_BLOCK)) {
			return false;
		}
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-8, -3, -8), pos.offset(8, 5, 8))) {
			if (level.getBlockState(p).is(Blocks.GILDED_BLACKSTONE)) {
				return true;
			}
		}
		return false;
	}

	/** Right-click on the Bóveda: portfolio, pending orders, stash and certificate recovery. */
	public static void openMenu(ServerPlayer player) {
		IolMenu menu = IolMenu.open(player, "Bóveda IOL");
		if (menu == null) {
			return;
		}
		menu.loading("Abriendo la bóveda...");
		MinecraftServer server = player.level().getServer();
		Orders.poll(server, player);
		BackendClient.get("/portfolio?player=" + BackendClient.q(player.getName().getString()))
				.whenComplete((result, error) -> server.execute(() -> {
					if (!menu.isOpenFor(player)) {
						return;
					}
					if (error != null) {
						player.closeContainer();
						Certificates.backendError(player, error);
						return;
					}
					render(player, menu, result, null);
				}));
	}

	private static void render(ServerPlayer player, IolMenu menu, JsonObject portfolio, String confirmId) {
		menu.clear();
		List<JsonObject> positions = new ArrayList<>();
		if (portfolio != null && portfolio.has("positions") && portfolio.get("positions").isJsonArray()) {
			for (JsonElement e : portfolio.getAsJsonArray("positions")) {
				if (e.isJsonObject()) {
					positions.add(e.getAsJsonObject());
				}
			}
		}
		// row 1: positions
		int slot = 0;
		for (JsonObject pos : positions) {
			if (slot > 8) {
				break;
			}
			String type = Certificates.str(pos, "instrument_type", "");
			menu.set(slot++, IolMenu.button(Terminal.icon(type), Certificates.str(pos, "name", Certificates.str(pos, "symbol", "?")),
					Certificates.typeColor(type), List.of(
							Certificates.gray(Certificates.typeLabel(type) + " · Cantidad: " + Certificates.str(pos, "quantity", "?")),
							Certificates.gray("Valor: $" + Certificates.money(pos, "value_ars") + " (" + Certificates.integer(pos, "value_emeralds", 0) + " esmeraldas)"))), null);
		}
		if (positions.isEmpty()) {
			menu.set(4, IolMenu.button(Items.PAPER, "Tu cartera está vacía", ChatFormatting.GRAY, List.of(
					Certificates.gray("Comprá en la Terminal o aceptá una oferta"))), null);
		}
		// row 2: pending orders (click twice to cancel)
		slot = 9;
		for (JsonObject order : Orders.pending(player)) {
			if (slot > 17) {
				break;
			}
			String id = Certificates.str(order, "id", "");
			boolean confirming = id.equals(confirmId);
			List<Component> lore = new ArrayList<>();
			lore.add(Certificates.gray("Cantidad: " + Certificates.str(order, "quantity", "?") + " · $" + Certificates.money(order, "price_ars")));
			lore.add(Certificates.gray("Vence en " + Orders.minutesLeft(order) + " min · puede no ejecutarse"));
			lore.add(Component.literal(confirming ? "Clic otra vez para CANCELAR" : "Clic para cancelar").withStyle(ChatFormatting.RED));
			menu.set(slot++, IolMenu.button(confirming ? Items.BARRIER : Items.CLOCK, "Orden pendiente: " + Orders.label(order),
					ChatFormatting.YELLOW, lore), () -> {
						if (confirming) {
							player.closeContainer();
							Orders.cancel(player, order);
						} else {
							render(player, menu, portfolio, id);
						}
					});
		}
		// row 3: stash (things that arrived with a full inventory) + recovery
		Stash stash = Stash.load(player);
		slot = 18;
		for (int i = 0; i < stash.certs.size() && slot <= 24; i++) {
			JsonObject c = stash.certs.get(i);
			int index = i;
			menu.set(slot++, IolMenu.button(Items.PAPER, "Guardado: " + Certificates.str(c, "symbol", "?") + " ×" + Certificates.str(c, "quantity", "1"),
					Certificates.typeColor(Certificates.str(c, "type", "")), List.of(Certificates.gray("Clic para llevarlo"))), () -> {
						Stash s = Stash.load(player);
						if (index >= s.certs.size() || player.getInventory().getFreeSlot() < 0) {
							player.sendSystemMessage(Component.literal("Liberá un lugar en el inventario.").withStyle(ChatFormatting.RED));
							return;
						}
						JsonObject taken = s.certs.remove(index);
						s.save(player);
						player.getInventory().add(Stash.toStack(taken));
						render(player, menu, portfolio, null);
					});
		}
		if (stash.emeralds > 0) {
			menu.set(25, IolMenu.button(Items.EMERALD, "Guardado: " + stash.emeralds + " esmeraldas", ChatFormatting.GREEN,
					List.of(Certificates.gray("Clic para llevarlas"))), () -> {
						Stash s = Stash.load(player);
						int n = s.emeralds;
						s.emeralds = 0;
						s.save(player);
						Certificates.applyDelta(player, n); // overflow goes back to the stash
						render(player, menu, portfolio, null);
					});
		}
		menu.set(26, IolMenu.button(Items.WRITABLE_BOOK, "Recuperar certificados", ChatFormatting.AQUA, List.of(
				Certificates.gray("Reemite los certificados de tu cartera"),
				Certificates.gray("que no tenés en el inventario ni en la bóveda"))), () -> {
					recover(player, positions);
					render(player, menu, portfolio, null);
				});
	}

	/** Re-issue certificates for positions the player holds in IOL but has no certificate for. */
	private static void recover(ServerPlayer player, List<JsonObject> positions) {
		Stash stash = Stash.load(player);
		int issued = 0;
		for (JsonObject pos : positions) {
			String symbol = Certificates.str(pos, "symbol", "");
			int held = Certificates.held(player.getInventory(), symbol) + Certificates.held(player.getEnderChestInventory(), symbol)
					+ stash.held(symbol);
			int missing = Certificates.integer(pos, "quantity", 0) - held;
			if (symbol.isEmpty() || missing <= 0) {
				continue;
			}
			CompoundTag extra = new CompoundTag();
			extra.putString("name", Certificates.str(pos, "name", symbol));
			extra.putString("price", "?");
			extra.putString("order", "recuperado");
			extra.putString("status", "recuperado en la Bóveda");
			Certificates.giveOrDrop(player, Certificates.make(symbol, Certificates.str(pos, "instrument_type", ""), missing, extra));
			issued += missing;
		}
		player.sendSystemMessage(Component.literal(issued > 0 ? "Recuperaste " + issued + " unidades en certificados."
				: "No te falta ningún certificado.").withStyle(issued > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY));
	}

	/** Per-player storage for what arrives with a full inventory (or a certificate someone tried to throw). */
	public static final class Stash {
		int emeralds;
		final List<JsonObject> certs = new ArrayList<>();

		private static Path file(ServerPlayer player) {
			return player.level().getServer().getWorldPath(LevelResource.ROOT).resolve("iolcraft_stash")
					.resolve(player.getStringUUID() + ".json");
		}

		static Stash load(ServerPlayer player) {
			Stash s = new Stash();
			try {
				JsonObject o = JsonParser.parseString(Files.readString(file(player))).getAsJsonObject();
				s.emeralds = Certificates.integer(o, "emeralds", 0);
				if (o.has("certs")) {
					for (JsonElement e : o.getAsJsonArray("certs")) {
						s.certs.add(e.getAsJsonObject());
					}
				}
			} catch (Exception e) {
				// empty stash
			}
			return s;
		}

		void save(ServerPlayer player) {
			JsonObject o = new JsonObject();
			o.addProperty("emeralds", emeralds);
			JsonArray arr = new JsonArray();
			certs.forEach(arr::add);
			o.add("certs", arr);
			try {
				Files.createDirectories(file(player).getParent());
				Files.writeString(file(player), o.toString());
			} catch (Exception e) {
				IolCraft.LOGGER.warn("[iolcraft] could not save the vault stash: {}", e.toString());
			}
		}

		int held(String symbol) {
			int n = 0;
			for (JsonObject c : certs) {
				if (symbol.equalsIgnoreCase(Certificates.str(c, "symbol", ""))) {
					n += Certificates.integer(c, "quantity", 0);
				}
			}
			return n;
		}

		/** Stores a certificate or emeralds; returns false for anything else. */
		public static boolean add(ServerPlayer player, ItemStack stack) {
			CompoundTag tag = Certificates.data(stack);
			if (tag == null && stack.getItem() != Items.EMERALD) {
				return false;
			}
			Stash s = load(player);
			if (tag != null) {
				for (int i = 0; i < stack.getCount(); i++) {
					JsonObject c = new JsonObject();
					c.addProperty("symbol", tag.getStringOr("symbol", "?"));
					c.addProperty("type", tag.getStringOr("type", ""));
					c.addProperty("quantity", tag.getIntOr("quantity", 1));
					c.addProperty("name", tag.getStringOr("name", ""));
					c.addProperty("price", tag.getStringOr("price", "?"));
					c.addProperty("purchase_price_ars", tag.getDoubleOr("purchase_price_ars", 0));
					c.addProperty("order", tag.getStringOr("order", "?"));
					c.addProperty("status", tag.getStringOr("status", "?"));
					s.certs.add(c);
				}
			} else {
				s.emeralds += stack.getCount();
			}
			s.save(player);
			return true;
		}

		static ItemStack toStack(JsonObject c) {
			CompoundTag extra = new CompoundTag();
			extra.putString("name", Certificates.str(c, "name", ""));
			extra.putString("price", Certificates.str(c, "price", "?"));
			double unit = c.has("purchase_price_ars") ? c.get("purchase_price_ars").getAsDouble() : 0;
			if (unit > 0) {
				extra.putDouble("purchase_price_ars", unit);
			}
			extra.putString("order", Certificates.str(c, "order", "?"));
			extra.putString("status", Certificates.str(c, "status", "?"));
			return Certificates.make(Certificates.str(c, "symbol", "?"), Certificates.str(c, "type", ""),
					Math.max(1, Certificates.integer(c, "quantity", 1)), extra);
		}
	}
}

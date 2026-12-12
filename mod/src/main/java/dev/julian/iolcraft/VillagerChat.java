package dev.julian.iolcraft;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

/**
 * Chat with villagers: a chat message from a player with a villager within 6 blocks goes to that
 * villager's agent (POST /chat). Typed CONFIRMAR / CANCELAR answer a pending order.
 */
public final class VillagerChat {
	private static final double RANGE = 6.0;

	/** A validated order waiting for the player's CONFIRMAR / CANCELAR. */
	private record PendingOrder(String orderId, int emeralds, String speaker) {}

	private static final Map<UUID, PendingOrder> PENDING = new ConcurrentHashMap<>();
	private static final Map<UUID, Boolean> BUSY = new ConcurrentHashMap<>();

	private VillagerChat() {}

	/**
	 * Called for every player chat message (any thread). Returns true if the message must NOT be
	 * broadcast (it was a CONFIRMAR / CANCELAR answer).
	 */
	public static boolean onChat(ServerPlayer player, String rawMessage) {
		String message = rawMessage.trim();
		MinecraftServer server = player.level().getServer();
		String upper = message.toUpperCase(Locale.ROOT);
		PendingOrder pending = PENDING.get(player.getUUID());

		if (pending != null && (upper.equals("CONFIRMAR") || upper.equals("CANCELAR"))) {
			if (upper.equals("CONFIRMAR")) {
				server.execute(() -> confirm(player, pending));
			} else {
				server.execute(() -> cancel(player, pending));
			}
			return true;
		}
		server.execute(() -> talk(player, message));
		return false;
	}

	// ---- talking ----

	private static void talk(ServerPlayer player, String message) {
		Optional<Villager> found = nearestVillager(player);
		if (found.isEmpty()) {
			return; // normal chat, nobody to talk to
		}
		Villager villager = found.get();
		String profession = professionId(villager);
		String speaker = "<[" + professionLabel(profession) + "] Aldeano> ";
		villager.getLookControl().setLookAt(player);

		if (BUSY.putIfAbsent(player.getUUID(), Boolean.TRUE) != null) {
			player.sendSystemMessage(Component.literal(speaker + "Esperá, todavía estoy pensando lo anterior...")
					.withStyle(ChatFormatting.GRAY));
			return;
		}
		player.sendSystemMessage(Component.literal("[" + professionLabel(profession) + "] pensando...")
				.withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));

		JsonObject body = new JsonObject();
		body.addProperty("player", player.getName().getString());
		body.addProperty("villager_id", villager.getStringUUID());
		body.addProperty("profession", profession);
		body.addProperty("message", message);
		body.addProperty("emeralds_in_inventory", countEmeralds(player.getInventory()));

		MinecraftServer server = player.level().getServer();
		BackendClient.post("/chat", body).whenComplete((response, error) -> server.execute(() -> {
			BUSY.remove(player.getUUID());
			if (error != null) {
				backendError(player, error);
				return;
			}
			say(player, speaker, str(response, "reply", "..."));
			JsonElement order = response.get("pending_order");
			if (order != null && order.isJsonObject()) {
				showPendingOrder(player, speaker, order.getAsJsonObject());
			}
		}));
	}

	private static void showPendingOrder(ServerPlayer player, String speaker, JsonObject order) {
		String orderId = str(order, "order_id", "");
		int emeralds = order.has("emeralds") ? order.get("emeralds").getAsInt() : 0;
		PENDING.put(player.getUUID(), new PendingOrder(orderId, emeralds, speaker));

		String side = "sell".equalsIgnoreCase(str(order, "side", "buy")) ? "VENTA" : "COMPRA";
		player.sendSystemMessage(Component.literal("===== Confirmación de operación =====").withStyle(ChatFormatting.GOLD));
		player.sendSystemMessage(Component.literal(side + ": " + str(order, "quantity", "?") + " × "
				+ typeLabel(str(order, "instrument_type", "")) + " " + str(order, "symbol", "?")
				+ " (" + str(order, "market", "") + ")").withStyle(ChatFormatting.YELLOW));
		player.sendSystemMessage(Component.literal("Precio: $" + money(order, "price_ars")
				+ "   Total: $" + money(order, "total_ars")
				+ "   = " + emeralds + " esmeraldas").withStyle(ChatFormatting.YELLOW));
		player.sendSystemMessage(Component.literal("Escribí CONFIRMAR o CANCELAR").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
	}

	// ---- confirm / cancel ----

	private static void confirm(ServerPlayer player, PendingOrder pending) {
		int have = countEmeralds(player.getInventory());
		if (have < pending.emeralds()) {
			player.sendSystemMessage(Component.literal(pending.speaker() + "Te faltan esmeraldas: necesitás "
					+ pending.emeralds() + " y tenés " + have + ".").withStyle(ChatFormatting.RED));
			return;
		}
		PENDING.remove(player.getUUID());
		player.sendSystemMessage(Component.literal("Enviando la orden a IOL...").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));

		JsonObject body = new JsonObject();
		body.addProperty("player", player.getName().getString());
		body.addProperty("order_id", pending.orderId());

		MinecraftServer server = player.level().getServer();
		BackendClient.post("/confirm", body).whenComplete((response, error) -> server.execute(() -> {
			if (error != null) {
				backendError(player, error);
				return;
			}
			say(player, pending.speaker(), str(response, "reply", ""));
			boolean ok = response.has("ok") && response.get("ok").getAsBoolean();
			if (!ok) {
				return;
			}
			int charged = response.has("emeralds_charged") ? response.get("emeralds_charged").getAsInt() : 0;
			removeEmeralds(player.getInventory(), charged);
			JsonElement cert = response.get("certificate");
			if (cert != null && cert.isJsonObject()) {
				giveCertificate(player, cert.getAsJsonObject());
			}
		}));
	}

	private static void cancel(ServerPlayer player, PendingOrder pending) {
		PENDING.remove(player.getUUID());
		JsonObject body = new JsonObject();
		body.addProperty("player", player.getName().getString());
		body.addProperty("order_id", pending.orderId());
		MinecraftServer server = player.level().getServer();
		BackendClient.post("/cancel", body).whenComplete((response, error) -> server.execute(() -> {
			if (error != null) {
				player.sendSystemMessage(Component.literal(pending.speaker() + "Operación cancelada (sin respuesta del backend).")
						.withStyle(ChatFormatting.GRAY));
				return;
			}
			say(player, pending.speaker(), str(response, "reply", "Operación cancelada."));
		}));
	}

	// ---- certificate item ----

	private static void giveCertificate(ServerPlayer player, JsonObject cert) {
		String type = str(cert, "instrument_type", "");
		String symbol = str(cert, "symbol", "?");
		String quantity = str(cert, "quantity", "?");

		ItemStack stack = new ItemStack(Items.PAPER);
		stack.set(DataComponents.CUSTOM_NAME, Component.literal("Certificado " + typeLabel(type) + " " + symbol + " ×" + quantity)
				.withStyle(typeColor(type)));
		List<Component> lore = new ArrayList<>();
		lore.add(loreLine("Tipo: " + typeLabel(type)));
		lore.add(loreLine("Cantidad: " + quantity));
		lore.add(loreLine("Precio de compra: $" + money(cert, "price_ars")));
		lore.add(loreLine("Orden IOL n° " + str(cert, "order_number", "?")));
		lore.add(loreLine("Estado: " + str(cert, "status", "?")));
		lore.add(loreLine("Simulador IOL (HackaIOL)"));
		stack.set(DataComponents.LORE, new ItemLore(lore));

		if (!player.getInventory().add(stack)) {
			ServerLevel level = player.level();
			level.addFreshEntity(new ItemEntity(level, player.getX(), player.getY(), player.getZ(), stack));
		}
	}

	private static Component loreLine(String text) {
		return Component.literal(text).withStyle(ChatFormatting.GRAY);
	}

	// ---- helpers ----

	private static Optional<Villager> nearestVillager(ServerPlayer player) {
		ServerLevel level = player.level();
		return level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(RANGE), Villager::isAlive)
				.stream()
				.filter(v -> v.distanceToSqr(player) <= RANGE * RANGE)
				.min(Comparator.comparingDouble(v -> v.distanceToSqr(player)));
	}

	private static String professionId(Villager villager) {
		return villager.getVillagerData().profession().unwrapKey()
				.map(key -> key.identifier().getPath())
				.orElse("none");
	}

	private static String professionLabel(String id) {
		return switch (id) {
			case "farmer" -> "Granjero";
			case "librarian" -> "Bibliotecario";
			case "armorer", "weaponsmith", "toolsmith" -> "Herrero";
			case "cartographer" -> "Cartógrafo";
			case "cleric" -> "Clérigo";
			case "nitwit" -> "Tonto";
			case "none" -> "Desempleado";
			default -> id.isEmpty() ? "Aldeano" : Character.toUpperCase(id.charAt(0)) + id.substring(1);
		};
	}

	private static String typeLabel(String type) {
		String t = type.toLowerCase(Locale.ROOT);
		if (t.contains("cedear")) return "CEDEAR";
		if (t.contains("bon") || t.contains("letra") || t.contains("bond")) return "Bono";
		if (t.contains("fci") || t.contains("fund") || t.contains("fondo")) return "FCI";
		if (t.contains("acc") || t.contains("stock") || t.contains("share")) return "Acción";
		return type.isEmpty() ? "Activo" : type;
	}

	private static ChatFormatting typeColor(String type) {
		return switch (typeLabel(type)) {
			case "CEDEAR" -> ChatFormatting.GOLD;
			case "Bono" -> ChatFormatting.AQUA;
			case "FCI" -> ChatFormatting.GREEN;
			default -> ChatFormatting.WHITE;
		};
	}

	private static int countEmeralds(Inventory inventory) {
		int count = 0;
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.getItem() == Items.EMERALD) {
				count += stack.getCount();
			}
		}
		return count;
	}

	private static void removeEmeralds(Inventory inventory, int amount) {
		int left = amount;
		for (int i = 0; i < inventory.getContainerSize() && left > 0; i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.getItem() == Items.EMERALD) {
				int take = Math.min(left, stack.getCount());
				inventory.removeItem(i, take);
				left -= take;
			}
		}
	}

	private static void say(ServerPlayer player, String speaker, String text) {
		if (text == null || text.isBlank()) {
			return;
		}
		MutableComponent line = Component.literal(speaker).withStyle(ChatFormatting.DARK_GREEN)
				.append(Component.literal(text).withStyle(ChatFormatting.GREEN));
		player.sendSystemMessage(line);
	}

	private static void backendError(ServerPlayer player, Throwable error) {
		Throwable cause = error.getCause() != null ? error.getCause() : error;
		IolCraft.LOGGER.warn("[iolcraft] backend call failed: {}", cause.toString());
		player.sendSystemMessage(Component.literal("No pude hablar con el backend de IOL Craft en " + IolConfig.backendUrl()
				+ " (" + cause.getClass().getSimpleName() + "). ¿Está corriendo? Configuralo en config/iolcraft.properties.")
				.withStyle(ChatFormatting.RED));
	}

	private static String str(JsonObject obj, String key, String fallback) {
		JsonElement e = obj.get(key);
		if (e == null || e.isJsonNull()) {
			return fallback;
		}
		if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber()) {
			double d = e.getAsDouble();
			return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
		}
		return e.isJsonPrimitive() ? e.getAsString() : e.toString();
	}

	private static String money(JsonObject obj, String key) {
		JsonElement e = obj.get(key);
		if (e == null || e.isJsonNull()) {
			return "?";
		}
		return String.format(Locale.forLanguageTag("es-AR"), "%,.2f", e.getAsDouble());
	}
}

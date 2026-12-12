package dev.julian.iolcraft;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.storage.LevelResource;

import static dev.julian.iolcraft.Certificates.integer;
import static dev.julian.iolcraft.Certificates.str;

/**
 * Pending limit orders (spec 3.3 "Después de aceptar"). Every 10 s, for each online player, ask the
 * backend for their orders. Settled ones (executed / cancelled / expired, not yet delivered) are settled
 * exactly once through POST /orders/settle (single-shot server side): the certificate or the emeralds
 * arrive by themselves, or what was reserved comes back. Pending ones show a countdown over the
 * villager that published the offer.
 */
public final class Orders {
	private static final int POLL_TICKS = 200; // 10 s

	/** Last known orders per player name. */
	private static final Map<String, List<JsonObject>> BY_PLAYER = new ConcurrentHashMap<>();
	private static final Set<String> IN_FLIGHT = ConcurrentHashMap.newKeySet();
	private static final Set<String> POLLING = ConcurrentHashMap.newKeySet();

	/**
	 * Orders placed from THIS world ("id|villager"), persisted in the world folder. Orders are looked up by player
	 * name, so another client using the same name (another machine, another world) would otherwise get its
	 * certificates delivered here without having paid: only orders this world placed are shown and settled.
	 */
	private static final Set<String> MINE = ConcurrentHashMap.newKeySet();
	private static Path mineFile;

	private static synchronized void loadMine(MinecraftServer server) {
		Path f = server.getWorldPath(LevelResource.ROOT).resolve("iolcraft_my_orders.txt");
		if (f.equals(mineFile)) {
			return;
		}
		mineFile = f;
		MINE.clear();
		try {
			if (Files.exists(f)) {
				for (String line : Files.readAllLines(f)) {
					if (!line.isBlank()) {
						MINE.add(line.strip());
					}
				}
			}
		} catch (IOException e) {
			IolCraft.LOGGER.warn("[iolcraft] could not read {}", f, e);
		}
	}

	public static synchronized void markMine(MinecraftServer server, String orderId, String villagerId) {
		if (orderId == null || orderId.isBlank()) {
			return;
		}
		loadMine(server);
		String key = orderId + "|" + villagerId;
		if (MINE.add(key)) {
			try {
				Files.writeString(mineFile, key + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
			} catch (IOException e) {
				IolCraft.LOGGER.warn("[iolcraft] could not record order {}", key, e);
			}
		}
	}

	private static boolean isMine(JsonObject order) {
		return MINE.contains(str(order, "id", "") + "|" + str(order, "villager_id", ""));
	}

	private Orders() {}

	public static void tick(MinecraftServer server) {
		if (server.getTickCount() % POLL_TICKS != 13) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			poll(server, player);
		}
		updateVillagerNames(server);
	}

	/** Fetch this player's orders now (also called right after accepting an offer). */
	public static void poll(MinecraftServer server, ServerPlayer player) {
		String name = player.getName().getString();
		if (!POLLING.add(name)) {
			return;
		}
		BackendClient.get("/orders?player=" + BackendClient.q(name)).whenComplete((result, error) -> server.execute(() -> {
			POLLING.remove(name);
			if (error != null || result == null || !result.has("orders") || !result.get("orders").isJsonArray()) {
				return;
			}
			loadMine(server);
			List<JsonObject> orders = new ArrayList<>();
			for (JsonElement e : result.getAsJsonArray("orders")) {
				if (e.isJsonObject() && isMine(e.getAsJsonObject())) {
					orders.add(e.getAsJsonObject());
				}
			}
			BY_PLAYER.put(name, orders);
			for (JsonObject order : orders) {
				String status = str(order, "status", "pending");
				boolean delivered = order.has("delivered") && order.get("delivered").getAsBoolean();
				if (!"pending".equals(status) && !delivered) {
					settle(server, player, order);
				}
			}
		}));
	}

	private static void settle(MinecraftServer server, ServerPlayer player, JsonObject order) {
		String id = str(order, "id", "");
		if (id.isEmpty() || !IN_FLIGHT.add(id)) {
			return;
		}
		JsonObject body = new JsonObject();
		body.addProperty("player", player.getName().getString());
		body.addProperty("order_id", id);
		BackendClient.post("/orders/settle", body).whenComplete((result, error) -> server.execute(() -> {
			IN_FLIGHT.remove(id);
			if (error != null || result == null || !(result.has("ok") && result.get("ok").getAsBoolean())) {
				return; // try again next poll; the backend only settles once
			}
			if (player.isRemoved()) {
				return; // backend marked it delivered; nothing to give to an offline player object
			}
			apply(player, order, result);
		}));
	}

	private static void apply(ServerPlayer player, JsonObject order, JsonObject result) {
		String action = str(result, "action", "");
		String status = str(order, "status", "");
		String what = str(order, "name", str(order, "symbol", "?"));
		int delta = integer(result, "emeralds_delta", 0);
		if (delta > 0) {
			Certificates.applyDelta(player, delta);
		}
		JsonElement cert = result.get("certificate");
		if (cert != null && cert.isJsonObject()) {
			Certificates.give(player, cert.getAsJsonObject());
		}
		JsonElement back = result.get("certificate_back");
		if (back != null && back.isJsonObject()) {
			Certificates.give(player, back.getAsJsonObject());
		}
		String text = switch (status) {
			case "executed" -> "Se ejecutó tu orden de " + what + ("emeralds".equals(action) ? ": cobraste " + delta + " esmeraldas." : ": tu Certificado llegó.");
			case "expired" -> "Venció tu orden de " + what + ": te devolví lo reservado.";
			case "cancelled" -> "Cancelaste tu orden de " + what + ": te devolví lo reservado.";
			default -> "Tu orden de " + what + " terminó (" + status + ").";
		};
		player.sendSystemMessage(Component.literal("[IOL] ").withStyle(ChatFormatting.DARK_GREEN)
				.append(Component.literal(text).withStyle("executed".equals(status) ? ChatFormatting.GREEN : ChatFormatting.YELLOW)));
		if ("executed".equals(status) && !str(order, "villager_id", "").isEmpty()) {
			Progression.onEvent(player, "offer_executed", str(order, "instrument_type", ""));
		}
	}

	// ---- pending orders: villager countdown and cancel ----

	/** The player's pending order placed through this villager, or null. */
	public static JsonObject pendingFrom(ServerPlayer player, UUID villager) {
		for (JsonObject o : BY_PLAYER.getOrDefault(player.getName().getString(), List.of())) {
			if ("pending".equals(str(o, "status", "")) && villager.toString().equals(str(o, "villager_id", ""))) {
				return o;
			}
		}
		return null;
	}

	/** All known pending orders of this player. */
	public static List<JsonObject> pending(ServerPlayer player) {
		List<JsonObject> out = new ArrayList<>();
		for (JsonObject o : BY_PLAYER.getOrDefault(player.getName().getString(), List.of())) {
			if ("pending".equals(str(o, "status", ""))) {
				out.add(o);
			}
		}
		return out;
	}

	/** Countdown label for a villager with any pending order, or null. */
	public static String countdownFor(UUID villager) {
		for (List<JsonObject> list : BY_PLAYER.values()) {
			for (JsonObject o : list) {
				if ("pending".equals(str(o, "status", "")) && villager.toString().equals(str(o, "villager_id", ""))) {
					return "Orden pendiente: " + label(o) + " · " + minutesLeft(o) + " min";
				}
			}
		}
		return null;
	}

	public static String label(JsonObject o) {
		// the villager's side is the opposite of the player's: player buys -> villager "Vendo"
		boolean playerBuys = "buy".equals(str(o, "side", ""));
		return (playerBuys ? "Vendo " : "Compro ") + str(o, "name", str(o, "symbol", "?"));
	}

	public static long minutesLeft(JsonObject o) {
		if (!o.has("expires_at") || o.get("expires_at").isJsonNull()) {
			return 0;
		}
		double expires;
		try {
			expires = o.get("expires_at").getAsDouble();
		} catch (RuntimeException e) {
			return 0;
		}
		long seconds = (long) (expires - System.currentTimeMillis() / 1000.0);
		return Math.max(0, (seconds + 59) / 60);
	}

	private static void updateVillagerNames(MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			for (Entity entity : level.getAllEntities()) {
				if (Offers.isAgent(entity)) {
					String label = countdownFor(entity.getUUID());
					if (label != null) {
						((Villager) entity).setCustomName(Component.literal(label).withStyle(ChatFormatting.YELLOW));
						entity.setCustomNameVisible(true);
					}
				}
			}
		}
	}

	public static void cancel(ServerPlayer player, JsonObject order) {
		MinecraftServer server = player.level().getServer();
		JsonObject body = new JsonObject();
		body.addProperty("player", player.getName().getString());
		body.addProperty("order_id", str(order, "id", ""));
		BackendClient.post("/orders/cancel", body).whenComplete((result, error) -> server.execute(() -> {
			if (error != null) {
				Certificates.backendError(player, error);
				return;
			}
			Certificates.reply(player, result);
			poll(server, player); // delivers the refund through /orders/settle
		}));
	}

	/** For the Bóveda: pending orders as a JSON array copy. */
	static JsonArray pendingJson(ServerPlayer player) {
		JsonArray arr = new JsonArray();
		pending(player).forEach(arr::add);
		return arr;
	}
}

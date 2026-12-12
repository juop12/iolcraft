package dev.julian.iolcraft;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

import static dev.julian.iolcraft.Certificates.gray;
import static dev.julian.iolcraft.Certificates.integer;
import static dev.julian.iolcraft.Certificates.money;
import static dev.julian.iolcraft.Certificates.str;
import static dev.julian.iolcraft.IolMenu.button;

/**
 * Villager offers. Each IOL villager (entity tag "iolcraft_agent") shows its backend offer as its name.
 * Sell offers use the real vanilla trading screen (emeralds -> Certificate); buy offers and advice
 * open a small menu or a villager line.
 */
public final class Offers {
	public static final String AGENT_TAG = "iolcraft_agent";
	private static final int REFRESH_TICKS = 400; // 20 s

	private record Current(JsonObject offer, long receivedAtMs, String key) {}

	private static final Map<UUID, Current> CURRENT = new ConcurrentHashMap<>();
	private static final Map<UUID, Boolean> IN_FLIGHT = new ConcurrentHashMap<>();

	private Offers() {}

	public static boolean isAgent(Entity entity) {
		return entity instanceof Villager && entity.entityTags().contains(AGENT_TAG);
	}

	public static String professionId(Villager villager) {
		return villager.getVillagerData().profession().unwrapKey().map(k -> k.identifier().getPath()).orElse("none");
	}

	public static String professionLabel(String id) {
		return switch (id) {
			case "armorer", "weaponsmith", "toolsmith" -> "Herrero";
			case "cartographer" -> "Cartógrafo";
			case "cleric" -> "Clérigo";
			case "nitwit" -> "Aldeano tonto";
			case "librarian" -> "Bibliotecario";
			case "farmer" -> "Granjero";
			default -> "Aldeano";
		};
	}

	// ---- refresh (server tick) ----

	public static void tick(MinecraftServer server) {
		if (server.getTickCount() % REFRESH_TICKS != 7) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			for (Entity entity : level.getAllEntities()) {
				if (isAgent(entity)) {
					refresh(server, (Villager) entity);
				}
			}
		}
	}

	public static void refresh(MinecraftServer server, Villager villager) {
		UUID id = villager.getUUID();
		if (IN_FLIGHT.putIfAbsent(id, Boolean.TRUE) != null) {
			return;
		}
		BackendClient.get("/offer?villager_id=" + BackendClient.q(id.toString()) + "&profession=" + BackendClient.q(professionId(villager)))
				.whenComplete((offer, error) -> server.execute(() -> {
					IN_FLIGHT.remove(id);
					if (error != null || villager.isRemoved()) {
						return;
					}
					String key = str(offer, "kind", "") + str(offer, "side", "") + str(offer, "symbol", "")
							+ str(offer, "offer_price_ars", "") + str(offer, "reason", "");
					Current previous = CURRENT.get(id);
					CURRENT.put(id, new Current(offer, System.currentTimeMillis(), key));
					boolean advice = "advice".equals(str(offer, "kind", ""));
					String countdown = Orders.countdownFor(id);
					villager.setCustomName(countdown != null
							? Component.literal(countdown).withStyle(ChatFormatting.YELLOW)
							: Component.literal(str(offer, "sign", professionLabel(professionId(villager))))
									.withStyle(advice ? ChatFormatting.GOLD : ChatFormatting.GREEN));
					villager.setCustomNameVisible(true);
					if (previous == null || !previous.key().equals(key)) {
						villager.setOffers(merchantOffers(offer));
					}
				}));
	}

	private static boolean isTradeOffer(JsonObject offer) {
		return "offer".equals(str(offer, "kind", "")) && "sell".equals(str(offer, "side", ""))
				&& totalEmeralds(offer) <= 128;
	}

	private static int totalEmeralds(JsonObject offer) {
		return Math.max(1, integer(offer, "offer_emeralds", 1)) * Math.max(1, integer(offer, "quantity", 1));
	}

	/** The vanilla trade for a sell offer: emeralds -> Certificate (one use). Empty for anything else. */
	private static MerchantOffers merchantOffers(JsonObject offer) {
		MerchantOffers offers = new MerchantOffers();
		if (!isTradeOffer(offer)) {
			return offers;
		}
		int total = totalEmeralds(offer);
		ItemCost costA = new ItemCost(Items.EMERALD, Math.min(64, total));
		Optional<ItemCost> costB = total > 64 ? Optional.of(new ItemCost(Items.EMERALD, total - 64)) : Optional.empty();
		offers.add(new MerchantOffer(costA, costB, certificateFor(offer), 0, 1, 0, 0f));
		return offers;
	}

	private static ItemStack certificateFor(JsonObject offer) {
		CompoundTag extra = new CompoundTag();
		extra.putString("name", str(offer, "name", str(offer, "symbol", "?")));
		extra.putString("price", money(offer, "offer_price_ars"));
		extra.putString("order", "pendiente");
		extra.putString("status", "orden límite (puede no ejecutarse)");
		ItemStack stack = Certificates.make(str(offer, "symbol", "?"), str(offer, "instrument_type", ""),
				Math.max(1, integer(offer, "quantity", 1)), extra);
		List<Component> more = new ArrayList<>();
		more.add(gray("Terminal: " + integer(offer, "market_emeralds", 0) + " esmeraldas"));
		more.add(gray("Vence en " + Math.max(1, integer(offer, "expires_in_s", 60) / 60) + " min"));
		more.addAll(Certificates.wrap(str(offer, "reason", ""), 35));
		Certificates.addLore(stack, more);
		return stack;
	}

	// ---- interaction ----

	/** Right-click on an IOL villager. Returns true if we handled it (vanilla must not run). */
	public static boolean interact(ServerPlayer player, Villager villager) {
		MinecraftServer server = player.level().getServer();
		Current current = CURRENT.get(villager.getUUID());
		String speaker = professionLabel(professionId(villager));
		JsonObject pending = Orders.pendingFrom(player, villager.getUUID());
		if (pending != null) {
			openPendingMenu(player, pending, speaker);
			return true;
		}
		if (!Progression.unlocked(player, professionId(villager))) {
			say(player, speaker, "Todavía no opero con vos. Desbloqueá subiendo de nivel (nivel actual: "
					+ Progression.levelName(player) + ").");
			return true;
		}
		if (current == null) {
			say(player, speaker, "Hmm... todavía estoy mirando el mercado. Volvé en un ratito.");
			refresh(server, villager);
			return true;
		}
		JsonObject offer = current.offer();
		if (!"offer".equals(str(offer, "kind", ""))) {
			say(player, speaker, str(offer, "reason", "Hmm."));
			return true;
		}
		if (isTradeOffer(offer)) {
			if (villager.getOffers().isEmpty()) {
				villager.setOffers(merchantOffers(offer));
			}
			return false; // vanilla trading screen
		}
		openBuyMenu(player, villager, offer, speaker);
		return true;
	}

	/** The player's pending limit order with this villager: countdown and "Cancelar orden". */
	private static void openPendingMenu(ServerPlayer player, JsonObject order, String speaker) {
		IolMenu menu = IolMenu.open(player, speaker + ": orden pendiente");
		if (menu == null) {
			return;
		}
		List<Component> lore = new ArrayList<>();
		lore.add(gray("Cantidad: " + str(order, "quantity", "?") + " · $" + money(order, "price_ars")));
		lore.add(gray("Vence en " + Orders.minutesLeft(order) + " min"));
		lore.add(Component.literal("Lo reservado vuelve solo si vence").withStyle(ChatFormatting.YELLOW));
		menu.set(13, button(Items.CLOCK, "Orden pendiente: " + Orders.label(order), ChatFormatting.YELLOW, lore), null);
		menu.set(11, button(Items.BARRIER, "Cancelar orden", ChatFormatting.RED, List.of(gray("Te devuelvo lo reservado"))), () -> {
			player.closeContainer();
			Orders.cancel(player, order);
		});
		menu.set(15, button(Items.ARROW, "Cerrar", ChatFormatting.GRAY, List.of()), player::closeContainer);
	}

	private static boolean pending(JsonObject result) {
		return result != null && result.has("pending") && !result.get("pending").isJsonNull() && result.get("pending").getAsBoolean();
	}

	private static void say(ServerPlayer player, String speaker, String text) {
		player.sendSystemMessage(Component.literal("<" + speaker + "> ").append(Component.literal(text)));
	}

	/** Villager buys from the player: the player sells a Certificate at the offer price (limit sell). */
	private static void openBuyMenu(ServerPlayer player, Villager villager, JsonObject offer, String speaker) {
		IolMenu menu = IolMenu.open(player, speaker);
		if (menu == null) {
			return;
		}
		String symbol = str(offer, "symbol", "?");
		int qty = Math.max(1, integer(offer, "quantity", 1));
		List<Component> lore = new ArrayList<>();
		lore.add(Component.literal("Te paga " + integer(offer, "offer_emeralds", 0) + " esmeraldas por unidad").withStyle(ChatFormatting.GREEN));
		lore.add(gray("Terminal: " + integer(offer, "market_emeralds", 0) + " esmeraldas"));
		lore.add(gray("Cantidad: " + qty + " · Vence en " + Math.max(1, integer(offer, "expires_in_s", 60) / 60) + " min"));
		lore.addAll(Certificates.wrap(str(offer, "reason", ""), 35));
		lore.add(Component.literal("Puede no ejecutarse").withStyle(ChatFormatting.YELLOW));
		menu.set(13, button(Terminal.icon(str(offer, "instrument_type", "")), "Compro " + str(offer, "name", symbol),
				Certificates.typeColor(str(offer, "instrument_type", "")), lore), null);
		menu.set(11, button(Items.EMERALD, "Aceptar", ChatFormatting.GREEN, List.of(gray("Vendés " + qty + " " + symbol))), () -> {
			if (Certificates.held(player.getInventory(), symbol) < qty) {
				player.sendSystemMessage(Component.literal("No tenés certificados de " + symbol + ".").withStyle(ChatFormatting.RED));
				return;
			}
			menu.loading("Enviando orden a IOL...");
			accept(player, villager).whenComplete((result, error) -> player.level().getServer().execute(() -> {
				player.closeContainer();
				if (error != null) {
					Certificates.backendError(player, error);
					return;
				}
				if (pending(result) && result.has("ok") && result.get("ok").getAsBoolean()) {
					int reserved = Certificates.remove(player, symbol, qty); // reserved until the order executes or expires
					if (reserved < qty) {
						// certificate no longer there (moved away meanwhile): undo — give back what was taken, cancel the order
						if (reserved > 0) {
							Certificates.giveOrDrop(player, Certificates.make(symbol, Certificates.str(offer, "instrument_type", ""), reserved, new net.minecraft.nbt.CompoundTag()));
						}
						JsonObject o = new JsonObject();
						o.addProperty("id", Certificates.str(result, "order_id", ""));
						Orders.cancel(player, o);
						player.sendSystemMessage(Component.literal("Necesitás tener el certificado para vender. Orden cancelada.").withStyle(ChatFormatting.RED));
						return;
					}
					Certificates.reply(player, result);
					Orders.poll(player.level().getServer(), player);
					return;
				}
				Terminal.apply(player, result, symbol, qty);
			}));
		});
		menu.set(15, button(Items.BARRIER, "Cerrar", ChatFormatting.RED, List.of()), player::closeContainer);
	}

	private static java.util.concurrent.CompletableFuture<JsonObject> accept(ServerPlayer player, Villager villager) {
		JsonObject body = new JsonObject();
		body.addProperty("player", player.getName().getString());
		body.addProperty("villager_id", villager.getUUID().toString());
		// The backend refuses if its current offer no longer matches what the player saw.
		Current current = CURRENT.get(villager.getUUID());
		if (current != null) {
			body.addProperty("expected_symbol", str(current.offer(), "symbol", ""));
			body.addProperty("expected_side", str(current.offer(), "side", ""));
			body.addProperty("expected_quantity", integer(current.offer(), "quantity", 0));
		}
		net.minecraft.server.MinecraftServer server = player.level().getServer();
		String villagerId = villager.getUUID().toString();
		return BackendClient.post("/offer/accept", body).thenApply(result -> {
			if (result != null && result.has("ok") && result.get("ok").getAsBoolean()) {
				Orders.markMine(server, str(result, "order_id", ""), villagerId); // only this world settles it
			}
			return result;
		});
	}

	/**
	 * Called after a vanilla trade with an IOL villager completed: vanilla already took the emeralds and
	 * gave the Certificate. Send the limit order; if IOL refuses, undo the trade.
	 */
	public static void onTrade(Villager villager, MerchantOffer trade) {
		if (!(villager.getTradingPlayer() instanceof ServerPlayer player) || Certificates.data(trade.getResult()) == null) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		String symbol = Certificates.data(trade.getResult()).getStringOr("symbol", "?");
		int qty = Certificates.data(trade.getResult()).getIntOr("quantity", 1);
		int paid = trade.getCostA().getCount() + trade.getCostB().getCount();
		accept(player, villager).whenComplete((result, error) -> server.execute(() -> {
			boolean ok = error == null && result.has("ok") && result.get("ok").getAsBoolean();
			if (ok) {
				if (pending(result)) {
					// Limit order pending: the emeralds stay reserved; the real Certificate arrives on execution.
					ItemStack held = player.containerMenu.getCarried();
					if (Certificates.data(held) != null && symbol.equals(Certificates.data(held).getStringOr("symbol", ""))) {
						player.containerMenu.setCarried(ItemStack.EMPTY);
					} else {
						Certificates.remove(player, symbol, qty);
					}
					Orders.poll(server, player);
				}
				Certificates.reply(player, result);
				return;
			}
			// Undo: take the certificate back (inventory or cursor) and refund the emeralds.
			// Undo: take the certificate back and refund ONLY what was actually reclaimed (no duplication).
			int reclaimed;
			ItemStack carried = player.containerMenu.getCarried();
			if (Certificates.data(carried) != null && symbol.equals(Certificates.data(carried).getStringOr("symbol", ""))) {
				reclaimed = Math.min(qty, Certificates.data(carried).getIntOr("quantity", 0) * carried.getCount());
				player.containerMenu.setCarried(ItemStack.EMPTY);
			} else {
				reclaimed = Certificates.remove(player, symbol, qty);
			}
			int refund = qty <= 0 ? 0 : paid * reclaimed / qty;
			if (refund > 0) {
				Certificates.applyDelta(player, refund);
			}
			if (error != null) {
				Certificates.backendError(player, error);
			} else {
				Certificates.reply(player, result);
			}
		}));
	}
}

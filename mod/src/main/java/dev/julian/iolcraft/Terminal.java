package dev.julian.iolcraft;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import static dev.julian.iolcraft.Certificates.gray;
import static dev.julian.iolcraft.Certificates.integer;
import static dev.julian.iolcraft.Certificates.money;
import static dev.julian.iolcraft.Certificates.str;
import static dev.julian.iolcraft.IolMenu.button;

/** Terminal IOL (right-click a lodestone): market orders through menus. */
public final class Terminal {
	private Terminal() {}

	public static void open(ServerPlayer player) {
		IolMenu menu = IolMenu.open(player, "Terminal IOL");
		if (menu != null) {
			showTypes(player, menu);
		}
	}

	/** Spec 3.2 step 2: first the instrument type, then the asset. */
	private static final String[][] TYPES = {
			{"accion", "Acciones"}, {"cedear", "CEDEARs"}, {"bono", "Bonos y letras"}, {"fci", "FCI"}};

	private static void showTypes(ServerPlayer player, IolMenu menu) {
		menu.clear();
		int[] slots = {10, 12, 14, 16};
		for (int i = 0; i < TYPES.length; i++) {
			String type = TYPES[i][0];
			menu.set(slots[i], button(icon(type), TYPES[i][1], Certificates.typeColor(type),
					List.of(gray("Ver activos"))), () -> showInstruments(player, menu, type));
		}
		menu.set(4, button(Items.EMERALD, "Tenés " + Certificates.emeralds(player.getInventory()) + " esmeraldas",
				ChatFormatting.GREEN, List.of(gray("1 esmeralda = $1.000"))), null);
		menu.set(22, button(Items.BOOK, "Terminal IOL", ChatFormatting.AQUA,
				List.of(gray("Órdenes a mercado, stop loss y take profit"))), null);
	}

	public static Item icon(String type) {
		return switch (Certificates.typeLabel(type)) {
			case "CEDEAR" -> Items.GOLD_INGOT;
			case "Acción" -> Items.IRON_INGOT;
			case "FCI" -> Items.WHEAT;
			default -> Items.PAPER;
		};
	}

	private static void showInstruments(ServerPlayer player, IolMenu menu, String typeFilter) {
		MinecraftServer server = player.level().getServer();
		menu.loading("Consultando precios...");
		BackendClient.get("/instruments").whenComplete((result, error) -> server.execute(() -> {
			if (!menu.isOpenFor(player)) {
				return;
			}
			if (error != null) {
				player.closeContainer();
				Certificates.backendError(player, error);
				return;
			}
			menu.clear();
			int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
			int i = 0;
			for (JsonElement e : result.getAsJsonArray("instruments")) {
				if (i >= slots.length) {
					break;
				}
				JsonObject inst = e.getAsJsonObject();
				if (typeFilter != null && !Certificates.typeLabel(str(inst, "instrument_type", ""))
						.equals(Certificates.typeLabel(typeFilter))) {
					continue;
				}
				menu.set(slots[i++], instrumentIcon(inst, player), () -> showInstrument(player, menu, inst));
			}
			if (i == 0) {
				menu.set(13, button(Items.BARRIER, "No hay activos de este tipo ahora", ChatFormatting.GRAY, List.of()), null);
			}
			menu.set(22, button(Items.ARROW, "Volver", ChatFormatting.WHITE, List.of()), () -> showTypes(player, menu));
			menu.set(4, button(Items.EMERALD, "Tenés " + Certificates.emeralds(player.getInventory()) + " esmeraldas",
					ChatFormatting.GREEN, List.of(gray("1 esmeralda = $1.000"))), null);
		}));
	}

	private static net.minecraft.world.item.ItemStack instrumentIcon(JsonObject inst, ServerPlayer player) {
		String type = str(inst, "instrument_type", "");
		List<Component> lore = new ArrayList<>();
		lore.add(gray(Certificates.typeLabel(type) + " · " + str(inst, "symbol", "?")));
		lore.add(Component.literal(integer(inst, "price_emeralds", 0) + " esmeraldas ($" + money(inst, "price_ars") + ")")
				.withStyle(ChatFormatting.GREEN));
		String change = str(inst, "day_change_pct", null);
		if (change != null) {
			boolean up = !change.startsWith("-");
			lore.add(Component.literal("Hoy: " + (up ? "+" : "") + change + "%").withStyle(up ? ChatFormatting.GREEN : ChatFormatting.RED));
		}
		lore.add(gray("Máx 52 sem: $" + money(inst, "high_52w")));
		lore.add(gray("Mín 52 sem: $" + money(inst, "low_52w")));
		int held = Certificates.held(player.getInventory(), str(inst, "symbol", "?"));
		if (held > 0) {
			lore.add(Component.literal("Tenés " + held).withStyle(ChatFormatting.YELLOW));
		}
		return button(icon(type), str(inst, "name", "?"), Certificates.typeColor(type), lore);
	}

	private static void showInstrument(ServerPlayer player, IolMenu menu, JsonObject inst) {
		menu.clear();
		menu.set(4, instrumentIcon(inst, player), null);
		int price = Math.max(1, integer(inst, "price_emeralds", 1));
		int[][] buys = {{10, 1}, {11, 5}, {12, 10}};
		for (int[] b : buys) {
			int qty = b[1];
			menu.set(b[0], button(Items.EMERALD, "Comprar ×" + qty, ChatFormatting.GREEN,
					List.of(gray(price * qty + " esmeraldas"))), () -> confirm(player, menu, inst, "buy", qty));
		}
		menu.set(15, button(Items.REDSTONE, "Vender ×1", ChatFormatting.RED,
				List.of(gray("Recibís unas " + price + " esmeraldas"))), () -> confirm(player, menu, inst, "sell", 1));
		menu.set(19, button(Items.SHIELD, "Stop loss", ChatFormatting.RED,
				List.of(gray("Vende sola si el precio cae"), gray("hasta el nivel que elijas"))), () -> chooseTrigger(player, menu, inst, "stop_loss"));
		menu.set(25, button(Items.GOLDEN_APPLE, "Take profit", ChatFormatting.GOLD,
				List.of(gray("Vende sola si el precio sube"), gray("hasta el nivel que elijas"))), () -> chooseTrigger(player, menu, inst, "take_profit"));
		menu.set(22, button(Items.ARROW, "Volver", ChatFormatting.WHITE, List.of()),
				() -> showInstruments(player, menu, str(inst, "instrument_type", null)));
	}

	// ------------------------------------------------------------------ stop loss / take profit
	private static void chooseTrigger(ServerPlayer player, IolMenu menu, JsonObject inst, String kind) {
		String symbol = str(inst, "symbol", "?");
		boolean stop = kind.equals("stop_loss");
		if (Certificates.held(player.getInventory(), symbol) < 1) {
			player.sendSystemMessage(Component.literal("Necesitás un certificado de " + symbol
					+ " para protegerlo.").withStyle(ChatFormatting.RED));
			return;
		}
		double price = number(inst, "price_ars");
		menu.clear();
		menu.set(4, instrumentIcon(inst, player), null);
		int[] pcts = stop ? new int[] {-5, -10, -15} : new int[] {5, 10, 20};
		int[] slots = {11, 13, 15};
		for (int i = 0; i < pcts.length; i++) {
			int pct = pcts[i];
			double trigger = Math.round(price * (1 + pct / 100.0) * 100) / 100.0;
			menu.set(slots[i], button(stop ? Items.SHIELD : Items.GOLDEN_APPLE, (pct > 0 ? "+" : "") + pct + "%",
					stop ? ChatFormatting.RED : ChatFormatting.GOLD,
					List.of(gray("Precio de disparo: $" + String.format(java.util.Locale.forLanguageTag("es-AR"), "%,.2f", trigger)),
							gray("Cantidad: 1"))), () -> confirmProtect(player, menu, inst, kind, trigger));
		}
		menu.set(22, button(Items.ARROW, "Volver", ChatFormatting.WHITE, List.of()), () -> showInstrument(player, menu, inst));
	}

	private static void confirmProtect(ServerPlayer player, IolMenu menu, JsonObject inst, String kind, double trigger) {
		String symbol = str(inst, "symbol", "?");
		String label = kind.equals("stop_loss") ? "Stop loss" : "Take profit";
		menu.clear();
		menu.set(13, button(icon(str(inst, "instrument_type", "")), label + " de 1 " + symbol, ChatFormatting.YELLOW,
				List.of(gray("Se dispara a $" + String.format(java.util.Locale.forLanguageTag("es-AR"), "%,.2f", trigger)),
						gray("Puede no ejecutarse al precio exacto"))), null);
		menu.set(11, button(Items.EMERALD, "Confirmar", ChatFormatting.GREEN, List.of()), () -> {
			MinecraftServer server = player.level().getServer();
			JsonObject body = new JsonObject();
			body.addProperty("player", player.getName().getString());
			body.addProperty("symbol", symbol);
			body.addProperty("kind", kind);
			body.addProperty("trigger_price_ars", trigger);
			body.addProperty("quantity", 1);
			menu.loading("Enviando " + label + " a IOL...");
			BackendClient.post("/terminal/protect", body).whenComplete((result, error) -> server.execute(() -> {
				if (error != null) {
					player.closeContainer();
					Certificates.backendError(player, error);
					return;
				}
				Certificates.reply(player, result);
				if (menu.isOpenFor(player)) {
					showInstrument(player, menu, inst);
				}
			}));
		});
		menu.set(15, button(Items.BARRIER, "Cancelar", ChatFormatting.RED, List.of()), () -> showInstrument(player, menu, inst));
	}

	private static double number(JsonObject o, String key) {
		try {
			return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsDouble() : 0;
		} catch (RuntimeException e) {
			return 0;
		}
	}

	private static void confirm(ServerPlayer player, IolMenu menu, JsonObject inst, String side, int qty) {
		String symbol = str(inst, "symbol", "?");
		int total = Math.max(1, integer(inst, "price_emeralds", 1)) * qty;
		boolean buy = side.equals("buy");
		if (buy && Certificates.emeralds(player.getInventory()) < total) {
			player.sendSystemMessage(Component.literal("Te faltan esmeraldas: necesitás " + total + ".").withStyle(ChatFormatting.RED));
			return;
		}
		if (!buy && Certificates.held(player.getInventory(), symbol) < qty) {
			player.sendSystemMessage(Component.literal("No tenés certificados de " + symbol + " para vender.").withStyle(ChatFormatting.RED));
			return;
		}
		menu.clear();
		menu.set(13, button(icon(str(inst, "instrument_type", "")), (buy ? "Comprar " : "Vender ") + qty + " " + symbol,
				ChatFormatting.YELLOW, List.of(gray("Total aprox.: " + total + " esmeraldas"), gray("Orden a mercado, al precio de ahora"))), null);
		menu.set(11, button(Items.EMERALD, "Confirmar", ChatFormatting.GREEN, List.of()), () -> send(player, menu, inst, side, qty));
		menu.set(15, button(Items.BARRIER, "Cancelar", ChatFormatting.RED, List.of()), () -> showInstrument(player, menu, inst));
	}

	private static void send(ServerPlayer player, IolMenu menu, JsonObject inst, String side, int qty) {
		MinecraftServer server = player.level().getServer();
		String symbol = str(inst, "symbol", "?");
		JsonObject body = new JsonObject();
		body.addProperty("player", player.getName().getString());
		body.addProperty("symbol", symbol);
		body.addProperty("side", side);
		body.addProperty("quantity", qty);
		menu.loading("Enviando orden a IOL...");
		BackendClient.post("/terminal/order", body).whenComplete((result, error) -> server.execute(() -> {
			if (error != null) {
				player.closeContainer();
				Certificates.backendError(player, error);
				return;
			}
			apply(player, result, side.equals("sell") ? symbol : null, qty);
			if (side.equals("buy") && result.has("ok") && result.get("ok").getAsBoolean()) {
				Progression.onEvent(player, "terminal_buy", str(inst, "instrument_type", ""));
			}
			if (menu.isOpenFor(player)) {
				showInstruments(player, menu, str(inst, "instrument_type", null));
			}
		}));
	}

	/** Applies an order result (contract: ok, reply, emeralds_delta, certificate). */
	static void apply(ServerPlayer player, JsonObject result, String soldSymbol, int soldQty) {
		boolean ok = result.has("ok") && result.get("ok").getAsBoolean();
		if (ok) {
			int delta = integer(result, "emeralds_delta", 0);
			if (soldSymbol != null) {
				if (Certificates.held(player.getInventory(), soldSymbol) < soldQty) {
					player.sendSystemMessage(Component.literal("Ya no tenés ese certificado.").withStyle(ChatFormatting.RED));
					return;
				}
				Certificates.remove(player, soldSymbol, soldQty);
			}
			if (!Certificates.applyDelta(player, delta)) {
				player.sendSystemMessage(Component.literal("Te faltan esmeraldas.").withStyle(ChatFormatting.RED));
				return;
			}
			JsonElement cert = result.get("certificate");
			if (cert != null && cert.isJsonObject()) {
				Certificates.give(player, cert.getAsJsonObject());
			}
		}
		Certificates.reply(player, result);
	}
}

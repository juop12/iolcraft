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
			showInstruments(player, menu);
		}
	}

	public static Item icon(String type) {
		return switch (Certificates.typeLabel(type)) {
			case "CEDEAR" -> Items.GOLD_INGOT;
			case "Acción" -> Items.IRON_INGOT;
			case "FCI" -> Items.WHEAT;
			default -> Items.PAPER;
		};
	}

	private static void showInstruments(ServerPlayer player, IolMenu menu) {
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
				menu.set(slots[i++], instrumentIcon(inst, player), () -> showInstrument(player, menu, inst));
			}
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
		menu.set(22, button(Items.ARROW, "Volver", ChatFormatting.WHITE, List.of()), () -> showInstruments(player, menu));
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
			if (menu.isOpenFor(player)) {
				showInstruments(player, menu);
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

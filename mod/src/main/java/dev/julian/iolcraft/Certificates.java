package dev.julian.iolcraft;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

/** Certificate items, emeralds and small JSON/text helpers shared by the Terminal and the offers. */
public final class Certificates {
	private static final String TAG = "iolcraft_cert";

	private Certificates() {}

	// ---- certificates ----

	public static void give(ServerPlayer player, JsonObject cert) {
		String type = str(cert, "instrument_type", "");
		String symbol = str(cert, "symbol", "?");
		int quantity = cert.has("quantity") && !cert.get("quantity").isJsonNull() ? (int) Math.round(cert.get("quantity").getAsDouble()) : 1;
		CompoundTag extra = new CompoundTag();
		extra.putString("name", str(cert, "name", symbol));
		extra.putString("price", money(cert, "price_ars"));
		if (cert.has("price_ars") && !cert.get("price_ars").isJsonNull()) {
			extra.putDouble("purchase_price_ars", cert.get("price_ars").getAsDouble());
		}
		extra.putString("order", str(cert, "order_number", "?"));
		extra.putString("status", str(cert, "status", "?"));
		giveOrDrop(player, make(symbol, type, quantity, extra));
	}

	static ItemStack make(String symbol, String type, int quantity, CompoundTag extra) {
		ItemStack stack = new ItemStack(Items.PAPER);
		stack.set(DataComponents.CUSTOM_NAME, Component.literal("Certificado " + typeLabel(type) + " " + symbol + " ×" + quantity)
				.withStyle(typeColor(type)));
		List<Component> lore = new ArrayList<>();
		lore.add(gray(extra.getStringOr("name", symbol) + " · " + typeLabel(type)));
		lore.add(gray("Cantidad: " + quantity));
		lore.add(gray("Precio de compra: $" + extra.getStringOr("price", "?")));
		double unit = extra.getDoubleOr("purchase_price_ars", 0);
		if (unit > 0) {
			double total = unit * quantity;
			lore.add(gray(String.format(Locale.forLanguageTag("es-AR"), "Valor: $%,.0f (%d esmeraldas)", total, Math.round(total / 1000.0))));
		}
		lore.add(Component.literal("Borde: " + borderLabel(type)).withStyle(typeColor(type)));
		lore.add(gray("Orden IOL n° " + extra.getStringOr("order", "?")));
		lore.add(gray("Estado: " + extra.getStringOr("status", "?")));
		lore.add(gray("Simulador IOL (HackaIOL)"));
		stack.set(DataComponents.LORE, new ItemLore(lore));
		stack.set(DataComponents.RARITY, net.minecraft.world.item.Rarity.UNCOMMON);
		CompoundTag data = extra.copy();
		data.putInt(TAG, 1);
		data.putString("symbol", symbol);
		data.putString("type", type);
		data.putInt("quantity", quantity);
		CustomData.set(DataComponents.CUSTOM_DATA, stack, data);
		return stack;
	}

	/** Appends lore lines to an item. */
	static void addLore(ItemStack stack, List<Component> more) {
		ItemLore old = stack.get(DataComponents.LORE);
		List<Component> lines = new ArrayList<>(old == null ? List.of() : old.lines());
		lines.addAll(more);
		stack.set(DataComponents.LORE, new ItemLore(lines));
	}

	public static boolean isCertificate(ItemStack stack) {
		return stack != null && !stack.isEmpty() && data(stack) != null;
	}

	static CompoundTag data(ItemStack stack) {
		CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
		if (custom == null) {
			return null;
		}
		CompoundTag tag = custom.copyTag();
		return tag.getIntOr(TAG, 0) == 1 ? tag : null;
	}

	/** Total quantity of certificates for this symbol in the inventory. */
	public static int held(net.minecraft.world.Container inventory, String symbol) {
		int total = 0;
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			CompoundTag tag = data(inventory.getItem(i));
			if (tag != null && symbol.equalsIgnoreCase(tag.getStringOr("symbol", ""))) {
				total += tag.getIntOr("quantity", 0) * inventory.getItem(i).getCount();
			}
		}
		return total;
	}

	/** Removes `quantity` units of this symbol; a partially used certificate is reissued with the rest. */
	public static int remove(ServerPlayer player, String symbol, int quantity) {
		Inventory inventory = player.getInventory();
		int left = quantity;
		for (int i = 0; i < inventory.getContainerSize() && left > 0; i++) {
			ItemStack stack = inventory.getItem(i);
			CompoundTag tag = data(stack);
			if (tag == null || !symbol.equalsIgnoreCase(tag.getStringOr("symbol", ""))) {
				continue;
			}
			int per = tag.getIntOr("quantity", 0);
			while (stack.getCount() > 0 && left > 0) {
				inventory.removeItem(i, 1);
				if (per > left) {
					giveOrDrop(player, make(symbol, tag.getStringOr("type", ""), per - left, tag));
					left = 0;
				} else {
					left -= per;
				}
				stack = inventory.getItem(i);
			}
		}
		return quantity - left;
	}

	// ---- emeralds ----

	public static int emeralds(Inventory inventory) {
		int count = 0;
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.getItem() == Items.EMERALD && data(stack) == null) {
				count += stack.getCount();
			}
		}
		return count;
	}

	/** Applies a backend emeralds_delta: negative takes, positive gives. Returns false if the player lacks emeralds. */
	public static boolean applyDelta(ServerPlayer player, int delta) {
		Inventory inventory = player.getInventory();
		if (delta < 0) {
			int need = -delta;
			if (emeralds(inventory) < need) {
				return false;
			}
			for (int i = 0; i < inventory.getContainerSize() && need > 0; i++) {
				ItemStack stack = inventory.getItem(i);
				if (stack.getItem() == Items.EMERALD) {
					int take = Math.min(need, stack.getCount());
					inventory.removeItem(i, take);
					need -= take;
				}
			}
		} else {
			int left = delta;
			while (left > 0) {
				int n = Math.min(64, left);
				giveOrDrop(player, new ItemStack(Items.EMERALD, n));
				left -= n;
			}
		}
		return true;
	}

	/** Gives an item; with a full inventory, certificates and emeralds go to the player's Bóveda. */
	public static void giveOrDrop(ServerPlayer player, ItemStack stack) {
		if (!player.getInventory().add(stack) && !stack.isEmpty()) {
			if (Vault.Stash.add(player, stack)) {
				player.sendSystemMessage(Component.literal("Inventario lleno: lo guardé en tu Bóveda IOL.").withStyle(ChatFormatting.YELLOW));
				return;
			}
			ServerLevel level = player.level();
			level.addFreshEntity(new ItemEntity(level, player.getX(), player.getY(), player.getZ(), stack));
		}
	}

	// ---- text helpers ----

	public static Component gray(String text) {
		return Component.literal(text).withStyle(ChatFormatting.GRAY);
	}

	public static String typeLabel(String type) {
		String t = type.toLowerCase(Locale.ROOT);
		if (t.contains("cedear")) return "CEDEAR";
		if (t.contains("bon") || t.contains("letra")) return "Bono";
		if (t.contains("fci") || t.contains("fondo")) return "FCI";
		if (t.contains("acc")) return "Acción";
		return type.isEmpty() ? "Activo" : type;
	}

	public static String borderLabel(String type) {
		return switch (typeLabel(type)) {
			case "CEDEAR" -> "dorado (CEDEAR)";
			case "Bono" -> "celeste (bono/letra)";
			case "FCI" -> "verde (FCI)";
			default -> "blanco (acción)";
		};
	}

	public static ChatFormatting typeColor(String type) {
		return switch (typeLabel(type)) {
			case "CEDEAR" -> ChatFormatting.GOLD;
			case "Bono" -> ChatFormatting.AQUA;
			case "FCI" -> ChatFormatting.GREEN;
			default -> ChatFormatting.WHITE;
		};
	}

	public static String str(JsonObject obj, String key, String fallback) {
		JsonElement e = obj == null ? null : obj.get(key);
		if (e == null || e.isJsonNull()) {
			return fallback;
		}
		if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber()) {
			double d = e.getAsDouble();
			return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
		}
		return e.isJsonPrimitive() ? e.getAsString() : e.toString();
	}

	public static int integer(JsonObject obj, String key, int fallback) {
		JsonElement e = obj == null ? null : obj.get(key);
		return e == null || e.isJsonNull() ? fallback : (int) Math.round(e.getAsDouble());
	}

	public static String money(JsonObject obj, String key) {
		JsonElement e = obj == null ? null : obj.get(key);
		if (e == null || e.isJsonNull()) {
			return "?";
		}
		return String.format(Locale.forLanguageTag("es-AR"), "%,.2f", e.getAsDouble());
	}

	/** Splits text into lore lines of about `width` characters. */
	public static List<Component> wrap(String text, int width) {
		List<Component> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split("\\s+")) {
			if (line.length() > 0 && line.length() + word.length() + 1 > width) {
				lines.add(Component.literal(line.toString()).withStyle(ChatFormatting.WHITE));
				line.setLength(0);
			}
			if (line.length() > 0) {
				line.append(' ');
			}
			line.append(word);
		}
		if (line.length() > 0) {
			lines.add(Component.literal(line.toString()).withStyle(ChatFormatting.WHITE));
		}
		return lines;
	}

	public static void backendError(ServerPlayer player, Throwable error) {
		Throwable cause = error.getCause() != null ? error.getCause() : error;
		IolCraft.LOGGER.warn("[iolcraft] backend call failed: {}", cause.toString());
		String msg = String.valueOf(cause.getMessage());
		if (msg.startsWith("HTTP 429")) {
			player.sendSystemMessage(Component.literal("IOL está muy ocupado: esperá unos segundos y probá de nuevo.").withStyle(ChatFormatting.GOLD));
			return;
		}
		if (msg.startsWith("HTTP 401")) {
			player.sendSystemMessage(Component.literal("El backend rechazó la clave de acceso: revisá access_key en config/iolcraft.properties.").withStyle(ChatFormatting.RED));
			return;
		}
		player.sendSystemMessage(Component.literal("No pude conectar con el backend de IOL Craft en " + IolConfig.backendUrl()
				+ " (" + cause.getClass().getSimpleName() + "). ¿Está corriendo? Revisá config/iolcraft.properties.")
				.withStyle(ChatFormatting.RED));
	}

	public static void reply(ServerPlayer player, JsonObject result) {
		boolean ok = result.has("ok") && result.get("ok").getAsBoolean();
		player.sendSystemMessage(Component.literal("[IOL] ").withStyle(ChatFormatting.DARK_GREEN)
				.append(Component.literal(str(result, "reply", ok ? "Listo." : "No se pudo."))
						.withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED)));
	}
}

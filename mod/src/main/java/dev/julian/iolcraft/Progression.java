package dev.julian.iolcraft;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Player progression (spec 3.5). Rewards investing with judgement, never speed; rewards are villagers
 * and a title, never paid advantages.
 * <ul>
 * <li>Level 0: only the Terminal (the nitwit's hype is always visible, as a warning).</li>
 * <li>1 Ahorrista: first Terminal buy of a bond or FCI. Unlocks the farmer and the librarian.</li>
 * <li>2 Inversor: first executed villager offer. Unlocks the blacksmith and the cartographer.</li>
 * <li>3 Diversificado: four instrument types bought. Unlocks the cleric and the title
 * "Inversor diversificado".</li>
 * </ul>
 * For the hackathon demo all villagers are unlocked unless {@code progression=on} is set in
 * config/iolcraft.properties; levels are still tracked and announced either way.
 * Persisted per player UUID in the world folder (iolcraft_progression.properties).
 */
public final class Progression {
	private static final String FILE = "iolcraft_progression.properties";
	private static final String[] NAMES = {"Sin nivel", "Ahorrista", "Inversor", "Diversificado"};
	private static Properties data;
	private static MinecraftServer loadedFor;
	private static Boolean enforced;

	private Progression() {}

	/** True if this player may see/accept offers from villagers of this profession. */
	public static boolean unlocked(ServerPlayer player, String profession) {
		if (!enforced()) {
			return true;
		}
		int level = level(player);
		return switch (profession.toLowerCase(Locale.ROOT)) {
			case "nitwit" -> true;
			case "farmer", "librarian" -> level >= 1;
			case "armorer", "weaponsmith", "toolsmith", "cartographer" -> level >= 2;
			case "cleric" -> level >= 3;
			default -> level >= 3;
		};
	}

	/**
	 * Report an investment event. event: "terminal_buy" | "offer_executed"; instrumentType: accion,
	 * cedear, bono, fci.
	 */
	public static void onEvent(ServerPlayer player, String event, String instrumentType) {
		try {
			Properties d = data(player);
			String id = player.getStringUUID();
			Set<String> types = new HashSet<>();
			for (String t : d.getProperty(id + ".types", "").split(",")) {
				if (!t.isBlank()) {
					types.add(t);
				}
			}
			String type = Certificates.typeLabel(instrumentType == null ? "" : instrumentType);
			if (!type.isBlank() && !type.equals("Activo")) {
				types.add(type);
			}
			d.setProperty(id + ".types", String.join(",", types));
			int before = level(player);
			int level = before;
			if (level < 1 && "terminal_buy".equals(event) && (type.equals("Bono") || type.equals("FCI"))) {
				level = 1;
			}
			if (level == 1 && "offer_executed".equals(event)) {
				level = 2;
			}
			if (level == 2 && types.size() >= 4) {
				level = 3;
			}
			d.setProperty(id + ".level", Integer.toString(level));
			save(player.level().getServer());
			if (level > before) {
				announce(player, level);
			}
		} catch (RuntimeException e) {
			IolCraft.LOGGER.warn("[iolcraft] progression update failed", e);
		}
	}

	public static int level(ServerPlayer player) {
		try {
			return Integer.parseInt(data(player).getProperty(player.getStringUUID() + ".level", "0"));
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	public static String levelName(ServerPlayer player) {
		return NAMES[Math.max(0, Math.min(3, level(player)))];
	}

	private static void announce(ServerPlayer player, int level) {
		String unlock = switch (level) {
			case 1 -> "Desbloqueaste las ofertas del granjero y del bibliotecario";
			case 2 -> "Desbloqueaste las ofertas del herrero y del cartógrafo";
			default -> "Desbloqueaste al clérigo y el título \"Inversor diversificado\"";
		};
		Component title = Component.literal("Nivel " + level + ": " + NAMES[level]).withStyle(ChatFormatting.GOLD);
		player.connection.send(new ClientboundSetTitleTextPacket(title));
		player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(unlock).withStyle(ChatFormatting.GREEN)));
		player.sendSystemMessage(Component.literal("[IOL] ").withStyle(ChatFormatting.AQUA)
				.append(title).append(Component.literal(" · " + unlock).withStyle(ChatFormatting.GREEN)));
		if (level == 3) {
			player.level().getServer().getPlayerList().broadcastSystemMessage(Component.literal(
					player.getName().getString() + " ahora es Inversor diversificado").withStyle(ChatFormatting.GOLD), false);
		}
	}

	private static boolean enforced() {
		if (enforced == null) {
			Properties props = new Properties();
			Path file = FabricLoader.getInstance().getConfigDir().resolve("iolcraft.properties");
			try (InputStream in = Files.newInputStream(file)) {
				props.load(in);
			} catch (IOException e) {
				// missing config: demo default
			}
			enforced = "on".equalsIgnoreCase(props.getProperty("progression", "off").trim());
		}
		return enforced;
	}

	private static Properties data(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		if (data == null || loadedFor != server) {
			data = new Properties();
			loadedFor = server;
			try (InputStream in = Files.newInputStream(path(server))) {
				data.load(in);
			} catch (IOException e) {
				// first use in this world
			}
		}
		return data;
	}

	private static void save(MinecraftServer server) {
		try (OutputStream out = Files.newOutputStream(path(server))) {
			data.store(out, "IOL Craft progression per player UUID");
		} catch (IOException e) {
			IolCraft.LOGGER.warn("[iolcraft] could not save progression: {}", e.toString());
		}
	}

	private static Path path(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(FILE);
	}
}

package dev.julian.iolcraft;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Pizarra de cotizaciones (spec 3.1), live: every ~60 s the quote-board signs of every IOL hall show
 * the real prices from the backend ("AAPL 30e +1.2%", green up / red down). Building registers the
 * five sign positions of each board when it builds a hall: [CEDEARs, title, Acciones, Bonos, FCI].
 * Persisted in the world folder (iolcraft_boards.txt), one board per line.
 */
public final class Board {
	private static final int PERIOD_TICKS = 1200; // 60 s
	private static final String FILE = "iolcraft_boards.txt";
	private static final String[] TYPES = {"cedear", null, "accion", "bono", "fci"};
	private static final List<BlockPos[]> BOARDS = new ArrayList<>();
	private static Path loadedFrom;
	private static boolean inFlight;

	private Board() {}

	/** Called by Building with the five board sign positions, left to right. */
	public static void register(MinecraftServer server, BlockPos[] signs) {
		load(server);
		BOARDS.add(signs);
		save(server);
		tickNow(server);
	}

	public static void tick(MinecraftServer server) {
		if (server.getTickCount() % PERIOD_TICKS != 41) {
			return;
		}
		load(server);
		tickNow(server);
	}

	private static void tickNow(MinecraftServer server) {
		if (BOARDS.isEmpty() || inFlight) {
			return;
		}
		inFlight = true;
		BackendClient.get("/instruments").whenComplete((result, error) -> server.execute(() -> {
			inFlight = false;
			if (error != null || result == null || !result.has("instruments")) {
				return; // board keeps its last prices; the backend may be asleep
			}
			try {
				update(server.overworld(), result.getAsJsonArray("instruments"));
			} catch (RuntimeException e) {
				IolCraft.LOGGER.warn("[iolcraft] board update failed", e);
			}
		}));
	}

	private static void update(ServerLevel level, JsonArray instruments) {
		Map<String, List<Component>> byType = new LinkedHashMap<>();
		for (JsonElement e : instruments) {
			JsonObject inst = e.getAsJsonObject();
			String type = Certificates.typeLabel(Certificates.str(inst, "instrument_type", ""));
			byType.computeIfAbsent(type, k -> new ArrayList<>()).add(line(inst));
		}
		String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
		for (BlockPos[] board : BOARDS) {
			for (int i = 0; i < board.length && i < TYPES.length; i++) {
				List<Component> lines = new ArrayList<>();
				if (TYPES[i] == null) {
					lines.add(Component.literal("Pizarra IOL").withStyle(ChatFormatting.DARK_BLUE, ChatFormatting.BOLD));
					lines.add(Component.literal("Precios reales"));
					lines.add(Component.literal("de IOL"));
					lines.add(Component.literal("Act. " + time).withStyle(ChatFormatting.DARK_GRAY));
				} else {
					String label = Certificates.typeLabel(TYPES[i]);
					lines.add(Component.literal(header(label)).withStyle(ChatFormatting.BOLD));
					lines.addAll(byType.getOrDefault(label, List.of()).stream().limit(3).toList());
					if (lines.size() == 1) {
						lines.add(Component.literal("(sin datos)").withStyle(ChatFormatting.DARK_GRAY));
					}
				}
				while (lines.size() < 4) {
					lines.add(Component.empty());
				}
				write(level, board[i], lines);
			}
		}
	}

	private static String header(String label) {
		return switch (label) {
			case "CEDEAR" -> "CEDEARs";
			case "Acción" -> "Acciones";
			case "Bono" -> "Bonos";
			default -> label;
		};
	}

	private static Component line(JsonObject inst) {
		String symbol = Certificates.str(inst, "symbol", "?");
		int emeralds = Certificates.integer(inst, "price_emeralds", 0);
		String change = Certificates.str(inst, "day_change_pct", null);
		String pct = "";
		ChatFormatting color = ChatFormatting.BLACK;
		if (change != null) {
			try {
				double c = Double.parseDouble(change);
				pct = String.format(java.util.Locale.ROOT, " %+.1f%%", c);
				color = c >= 0 ? ChatFormatting.DARK_GREEN : ChatFormatting.DARK_RED;
			} catch (NumberFormatException ignored) {
				// no change shown
			}
		}
		return Component.literal(symbol + " " + emeralds + "e" + pct).withStyle(color);
	}

	private static void write(ServerLevel level, BlockPos pos, List<Component> lines) {
		if (!level.hasChunkAt(pos)) {
			return;
		}
		BlockEntity be = level.getBlockEntity(pos);
		if (be instanceof SignBlockEntity sign) {
			sign.setText(new SignText(lines, lines, DyeColor.BLACK, true), SignTextSlot.FRONT);
			sign.setChanged();
			BlockState state = level.getBlockState(pos);
			level.sendBlockUpdated(pos, state, state, 3);
		}
	}

	// ------------------------------------------------------------------ persistence
	private static Path file(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(FILE);
	}

	private static void load(MinecraftServer server) {
		Path f = file(server);
		if (f.equals(loadedFrom)) {
			return;
		}
		BOARDS.clear();
		loadedFrom = f;
		inFlight = false;
		try {
			if (Files.exists(f)) {
				for (String line : Files.readAllLines(f)) {
					String[] p = line.trim().split("\\s+");
					if (p.length % 3 != 0 || p.length == 0) {
						continue;
					}
					BlockPos[] signs = new BlockPos[p.length / 3];
					for (int i = 0; i < signs.length; i++) {
						signs[i] = new BlockPos(Integer.parseInt(p[3 * i]), Integer.parseInt(p[3 * i + 1]), Integer.parseInt(p[3 * i + 2]));
					}
					BOARDS.add(signs);
				}
			}
		} catch (IOException | NumberFormatException e) {
			IolCraft.LOGGER.warn("[iolcraft] could not read {}: {}", f, e.toString());
		}
	}

	private static void save(MinecraftServer server) {
		StringBuilder sb = new StringBuilder();
		for (BlockPos[] board : BOARDS) {
			for (BlockPos p : board) {
				sb.append(p.getX()).append(' ').append(p.getY()).append(' ').append(p.getZ()).append(' ');
			}
			sb.append('\n');
		}
		try {
			Files.writeString(file(server), sb.toString());
		} catch (IOException e) {
			IolCraft.LOGGER.warn("[iolcraft] could not save boards: {}", e.toString());
		}
	}
}

package dev.julian.iolcraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;

/**
 * One Edificio IOL per village. Every ~10 s, looks for village bells (meeting points) near players
 * in the overworld; for a bell with no hall within 80 blocks, finds a flat spot with no houses or
 * roads 14-34 blocks away and builds the hall there, facing the bell. Built halls are stored in the world save folder
 * (iolcraft_halls.txt) so each village gets exactly one, across restarts.
 */
public final class Halls {
	private static final int CHECK_TICKS = 200;     // 10 s
	private static final int SEARCH_RADIUS = 64;
	private static final int HALL_SPACING = 80;
	private static final String FILE = "iolcraft_halls.txt";

	private static final List<BlockPos> HALLS = new ArrayList<>();
	private static final int RETRY_TICKS = 1200; // retry a bell with no site after 60 s (chunks may load)
	private static final Map<BlockPos, Integer> NO_SITE = new HashMap<>(); // bell -> tick of next attempt
	private static Path loadedFrom;

	private Halls() {}

	public static void tick(MinecraftServer server) {
		if (server.getTickCount() % CHECK_TICKS != 13) {
			return;
		}
		ServerLevel level = server.overworld();
		load(server);
		ensureSpawnHall(server, level);
		for (ServerPlayer player : level.players()) {
			Optional<BlockPos> bell = level.getPoiManager().findClosest(
					holder -> holder.is(PoiTypes.MEETING), player.blockPosition(), SEARCH_RADIUS, PoiManager.Occupancy.ANY);
			if (bell.isEmpty() || NO_SITE.getOrDefault(bell.get(), 0) > server.getTickCount() || hasHallNear(bell.get())) {
				continue;
			}
			// Only bells of WORLD-GENERATED villages count (a player-placed bell never triggers a build).
			if (level.structureManager().getStructureWithPieceAt(bell.get(), StructureTags.VILLAGE).getPieces().isEmpty()) {
				NO_SITE.put(bell.get(), server.getTickCount() + RETRY_TICKS * 10);
				continue;
			}
			Site site = findSite(level, bell.get());
			if (site == null) {
				NO_SITE.put(bell.get(), server.getTickCount() + RETRY_TICKS);
				IolCraft.LOGGER.info("[iolcraft] no flat spot for an IOL hall near the bell at {}; rejections: {}", bell.get(), REJECT);
				REJECT.clear();
				continue;
			}
			Building.build(level, site.origin, site.front);
			HALLS.add(site.origin);
			save(server);
			IolCraft.LOGGER.info("[iolcraft] built IOL hall at {} facing {} (bell {})", site.origin, site.front, bell.get());
			for (ServerPlayer p : level.players()) {
				if (p.blockPosition().closerThan(site.origin, 96)) {
					p.sendSystemMessage(Component.literal("En esta aldea abrió un Edificio IOL.").withStyle(ChatFormatting.GREEN));
				}
			}
			return; // at most one build per cycle
		}
	}

	private static final String SPAWN_MARKER = "iolcraft_spawn_hall_built";
	private static final int SPAWN_DISTANCE = 32; // blocks south of spawn: visible from spawn, clear of the monument
	private static MinecraftServer spawnHallFor;
	private static boolean spawnHallDone;

	/**
	 * Always give every world one IOL hall near spawn (once per world, tracked by a marker file), whatever the
	 * terrain or villages: the door faces spawn. Village halls are still added on top of this one.
	 */
	private static void ensureSpawnHall(MinecraftServer server, ServerLevel level) {
		if (spawnHallFor != server) {
			spawnHallFor = server;
			spawnHallDone = false;
		}
		if (level.players().isEmpty()) {
			return;
		}
		repairSpawnTerminal(level);
		if (spawnHallDone) {
			return;
		}
		Path marker = server.getWorldPath(LevelResource.ROOT).resolve(SPAWN_MARKER);
		if (Files.exists(marker)) {
			spawnHallDone = true;
			return;
		}
		BlockPos spawn = level.getRespawnData().pos();
		BlockPos front = spawn.relative(Direction.SOUTH, SPAWN_DISTANCE);
		level.getChunk(front.getX() >> 4, front.getZ() >> 4); // make sure the ground is generated
		int floor = groundY(level, front.getX(), front.getZ());
		BlockPos origin = new BlockPos(front.getX(), floor + Building.PODIUM, front.getZ());
		try {
			Building.build(level, origin, Direction.NORTH); // door faces spawn
		} catch (RuntimeException e) {
			IolCraft.LOGGER.warn("[iolcraft] could not build the spawn hall", e);
			return; // try again next cycle
		}
		HALLS.add(origin);
		save(server);
		spawnHallDone = true;
		try {
			Files.writeString(marker, "built\n");
		} catch (IOException e) {
			IolCraft.LOGGER.warn("[iolcraft] could not write {}", marker, e);
		}
		IolCraft.LOGGER.info("[iolcraft] built spawn IOL hall at {}", origin);
		for (ServerPlayer p : level.players()) {
			p.sendSystemMessage(Component.literal("Abrió el Edificio IOL cerca del spawn: caminá hacia el sur.").withStyle(ChatFormatting.GREEN));
		}
	}

	/**
	 * Keep the spawn hall's Terminal usable: in creative a left click breaks the lodestone instantly, and the demo
	 * depends on it. If it is gone, put the platform and the lodestone back (only on air/slab, never over other blocks).
	 */
	private static void repairSpawnTerminal(ServerLevel level) {
		BlockPos spawn = level.getRespawnData().pos();
		BlockPos origin = null;
		for (BlockPos h : HALLS) {
			if (h.getX() == spawn.getX() && h.getZ() == spawn.getZ() + SPAWN_DISTANCE) {
				origin = h;
				break;
			}
		}
		if (origin == null || !level.hasChunkAt(origin.south(7))) {
			return;
		}
		BlockPos terminal = origin.south(7); // spawn hall faces north, so its back is south
		if (level.getBlockState(terminal).getBlock() == Blocks.LODESTONE) {
			return;
		}
		BlockState slab = Blocks.STONE_BRICK_SLAB.defaultBlockState();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				BlockPos pos = terminal.offset(dx, 0, dz);
				if (level.getBlockState(pos).isAir()) {
					level.setBlock(pos, slab, 3);
				}
			}
		}
		BlockState here = level.getBlockState(terminal);
		if (here.isAir() || here.getBlock() == Blocks.STONE_BRICK_SLAB) {
			level.setBlock(terminal, Blocks.LODESTONE.defaultBlockState(), 3);
			IolCraft.LOGGER.info("[iolcraft] restored the spawn hall Terminal at {}", terminal);
		}
	}

	private static boolean hasHallNear(BlockPos bell) {
		for (BlockPos hall : HALLS) {
			if (hall.closerThan(bell, HALL_SPACING)) {
				return true;
			}
		}
		return false;
	}

	private record Site(BlockPos origin, Direction front, int roughness) {}

	/** Try a ring of spots around the bell (4 sides x lateral shifts x distances); keep the flattest, then the closest. */
	private static Site findSite(ServerLevel level, BlockPos bell) {
		Site best = null;
		int bestDist = 0;
		for (Direction away : Direction.Plane.HORIZONTAL) {
			Direction side = away.getClockWise();
			for (int dist = 18; dist <= 70; dist += 4) { // the plaza reaches 9 blocks towards the bell
				for (int shift : new int[] {0, -8, 8, -16, 16, -24, 24}) {
					BlockPos front = bell.relative(away, dist).relative(side, shift); // front-center of the hall
					Site s = evaluate(level, front, away.getOpposite());              // door faces the bell
					if (s != null && (best == null || s.roughness < best.roughness
							|| (s.roughness == best.roughness && dist < bestDist))) {
						best = s;
						bestDist = dist;
					}
				}
			}
		}
		return best;
	}

	/**
	 * Demo trigger: the world owner/an operator right-clicks a village bell holding an emerald. Builds the hall at the
	 * best site near that bell; if none passes the safety scan, builds it 14 blocks in front of the player (the
	 * operator chose the spot). One hall per village still applies.
	 */
	public static void forceBuild(ServerLevel level, ServerPlayer player, BlockPos bell) {
		MinecraftServer server = level.getServer();
		if (!(server.isSingleplayerOwner(player.nameAndId()) || server.getPlayerList().isOp(player.nameAndId()))) {
			player.sendSystemMessage(Component.literal("Solo el dueño del mundo puede fundar un Edificio IOL.").withStyle(ChatFormatting.RED));
			return;
		}
		load(server);
		if (hasHallNear(bell)) {
			player.sendSystemMessage(Component.literal("Esta aldea ya tiene su Edificio IOL.").withStyle(ChatFormatting.YELLOW));
			return;
		}
		Site site = findSite(level, bell);
		BlockPos origin;
		Direction front;
		if (site != null) {
			origin = site.origin;
			front = site.front;
		} else {
			Direction facing = player.getDirection();
			BlockPos spot = player.blockPosition().relative(facing, 14);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spot.getX(), spot.getZ());
			origin = new BlockPos(spot.getX(), y, spot.getZ());
			front = facing.getOpposite(); // door faces the player
		}
		Building.build(level, origin, front);
		HALLS.add(origin);
		save(server);
		IolCraft.LOGGER.info("[iolcraft] hall built by {} at {} facing {}", player.getName().getString(), origin, front);
		player.sendSystemMessage(Component.literal("¡Edificio IOL fundado en esta aldea!").withStyle(ChatFormatting.GREEN));
	}

	/** Ground height at a column: below trees, grass and flowers, but stops at water. */
	private static int groundY(ServerLevel level, int x, int z) {
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
		for (int i = 0; i < 24; i++) {
			BlockState s = level.getBlockState(new BlockPos(x, y, z));
			boolean plant = s.is(BlockTags.LOGS, t -> true) || s.is(BlockTags.LEAVES, t -> true)
					|| (s.canBeReplaced() && !s.liquid());
			if (!plant) {
				break;
			}
			y--;
		}
		return y + 1; // first free block above the ground
	}

	private static final Map<String, Integer> REJECT = new HashMap<>();

	private static Site reject(String why) {
		REJECT.merge(why, 1, Integer::sum);
		return null;
	}

	private static Site evaluate(ServerLevel level, BlockPos frontCenter, Direction front) {
		Direction back = front.getOpposite(), right = front.getClockWise();
		int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
		long sum = 0;
		int n = 0;
		for (int lx = Building.MIN_X; lx <= Building.MAX_X; lx += 2) {
			for (int lz = Building.MIN_Z; lz <= Building.MAX_Z; lz += 3) {
				BlockPos col = frontCenter.relative(right, lx).relative(back, lz);
				if (!level.hasChunkAt(col)) {
					return reject("chunk not loaded");
				}
				int h = groundY(level, col.getX(), col.getZ());
				BlockState top = level.getBlockState(new BlockPos(col.getX(), h - 1, col.getZ()));
				if (top.liquid() || manMade(top)) {
					return reject("ground " + top.getBlock().getDescriptionId()); // water, or part of a house/road
				}
				min = Math.min(min, h);
				max = Math.max(max, h);
				sum += h;
				n++;
			}
		}
		if (max - min > 4) { // the podium and plaza absorb small slopes
			return reject("too steep");
		}
		int floorY = (int) Math.round((double) sum / n);
		// Scan the FULL volume the build clears or fills: reject the site if anything is a block entity
		// (chests, furnaces...) or not natural terrain/vegetation, so a hall never destroys player builds.
		int originY = floorY + Building.PODIUM; // hall floor; the plaza sits at ground level
		for (int lx = Building.MIN_X - 1; lx <= Building.MAX_X + 1; lx++) {
			for (int lz = Building.MIN_Z - 1; lz <= Building.MAX_Z + 1; lz++) {
				BlockPos col = frontCenter.relative(right, lx).relative(back, lz);
				for (int y = min - 1; y <= originY + Building.TOP_Y + 3; y++) {
					BlockPos pos = new BlockPos(col.getX(), y, col.getZ());
					BlockState st = level.getBlockState(pos);
					if (st.isAir()) {
						continue;
					}
					if (level.getBlockEntity(pos) != null || !natural(st)) {
						return reject("volume " + st.getBlock().getDescriptionId());
					}
				}
			}
		}
		BlockPos origin = new BlockPos(frontCenter.getX(), originY, frontCenter.getZ());
		return new Site(origin, front, max - min);
	}

	private static boolean natural(BlockState s) {
		return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.LOGS)
				|| s.is(BlockTags.LEAVES) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.is(BlockTags.SNOW)
				|| s.is(BlockTags.REPLACEABLE) || s.is(BlockTags.REPLACEABLE_BY_TREES) || s.is(BlockTags.TERRACOTTA)
				|| s.getBlock() == Blocks.GRAVEL || s.getBlock() == Blocks.CLAY || s.getBlock() == Blocks.SANDSTONE
				|| s.getBlock() == Blocks.DIRT_PATH || s.getBlock() == Blocks.GRASS_BLOCK || s.getBlock() == Blocks.DIRT
				|| s.getBlock() == Blocks.COARSE_DIRT || s.getBlock() == Blocks.PODZOL || s.getBlock() == Blocks.MYCELIUM
				|| s.getBlock() == Blocks.ROOTED_DIRT || s.getBlock() == Blocks.MUD || s.getBlock() == Blocks.MOSS_BLOCK
				|| s.getBlock() == Blocks.SNOW_BLOCK || s.getBlock() == Blocks.STONE || s.getBlock() == Blocks.BEDROCK
				|| s.getBlock() == Blocks.SHORT_GRASS || s.getBlock() == Blocks.TALL_GRASS || s.getBlock() == Blocks.FERN;
	}

	private static boolean manMade(BlockState s) {
		return s.is(BlockTags.PLANKS, x -> true) || s.is(BlockTags.DOORS, x -> true) || s.is(BlockTags.BEDS, x -> true)
				|| s.is(BlockTags.STAIRS, x -> true) || s.is(BlockTags.SLABS, x -> true) || s.is(BlockTags.WOOL, x -> true)
				|| s.is(BlockTags.FENCES, x -> true) || s.getBlock() == Blocks.COBBLESTONE
				|| s.getBlock() == Blocks.BELL || s.getBlock() == Blocks.HAY_BLOCK || s.getBlock() == Blocks.GLASS_PANE;
	}

	// ---------------------------------------------------------------- persistence

	private static Path file(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(FILE);
	}

	private static void load(MinecraftServer server) {
		Path f = file(server);
		if (f.equals(loadedFrom)) {
			return;
		}
		HALLS.clear();
		NO_SITE.clear();
		loadedFrom = f;
		try {
			if (Files.exists(f)) {
				for (String line : Files.readAllLines(f)) {
					String[] p = line.trim().split("\\s+");
					if (p.length == 3) {
						HALLS.add(new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])));
					}
				}
			}
		} catch (IOException | NumberFormatException e) {
			IolCraft.LOGGER.warn("[iolcraft] could not read {}: {}", f, e.toString());
		}
	}

	private static void save(MinecraftServer server) {
		StringBuilder sb = new StringBuilder();
		for (BlockPos h : HALLS) {
			sb.append(h.getX()).append(' ').append(h.getY()).append(' ').append(h.getZ()).append('\n');
		}
		try {
			Files.writeString(file(server), sb.toString());
		} catch (IOException e) {
			IolCraft.LOGGER.warn("[iolcraft] could not save halls: {}", e.toString());
		}
	}
}

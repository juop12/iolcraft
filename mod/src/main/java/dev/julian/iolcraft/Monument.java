package dev.julian.iolcraft;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Credits monument for the Latverians team, built once per world next to the world spawn.
 * Only built in a NEW world (first minute of game time) so it never lands on an existing player's base.
 */
public final class Monument {
	private static final String MARKER = "iolcraft_monument_built";
	private static final int FLAGS = 2 | 16;
	private static boolean done;
	private static MinecraftServer forServer; // reset when a different world/server starts

	private Monument() {}

	public static void tick(MinecraftServer server) {
		if (forServer != server) {
			forServer = server;
			done = false;
		}
		if (done || server.getTickCount() % 20 != 0) {
			return;
		}
		ServerLevel level = server.overworld();
		Path marker = server.getWorldPath(LevelResource.ROOT).resolve(MARKER);
		if (Files.exists(marker)) {
			done = true;
			return;
		}
		if (level.getGameTime() > 1200) {
			mark(marker); // existing world: never build over what players made
			return;
		}
		BlockPos spawn = level.getRespawnData().pos();
		int x = spawn.getX() + 8, z = spawn.getZ();
		if (!level.hasChunkAt(new BlockPos(x, spawn.getY(), z))) {
			return;
		}
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		try {
			build(level, new BlockPos(x, y, z));
			IolCraft.LOGGER.info("[iolcraft] Latverians monument built at {} {} {}", x, y, z);
		} catch (RuntimeException e) {
			IolCraft.LOGGER.warn("[iolcraft] could not build the monument", e);
		}
		mark(marker);
	}

	private static void mark(Path marker) {
		done = true;
		try {
			Files.writeString(marker, "built\n");
		} catch (Exception e) {
			IolCraft.LOGGER.warn("[iolcraft] could not write monument marker", e);
		}
	}

	private static void set(ServerLevel level, BlockPos o, int dx, int dy, int dz, BlockState state) {
		level.setBlock(o.offset(dx, dy, dz), state, FLAGS);
	}

	private static void set(ServerLevel level, BlockPos o, int dx, int dy, int dz, Block block) {
		set(level, o, dx, dy, dz, block.defaultBlockState());
	}

	static void build(ServerLevel level, BlockPos o) {
		// clear the space and lay a foundation down to the ground
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				for (int dy = 0; dy <= 9; dy++) {
					set(level, o, dx, dy, dz, Blocks.AIR);
				}
				for (int dy = -1; dy >= -5; dy--) {
					BlockState below = level.getBlockState(o.offset(dx, dy, dz));
					if (!below.isAir() && !below.liquid() && !below.canBeReplaced()) {
						break;
					}
					set(level, o, dx, dy, dz, Blocks.DEEPSLATE_BRICKS);
				}
				// plaza ring of deepslate tiles, base of polished blackstone bricks
				boolean ring = Math.abs(dx) == 3 || Math.abs(dz) == 3;
				set(level, o, dx, -1, dz, ring ? Blocks.DEEPSLATE_TILES : Blocks.POLISHED_DEEPSLATE);
			}
		}
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
				set(level, o, dx, 0, dz, corner ? Blocks.DYED_TERRACOTTA.green() : Blocks.POLISHED_BLACKSTONE_BRICKS);
			}
		}
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				set(level, o, dx, 1, dz, Blocks.POLISHED_BLACKSTONE);
			}
		}
		// iron corner posts with lanterns
		for (int sx = -2; sx <= 2; sx += 4) {
			for (int sz = -2; sz <= 2; sz += 4) {
				set(level, o, sx, 1, sz, Blocks.IRON_BLOCK);
				set(level, o, sx, 2, sz, Blocks.LANTERN);
			}
		}
		// central pillar: polished deepslate, green band, iron crown
		for (int dy = 2; dy <= 6; dy++) {
			set(level, o, 0, dy, 0, dy == 4 ? Blocks.DYED_TERRACOTTA.green() : Blocks.POLISHED_DEEPSLATE);
		}
		set(level, o, 0, 7, 0, Blocks.IRON_BLOCK);
		set(level, o, 0, 8, 0, Blocks.CHISELED_POLISHED_BLACKSTONE);
		for (Direction d : Direction.Plane.HORIZONTAL) {
			set(level, o, d.getStepX(), 7, d.getStepZ(), Blocks.IRON_BARS);
		}
		// Latverians banners on all four sides of the pillar
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos pos = o.offset(d.getStepX(), 6, d.getStepZ());
			BlockState banner = Blocks.WALL_BANNER.green().defaultBlockState().setValue(WallBannerBlock.FACING, d);
			level.setBlock(pos, banner, FLAGS);
			crest(level, pos, banner);
		}
		// credit signs; the monument is east of spawn, so the main sign faces west (towards spawn)
		sign(level, o.offset(-1, 2, 0), Direction.WEST, "IOL Craft", "por", "Latverians", "HackaIOL 2026");
		sign(level, o.offset(0, 2, -1), Direction.NORTH, "IOL Craft", "", "por Latverians", "");
		sign(level, o.offset(0, 2, 1), Direction.SOUTH, "HackaIOL 2026", "ITBA x IOL", "", "Latverians");
		sign(level, o.offset(1, 2, 0), Direction.EAST, "Invertí con", "criterio,", "no con apuro.", "- Latverians");
	}

	/** Original Latverians crest: green field, iron-gray mask with an eye slit, iron border. */
	private static void crest(ServerLevel level, BlockPos pos, BlockState state) {
		BlockEntity be = level.getBlockEntity(pos);
		if (be == null) {
			return;
		}
		HolderGetter<BannerPattern> patterns = level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN);
		BannerPatternLayers layers = new BannerPatternLayers.Builder()
				.addIfRegistered(patterns, BannerPatterns.RHOMBUS_MIDDLE, DyeColor.LIGHT_GRAY) // mask face
				.addIfRegistered(patterns, BannerPatterns.STRIPE_MIDDLE, DyeColor.BLACK)      // eye slit
				.addIfRegistered(patterns, BannerPatterns.TRIANGLE_BOTTOM, DyeColor.GRAY)     // jaw plate
				.addIfRegistered(patterns, BannerPatterns.STRIPE_TOP, DyeColor.GREEN)         // hood
				.addIfRegistered(patterns, BannerPatterns.BORDER, DyeColor.GRAY)              // iron frame
				.build();
		ItemStack stack = new ItemStack(Items.BANNER.green());
		stack.set(DataComponents.BANNER_PATTERNS, layers);
		be.applyComponentsFromItemStack(stack);
		be.setChanged();
		level.sendBlockUpdated(pos, state, state, 3);
	}

	private static void sign(ServerLevel level, BlockPos pos, Direction facing, String l1, String l2, String l3, String l4) {
		BlockState state = Blocks.DARK_OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, facing);
		level.setBlock(pos, state, FLAGS);
		if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
			List<Component> lines = List.of(Component.literal(l1), Component.literal(l2), Component.literal(l3), Component.literal(l4));
			sign.setText(new SignText(lines, lines, DyeColor.LIME, true), SignTextSlot.FRONT);
			sign.setChanged();
			level.sendBlockUpdated(pos, state, state, 3);
		}
	}
}

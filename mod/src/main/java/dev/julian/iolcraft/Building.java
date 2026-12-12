package dev.julian.iolcraft;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.DaylightDetectorBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * The "Edificio IOL": a stone temple of finance inspired by the old New York Stock Exchange on Wall
 * Street. Raised podium, wide quartz staircase, six tall columns, a triangular pediment with a big
 * "IOL" in white quartz on purple (as in the IOL Craft logo) flanked by purple banners, gold accents, an iron gate that opens by itself
 * (pressure plates), and vanilla redstone night lights (inverted daylight detectors on lamps).
 * Desert villages get a sandstone version; snowy villages get snow on the cornice and plaza.
 *
 * Local coordinates: lx = across (walls at +-HALF_W), lz = depth (0 = facade wall with the gate,
 * DEPTH = back wall; negative = portico, stairs and plaza), ly = height (0 = hall floor level, the
 * floor blocks are at ly -1). The podium raises the hall 2 blocks above the plaza (plaza blocks at
 * ly -3). The front faces {@code front} (towards the bell).
 *
 * Footprint used by the site finder ({@link Halls}): lx -10..10, lz -9..15, up to ly 17.
 */
public final class Building {
	public static final int HALF_W = 8;    // side walls at lx = +-8
	public static final int DEPTH = 13;    // facade wall at lz = 0, back wall at lz = 13
	public static final int MIN_X = -10, MAX_X = 10, MIN_Z = -9, MAX_Z = 15, TOP_Y = 17;
	public static final int PODIUM = 2;    // hall floor is 2 blocks above the plaza
	private static final int WALL_TOP = 9; // wall rows ly 0..9, ceiling/roof deck at ly 10
	private static final int DECK = WALL_TOP + 1;
	private static final int FLAGS = 2 | 16; // send to clients, skip neighbour shape updates (keeps doors/lanterns)

	/** Biome-dependent stone set. */
	private record Palette(Block wall, Block trim, Block base, Block plazaA, Block plazaB, Block steps, Block post) {}

	private static final Palette STONE = new Palette(Blocks.STONE_BRICKS, Blocks.POLISHED_ANDESITE, Blocks.DEEPSLATE_TILES,
			Blocks.POLISHED_ANDESITE, Blocks.STONE_BRICKS, Blocks.SMOOTH_QUARTZ_STAIRS, Blocks.STONE_BRICK_WALL);
	private static final Palette SAND = new Palette(Blocks.CUT_SANDSTONE, Blocks.SMOOTH_SANDSTONE, Blocks.CHISELED_SANDSTONE,
			Blocks.SMOOTH_SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.SMOOTH_SANDSTONE_STAIRS, Blocks.SANDSTONE_WALL);

	private final ServerLevel level;
	private final BlockPos origin; // front-center of the facade, at hall floor level
	private final Direction front, back, right, left;
	private final Palette pal;
	private final boolean snowy;

	private Building(ServerLevel level, BlockPos origin, Direction front) {
		this.level = level;
		this.origin = origin;
		this.front = front;
		this.back = front.getOpposite();
		this.right = front.getClockWise();
		this.left = right.getOpposite();
		Holder<Biome> biome = level.getBiome(origin.getX(), origin.getY(), origin.getZ());
		this.pal = biome.is(BiomeTags.HAS_VILLAGE_DESERT) ? SAND : STONE;
		this.snowy = biome.is(BiomeTags.HAS_VILLAGE_SNOWY);
	}

	/** {@code origin}: front-center of the facade at hall floor level (plaza level + {@link #PODIUM}). */
	public static void build(ServerLevel level, BlockPos origin, Direction front) {
		Building b = new Building(level, origin, front);
		b.foundationAndClear();
		b.floor();
		b.stairsAndPlaza();
		b.walls();
		b.portico();
		b.roof();
		b.pediment();
		b.lights();
		b.vault();
		b.interior();
		if (b.snowy) {
			b.snow();
		}
		b.connectShapes();
		b.villagers();
	}

	// ---------------------------------------------------------------- helpers

	private BlockPos at(int lx, int ly, int lz) {
		return origin.relative(right, lx).relative(back, lz).above(ly);
	}

	private void put(int lx, int ly, int lz, BlockState state) {
		level.setBlock(at(lx, ly, lz), state, FLAGS);
	}

	private void put(int lx, int ly, int lz, Block block) {
		put(lx, ly, lz, block.defaultBlockState());
	}

	private void fill(int x1, int y1, int z1, int x2, int y2, int z2, BlockState state) {
		for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
			for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
				for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
					put(x, y, z, state);
				}
			}
		}
	}

	private void fill(int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
		fill(x1, y1, z1, x2, y2, z2, block.defaultBlockState());
	}

	private BlockState stairs(Block block, Direction facing, Half half) {
		return block.defaultBlockState().setValue(StairBlock.FACING, facing).setValue(StairBlock.HALF, half);
	}

	private BlockState slab(Block block, SlabType type) {
		return block.defaultBlockState().setValue(SlabBlock.TYPE, type);
	}

	private BlockState hangingLantern() {
		return Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
	}

	/** Surface level of the site at depth lz: podium top, the two steps, or the plaza. */
	private static int surface(int lz) {
		return lz >= -5 ? -1 : lz == -6 ? -2 : -3;
	}

	// ---------------------------------------------------------------- parts

	private void foundationAndClear() {
		for (int lx = MIN_X; lx <= MAX_X; lx++) {
			for (int lz = MIN_Z; lz <= MAX_Z; lz++) {
				int top = surface(lz);
				for (int ly = top + 1; ly <= TOP_Y + 3; ly++) {
					put(lx, ly, lz, Blocks.AIR);
				}
				// solid podium / plaza down to the ground (max 20 blocks)
				for (int ly = top; ly >= top - 20; ly--) {
					BlockState below = level.getBlockState(at(lx, ly, lz));
					if (ly < top && !below.isAir() && !below.liquid() && !below.canBeReplaced()) {
						break;
					}
					put(lx, ly, lz, pal.base());
				}
			}
		}
	}

	private void floor() {
		for (int lx = -HALF_W - 1; lx <= HALF_W + 1; lx++) {
			for (int lz = -4; lz <= DEPTH + 1; lz++) {
				boolean inside = Math.abs(lx) < HALF_W && lz > 0 && lz < DEPTH;
				Block b;
				if (lz < 0) {
					b = Math.floorMod(lx, 2) == 0 ? pal.trim() : Blocks.SMOOTH_QUARTZ; // portico
				} else if (!inside) {
					b = pal.base();
				} else if (Math.abs(lx) == HALF_W - 1 || lz == 1 || lz == DEPTH - 1) {
					b = Blocks.DEEPSLATE_TILES; // border of the trading floor
				} else {
					b = Math.floorMod(lx + lz, 2) == 0 ? Blocks.SMOOTH_QUARTZ : Blocks.POLISHED_DEEPSLATE; // marble checker
				}
				put(lx, -1, lz, b);
			}
		}
	}

	private void stairsAndPlaza() {
		// two grand steps across the whole front, with stone cheeks
		for (int lx = -HALF_W - 1; lx <= HALF_W + 1; lx++) {
			put(lx, -1, -5, stairs(pal.steps(), back, Half.BOTTOM));
			put(lx, -2, -6, stairs(pal.steps(), back, Half.BOTTOM));
		}
		for (int side : new int[] {-1, 1}) {
			put(side * (HALF_W + 2), -1, -5, pal.base());
			put(side * (HALF_W + 2), -2, -6, pal.base());
		}
		// plaza
		for (int lx = MIN_X; lx <= MAX_X; lx++) {
			for (int lz = MIN_Z; lz <= -7; lz++) {
				put(lx, -3, lz, Math.floorMod(lx + lz, 2) == 0 ? pal.plazaA() : pal.plazaB());
			}
		}
		// two small trees in planters
		for (int side : new int[] {-1, 1}) {
			int tx = side * 5, tz = -8;
			put(tx, -3, tz, Blocks.GRASS_BLOCK);
			BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					for (int ly = 0; ly <= 1; ly++) {
						put(tx + dx, ly, tz + dz, leaves);
					}
				}
			}
			put(tx, 2, tz, leaves);
			for (int ly = -2; ly <= 1; ly++) {
				put(tx, ly, tz, Blocks.OAK_LOG);
			}
			// low planter rim
			put(tx - 1, -2, tz, slab(Blocks.SMOOTH_STONE_SLAB, SlabType.BOTTOM));
			put(tx + 1, -2, tz, slab(Blocks.SMOOTH_STONE_SLAB, SlabType.BOTTOM));
		}
	}

	private boolean pilasterFront(int lx) {
		int a = Math.abs(lx);
		return a == 2 || a == 5 || a == HALF_W;
	}

	private boolean pilasterSide(int lz) {
		return lz == 0 || lz == 4 || lz == 9 || lz == DEPTH;
	}

	private void walls() {
		for (int lx = -HALF_W; lx <= HALF_W; lx++) {
			for (int lz = 0; lz <= DEPTH; lz++) {
				boolean side = Math.abs(lx) == HALF_W, frontWall = lz == 0, backWall = lz == DEPTH;
				if (!side && !frontWall && !backWall) {
					continue;
				}
				boolean pilaster = side ? pilasterSide(lz) : pilasterFront(lx);
				for (int ly = 0; ly <= WALL_TOP; ly++) {
					Block b;
					if (ly == 0) {
						b = pal.base();
					} else if (pilaster) {
						b = ly == WALL_TOP ? Blocks.CHISELED_QUARTZ_BLOCK : Blocks.QUARTZ_PILLAR;
					} else if (ly == 7) {
						b = pal.trim(); // string course
					} else if (ly >= 2 && ly <= 6 && window(lx, lz)) {
						b = Blocks.GLASS_PANE;
					} else {
						b = pal.wall();
					}
					put(lx, ly, lz, b);
				}
			}
		}
		// the Pizarra backdrop inside the back wall
		fill(-3, 1, DEPTH, 3, 4, DEPTH, Blocks.POLISHED_BLACKSTONE);

		// the iron gate: iron door between iron-bar grilles, opened by pressure plates on both sides
		BlockState door = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, back);
		put(0, 0, 0, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		put(0, 1, 0, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
		for (int lx = -1; lx <= 1; lx += 2) {
			fill(lx, 0, 0, lx, 2, 0, Blocks.IRON_BARS);
		}
		put(0, 2, 0, Blocks.IRON_BARS);
		fill(-1, 3, 0, 1, 3, 0, Blocks.CHISELED_QUARTZ_BLOCK);
		put(0, 4, 0, Blocks.GOLD_BLOCK); // keystone
		put(0, 0, -1, Blocks.STONE_PRESSURE_PLATE);
		put(0, 0, 1, Blocks.STONE_PRESSURE_PLATE);
		wallSign(0, 3, -1, front, "", "Edificio IOL", "Bolsa de la aldea", "");
	}

	private static boolean window(int lx, int lz) {
		int a = Math.abs(lx);
		if (lz == 0) {
			return a == 3 || a == 4 || a == 6 || a == 7;
		}
		if (lz == DEPTH) {
			return a == 6; // small back windows beside the Pizarra
		}
		return lz == 2 || lz == 6 || lz == 7 || lz == 11;
	}

	/** Six free-standing columns in front of the facade, holding the entablature. */
	private void portico() {
		for (int lx : new int[] {-8, -5, -2, 2, 5, 8}) {
			put(lx, 0, -3, Blocks.QUARTZ_BRICKS);                    // base
			fill(lx, 1, -3, lx, WALL_TOP - 2, -3, Blocks.QUARTZ_PILLAR); // shaft
			put(lx, WALL_TOP - 1, -3, Blocks.CHISELED_QUARTZ_BLOCK);  // capital
		}
		// entablature (architrave + frieze) over the columns, and the portico ceiling
		fill(-HALF_W - 1, WALL_TOP, -4, HALF_W + 1, WALL_TOP, -1, Blocks.SMOOTH_QUARTZ);
		for (int lx = -HALF_W - 1; lx <= HALF_W + 1; lx++) {
			boolean overColumn = lx == -8 || lx == -5 || lx == -2 || lx == 2 || lx == 5 || lx == 8;
			put(lx, WALL_TOP, -4, overColumn ? Blocks.CHISELED_QUARTZ_BLOCK : Blocks.QUARTZ_BRICKS);
		}
		put(0, WALL_TOP, -4, Blocks.GOLD_BLOCK);
		// lanterns hanging inside the portico
		for (int lx : new int[] {-6, 0, 6}) {
			put(lx, WALL_TOP - 1, -2, hangingLantern());
		}
	}

	/** Flat deck over the hall with a corbelled cornice, then a stone gable roof running front to back. */
	private void roof() {
		for (int lx = -HALF_W - 1; lx <= HALF_W + 1; lx++) {
			for (int lz = -4; lz <= DEPTH + 1; lz++) {
				put(lx, DECK, lz, lz <= 0 ? Blocks.SMOOTH_QUARTZ : pal.wall());
			}
		}
		// cornice: upside-down stairs all around, bottom half against the building
		for (int lx = -HALF_W - 2; lx <= HALF_W + 2; lx++) {
			put(lx, DECK, -5, stairs(Blocks.SMOOTH_QUARTZ_STAIRS, back, Half.TOP));
			put(lx, DECK, DEPTH + 2, stairs(Blocks.SMOOTH_QUARTZ_STAIRS, front, Half.TOP));
		}
		for (int lz = -4; lz <= DEPTH + 1; lz++) {
			put(-HALF_W - 2, DECK, lz, stairs(Blocks.SMOOTH_QUARTZ_STAIRS, right, Half.TOP));
			put(HALF_W + 2, DECK, lz, stairs(Blocks.SMOOTH_QUARTZ_STAIRS, left, Half.TOP));
		}
		// gable roof of deepslate tiles: half-width 9,7,5,3,1 on rows ly 11..15
		for (int k = 0; HALF_W + 1 - 2 * k >= 1; k++) {
			int hw = HALF_W + 1 - 2 * k, ly = DECK + 1 + k;
			for (int lz = -3; lz <= DEPTH + 1; lz++) {
				put(-hw, ly, lz, stairs(Blocks.DEEPSLATE_TILE_STAIRS, right, Half.BOTTOM));
				put(hw, ly, lz, stairs(Blocks.DEEPSLATE_TILE_STAIRS, left, Half.BOTTOM));
				put(-(hw - 1), ly, lz, Blocks.DEEPSLATE_TILES);
				put(hw - 1, ly, lz, Blocks.DEEPSLATE_TILES);
			}
		}
		for (int lz = -3; lz <= DEPTH + 1; lz++) { // ridge cap
			put(0, DECK + 6, lz, slab(Blocks.DEEPSLATE_TILE_SLAB, SlabType.BOTTOM));
		}
	}

	/** Front pediment (white quartz triangle) with the big IOL, and a plain back gable. */
	private void pediment() {
		for (int k = 0; HALF_W + 1 - 2 * k >= 1; k++) {
			int hw = HALF_W + 1 - 2 * k, ly = DECK + 1 + k;
			for (int lx = -hw; lx <= hw; lx++) {
				boolean edge = Math.abs(lx) == hw;
				put(lx, ly, -4, edge ? stairs(Blocks.SMOOTH_QUARTZ_STAIRS, lx < 0 ? right : left, Half.BOTTOM)
						: Blocks.CONCRETE.purple().defaultBlockState()); // logo: purple tympanum
				put(lx, ly, DEPTH + 1, edge ? stairs(Blocks.DEEPSLATE_TILE_STAIRS, lx < 0 ? right : left, Half.BOTTOM)
						: pal.wall().defaultBlockState());
			}
		}
		put(0, DECK + 6, -4, Blocks.EMERALD_BLOCK); // logo: emerald on the apex
		// "IOL" in blue concrete, 3 rows tall (ly 11..13), centred on the tympanum
		Block blue = Blocks.QUARTZ_BLOCK; // logo: white quartz letters on purple
		String[] rows = { // top to bottom; x from -4 to 3
				"I.OOO.L.",
				"I.O.O.L.",
				"I.OOO.LL"};
		for (int r = 0; r < rows.length; r++) {
			for (int i = 0; i < rows[r].length(); i++) {
				if (rows[r].charAt(i) != '.') {
					put(i - 4, DECK + 3 - r, -4, blue);
				}
			}
		}
		// light-blue underline and blue banners either side of the letters
		for (int lx = -4; lx <= 3; lx++) {
			put(lx, DECK + 1, -5, slab(Blocks.SMOOTH_QUARTZ_SLAB, SlabType.BOTTOM));
		}
		put(-5, DECK + 1, -4, Blocks.GOLD_BLOCK);
		put(4, DECK + 1, -4, Blocks.GOLD_BLOCK);
		for (int lx : new int[] {-6, 6}) {
			put(lx, DECK + 2, -5, Blocks.WALL_BANNER.purple().defaultBlockState().setValue(WallBannerBlock.FACING, front));
		}
	}

	/** Mumbo-style night lights: redstone lamps under inverted daylight detectors switch on at dusk. */
	private void lights() {
		BlockState detector = Blocks.DAYLIGHT_DETECTOR.defaultBlockState().setValue(DaylightDetectorBlock.INVERTED, true);
		// floodlights on the cornice, lighting the IOL pediment
		for (int lx : new int[] {-8, 8}) {
			put(lx, DECK + 1, -5, Blocks.REDSTONE_LAMP);
			put(lx, DECK + 2, -5, detector);
		}
		// lamp posts: on the podium corners and on the plaza
		for (int side : new int[] {-1, 1}) {
			lampPost(side * 9, -4, 0);
			lampPost(side * 9, -8, -2);
			lampPost(side * 2, -8, -2);
		}
	}

	private void lampPost(int lx, int lz, int groundLy) {
		fill(lx, groundLy, lz, lx, groundLy + 1, lz, pal.post());
		put(lx, groundLy + 2, lz, Blocks.REDSTONE_LAMP);
		put(lx, groundLy + 3, lz, Blocks.DAYLIGHT_DETECTOR.defaultBlockState().setValue(DaylightDetectorBlock.INVERTED, true));
	}

	private void snow() {
		BlockState snow = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 2);
		for (int lx = -HALF_W - 2; lx <= HALF_W + 2; lx++) {
			if (Math.abs(lx) > 8) { // keep the IOL underline, banners and floodlights clear
				put(lx, DECK + 1, -5, snow);
			}
			put(lx, DECK + 1, DEPTH + 2, snow);
		}
		for (int lz = -4; lz <= DEPTH + 1; lz++) {
			put(-HALF_W - 2, DECK + 1, lz, snow);
			put(HALF_W + 2, DECK + 1, lz, snow);
		}
		for (int lx = MIN_X; lx <= MAX_X; lx++) {
			for (int lz = MIN_Z; lz <= -7; lz++) {
				if (level.getBlockState(at(lx, -2, lz)).isAir()) {
					put(lx, -2, lz, snow);
				}
			}
		}
	}

	/** Blocks were placed without shape updates; let panes, bars, walls and fences connect to their neighbours. */
	private void connectShapes() {
		for (int lx = MIN_X; lx <= MAX_X; lx++) {
			for (int lz = MIN_Z; lz <= MAX_Z; lz++) {
				for (int ly = -3; ly <= TOP_Y; ly++) {
					BlockPos pos = at(lx, ly, lz);
					BlockState st = level.getBlockState(pos);
					if (st.getBlock() instanceof CrossCollisionBlock || st.getBlock() instanceof WallBlock) {
						level.setBlock(pos, Block.updateFromNeighbourShapes(st, level, pos), FLAGS);
					}
				}
			}
		}
	}

	private void interior() {
		// columned hall: two rows of quartz columns
		for (int lx : new int[] {-4, 4}) {
			for (int lz : new int[] {2, 6, 10}) {
				put(lx, 0, lz, Blocks.QUARTZ_BRICKS);
				fill(lx, 1, lz, lx, WALL_TOP - 1, lz, Blocks.QUARTZ_PILLAR);
				put(lx, WALL_TOP, lz, Blocks.CHISELED_QUARTZ_BLOCK);
			}
		}
		// chandeliers: lanterns on chains from the ceiling
		for (int lz : new int[] {3, 11}) {
			fill(0, 7, lz, 0, WALL_TOP, lz, Blocks.IRON_CHAIN);
			put(0, 6, lz, hangingLantern());
		}
		// red carpet from the gate to the Terminal
		for (int lz = 2; lz <= 4; lz++) {
			put(0, 0, lz, Blocks.CARPET.red());
		}
		// Terminal IOL on a raised platform
		fill(-1, 0, 6, 1, 0, 8, slab(Blocks.STONE_BRICK_SLAB, SlabType.BOTTOM));
		put(0, 0, 7, Blocks.LODESTONE);
		standingSign(0, 0, 5, front, "", "Terminal IOL", "Clic derecho", "");
		// quote board (Pizarra) on the back wall
		String[] board = {"CEDEARs", "Pizarra IOL", "Acciones", "Bonos", "FCI"};
		BlockPos[] boardSigns = new BlockPos[board.length];
		for (int i = 0; i < board.length; i++) {
			wallSign(i - 2, 2, DEPTH - 1, front, "", board[i], i == 1 ? "Precios en la" : "", i == 1 ? "Terminal" : "");
			boardSigns[i] = at(i - 2, 2, DEPTH - 1);
		}
		Board.register(level.getServer(), boardSigns); // live prices every ~60 s
		put(0, 4, DEPTH - 1, Blocks.GOLD_BLOCK.defaultBlockState()); // crest over the board
		// library corners
		for (int side : new int[] {-1, 1}) {
			fill(side * 7, 0, DEPTH - 1, side * 7, 2, DEPTH - 1, Blocks.BOOKSHELF);
			fill(side * 6, 0, DEPTH - 1, side * 6, 1, DEPTH - 1, Blocks.BOOKSHELF);
		}
		put(3, 0, DEPTH - 2, Blocks.LECTERN.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, front));
		put(-3, 0, DEPTH - 2, Blocks.POTTED_BLUE_ORCHID);
	}

	/**
	 * Bóveda IOL: a secret deepslate-and-gold vault under the hall, reached by a trapdoor in the floor
	 * behind the Terminal (under the Pizarra). Its lever on gilded blackstone switches the orders mode
	 * (see {@link Vault}); vanilla redstone lights the lamps around it.
	 */
	private void vault() {
		// shell: walls lx +-4, lz 2..10, floor ly -7, ceiling ly -2 (right under the hall floor)
		for (int lx = -4; lx <= 4; lx++) {
			for (int lz = 2; lz <= 10; lz++) {
				for (int ly = -7; ly <= -2; ly++) {
					boolean shell = Math.abs(lx) == 4 || lz == 2 || lz == 10 || ly == -7 || ly == -2;
					boolean corner = Math.abs(lx) == 4 && (lz == 2 || lz == 10);
					Block b = !shell ? Blocks.AIR
							: corner ? Blocks.GOLD_BLOCK
							: ly == -7 ? (Math.floorMod(lx + lz, 2) == 0 ? Blocks.POLISHED_DEEPSLATE : Blocks.DEEPSLATE_TILES)
							: ly == -2 ? Blocks.DEEPSLATE_TILES
							: (ly == -3 || ly == -6) ? Blocks.POLISHED_DEEPSLATE : Blocks.DEEPSLATE_BRICKS;
					put(lx, ly, lz, b);
				}
			}
		}
		put(0, -7, 6, Blocks.GOLD_BLOCK);
		// emerald reserves along the side walls, behind iron bars
		for (int side : new int[] {-1, 1}) {
			for (int lz = 4; lz <= 8; lz += 2) {
				put(side * 4, -5, lz, Blocks.EMERALD_BLOCK);
				put(side * 4, -4, lz, Blocks.EMERALD_BLOCK);
				put(side * 3, -5, lz, Blocks.IRON_BARS);
				put(side * 3, -4, lz, Blocks.IRON_BARS);
			}
		}
		put(0, -3, 6, Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
		// secret entrance: trapdoor in the floor + ladder down the back wall
		put(0, -1, 9, Blocks.SPRUCE_TRAPDOOR.defaultBlockState()
				.setValue(HorizontalDirectionalBlock.FACING, front).setValue(TrapDoorBlock.HALF, Half.TOP));
		for (int ly = -6; ly <= -2; ly++) {
			put(0, ly, 9, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, front));
		}
		// the lever, on gilded blackstone in the front wall, with lamps around it
		put(0, -5, 2, Blocks.GILDED_BLACKSTONE);
		put(-1, -5, 2, Blocks.REDSTONE_LAMP);
		put(1, -5, 2, Blocks.REDSTONE_LAMP);
		put(0, -4, 2, Blocks.REDSTONE_LAMP);
		put(0, -5, 3, Blocks.LEVER.defaultBlockState()
				.setValue(FaceAttachedHorizontalDirectionalBlock.FACE, AttachFace.WALL)
				.setValue(FaceAttachedHorizontalDirectionalBlock.FACING, back));
		wallSign(-2, -5, 3, back, "Bóveda IOL", "Lámparas ON:", "órdenes al", "SIMULADOR IOL");
		wallSign(2, -5, 3, back, "Lámparas OFF:", "modo DEMO", "(solo validar)", "Solo operadores");
		Vault.sync(level, at(0, -5, 3));
	}

	private void villagers() {
		stall(-6, 4, Blocks.BLAST_FURNACE, VillagerProfession.ARMORER, "Herrero");
		stall(6, 4, Blocks.CARTOGRAPHY_TABLE, VillagerProfession.CARTOGRAPHER, "Cartógrafo");
		stall(-6, 8, Blocks.BREWING_STAND, VillagerProfession.CLERIC, "Clérigo");
		stall(6, 8, Blocks.BARREL, VillagerProfession.NITWIT, "Aldeano tonto");
		// spec 3.3: all six professions (farmer = FCI, librarian = bonds and letras)
		stall(-6, 11, Blocks.COMPOSTER, VillagerProfession.FARMER, "Granjero");
		stall(6, 11, Blocks.LECTERN, VillagerProfession.LIBRARIAN, "Bibliotecario");
	}

	private void stall(int lx, int lz, Block job, ResourceKey<VillagerProfession> profession, String name) {
		int side = Integer.signum(lx);
		put(lx + side, 0, lz, job);                                         // workstation against the wall
		put(lx - side, 0, lz, slab(Blocks.SPRUCE_SLAB, SlabType.TOP));      // counter
		put(lx - side, 1, lz, Blocks.LANTERN);                              // lantern on the counter
		put(lx, 0, lz - 1, Blocks.SPRUCE_FENCE);                            // stall posts
		put(lx, 0, lz + 1, Blocks.SPRUCE_FENCE);

		Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
		if (villager == null) {
			return;
		}
		BlockPos p = at(lx, 0, lz);
		float yaw = (side < 0 ? right : left).toYRot(); // face the middle of the hall
		villager.snapTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, yaw, 0f);
		villager.setYHeadRot(yaw);
		villager.setYBodyRot(yaw);
		villager.setVillagerData(villager.getVillagerData().withProfession(level.registryAccess(), profession));
		villager.setVillagerDataFinalized(true);
		villager.setNoAi(true);
		villager.setPersistenceRequired();
		villager.addTag(Offers.AGENT_TAG);
		villager.setCustomName(Component.literal(name));
		villager.setCustomNameVisible(true);
		level.addFreshEntity(villager);
		Offers.refresh(level.getServer(), villager);
	}

	private void standingSign(int lx, int ly, int lz, Direction facing, String l1, String l2, String l3, String l4) {
		int rotation = switch (facing) {
			case SOUTH -> 0;
			case WEST -> 4;
			case NORTH -> 8;
			default -> 12; // EAST
		};
		BlockPos pos = at(lx, ly, lz);
		BlockState state = Blocks.SPRUCE_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, rotation);
		level.setBlock(pos, state, FLAGS);
		writeSign(pos, state, l1, l2, l3, l4);
	}

	private void wallSign(int lx, int ly, int lz, Direction facing, String l1, String l2, String l3, String l4) {
		BlockPos pos = at(lx, ly, lz);
		BlockState state = Blocks.SPRUCE_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, facing);
		level.setBlock(pos, state, FLAGS);
		writeSign(pos, state, l1, l2, l3, l4);
	}

	private void writeSign(BlockPos pos, BlockState state, String l1, String l2, String l3, String l4) {
		BlockEntity be = level.getBlockEntity(pos);
		if (be instanceof SignBlockEntity sign) {
			List<Component> lines = List.of(Component.literal(l1), Component.literal(l2), Component.literal(l3), Component.literal(l4));
			sign.setText(new SignText(lines, lines, DyeColor.BLACK, false), SignTextSlot.FRONT);
			sign.setChanged();
			level.sendBlockUpdated(pos, state, state, 3);
		}
	}
}

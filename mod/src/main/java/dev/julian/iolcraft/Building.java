package dev.julian.iolcraft;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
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
 * The "Edificio IOL": a village building in a JeraCraft-like style (stone base with moss,
 * stripped spruce frame, calcite walls, dark oak gable roof, shutters, flower boxes, porch).
 *
 * Local coordinates: lx = across (-7..7, walls at +-7), lz = depth (0 = front wall with the door,
 * 10 = back wall), ly = height (0 = floor level). The front faces {@code front} (towards the bell).
 */
public final class Building {
	public static final int HALF_W = 7;   // walls at lx = +-7
	public static final int DEPTH = 10;   // walls at lz = 0 and 10
	private static final int WALL_TOP = 4; // wall rows ly 0..4
	private static final int FLAGS = 2 | 16; // send to clients, skip neighbour shape updates (keeps doors/lanterns)

	private final ServerLevel level;
	private final BlockPos origin; // front-center of the building, at floor level
	private final Direction front, back, right, left;

	private Building(ServerLevel level, BlockPos origin, Direction front) {
		this.level = level;
		this.origin = origin;
		this.front = front;
		this.back = front.getOpposite();
		this.right = front.getClockWise();
		this.left = right.getOpposite();
	}

	/** Footprint used by the site finder: lx -8..8, lz -4..11. */
	public static void build(ServerLevel level, BlockPos origin, Direction front) {
		Building b = new Building(level, origin, front);
		b.foundationAndClear();
		b.floor();
		b.walls();
		b.roof();
		b.porch();
		b.vault();
		b.interior();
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

	private static boolean mossy(int a, int b) {
		return Math.floorMod(a * 31 + b * 17, 5) == 0;
	}

	private BlockState stairs(Block block, Direction facing, Half half) {
		return block.defaultBlockState().setValue(StairBlock.FACING, facing).setValue(StairBlock.HALF, half);
	}

	private BlockState log(Direction.Axis axis) {
		return Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis);
	}

	private BlockState slab(Block block, SlabType type) {
		return block.defaultBlockState().setValue(SlabBlock.TYPE, type);
	}

	private BlockState shutter() {
		return Blocks.SPRUCE_TRAPDOOR.defaultBlockState()
				.setValue(HorizontalDirectionalBlock.FACING, front).setValue(TrapDoorBlock.OPEN, true);
	}

	private BlockState hangingLantern() {
		return Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
	}

	/** Roof stair height at a given depth (front slope rises towards the ridge at lz = 5). */
	private static int roofY(int lz) {
		return lz <= 5 ? WALL_TOP + 1 + (lz + 1) : WALL_TOP + 1 + (DEPTH + 1 - lz);
	}

	// ---------------------------------------------------------------- parts

	private void foundationAndClear() {
		for (int lx = -HALF_W - 1; lx <= HALF_W + 1; lx++) {
			for (int lz = -4; lz <= DEPTH + 1; lz++) {
				for (int ly = 0; ly <= 20; ly++) {
					put(lx, ly, lz, Blocks.AIR);
				}
				boolean ring = Math.abs(lx) == HALF_W + 1 || lz == -4 || lz == DEPTH + 1;
				Block base = mossy(lx, lz) ? Blocks.MOSSY_COBBLESTONE : Blocks.COBBLESTONE;
				// fill down to solid ground (max 16 blocks)
				for (int ly = -1; ly >= -16; ly--) {
					BlockState below = level.getBlockState(at(lx, ly, lz));
					if (ly < -1 && !below.isAir() && !below.liquid() && !below.canBeReplaced()) {
						break;
					}
					put(lx, ly, lz, ly == -1 ? (ring ? Blocks.DIRT_PATH : Blocks.STONE_BRICKS) : base);
				}
			}
		}
	}

	private void floor() {
		for (int lx = -HALF_W; lx <= HALF_W; lx++) {
			for (int lz = 0; lz <= DEPTH; lz++) {
				boolean border = Math.abs(lx) >= HALF_W - 1 || lz <= 1 || lz >= DEPTH - 1;
				Block b = border ? Blocks.DEEPSLATE_TILES
						: (lx == 0 && lz <= 5) ? Blocks.SPRUCE_PLANKS
						: Math.floorMod(lx + lz, 2) == 0 ? Blocks.POLISHED_ANDESITE : Blocks.STONE_BRICKS;
				put(lx, -1, lz, b);
			}
		}
	}

	private boolean pillar(int lx, int lz) {
		boolean side = Math.abs(lx) == HALF_W, frontBack = lz == 0 || lz == DEPTH;
		return (side && (lz == 0 || lz == 5 || lz == DEPTH)) || (frontBack && (Math.abs(lx) == HALF_W || Math.abs(lx) == 3));
	}

	private void walls() {
		for (int lx = -HALF_W; lx <= HALF_W; lx++) {
			for (int lz = 0; lz <= DEPTH; lz++) {
				boolean side = Math.abs(lx) == HALF_W, frontBack = lz == 0 || lz == DEPTH;
				if (!side && !frontBack) {
					continue;
				}
				for (int ly = 0; ly <= WALL_TOP; ly++) {
					BlockState s;
					if (pillar(lx, lz)) {
						s = log(Direction.Axis.Y);
					} else if (ly == WALL_TOP) {
						s = log(frontBack ? right.getAxis() : back.getAxis()); // horizontal beam
					} else if (ly == 0) {
						s = (mossy(lx, lz) ? Blocks.MOSSY_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
					} else if (window(lx, lz) && ly <= 2) {
						s = Blocks.GLASS_PANE.defaultBlockState();
					} else {
						s = Blocks.CALCITE.defaultBlockState();
					}
					put(lx, ly, lz, s);
				}
			}
		}
		// front door (spruce), facing into the building
		BlockState door = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, back);
		put(0, 0, 0, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		put(0, 1, 0, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));

		// shutters and flower boxes outside the front windows, shutters on the sides
		for (int span : new int[] {-1, 1}) {
			int a = span * 6, c = span * 4; // window spans lx 4..6 / -6..-4
			put(a + span, 1, -1, shutter());
			put(a + span, 2, -1, shutter());
			put(c - span, 1, -1, shutter());
			put(c - span, 2, -1, shutter());
			Block[] flowers = {Blocks.POTTED_POPPY, Blocks.POTTED_DANDELION, Blocks.POTTED_BLUE_ORCHID};
			for (int i = 0; i < 3; i++) {
				put(span * (4 + i), 0, -1, flowers[i]);
			}
		}
		// sign above the door
		wallSign(0, 2, -1, front, "", "Edificio IOL", "Inversiones", "");
	}

	private static boolean window(int lx, int lz) {
		if (lz == 0) {
			return Math.abs(lx) >= 4 && Math.abs(lx) <= 6 || Math.abs(lx) == 2;
		}
		if (lz == DEPTH) {
			return Math.abs(lx) >= 4 && Math.abs(lx) <= 6;
		}
		return (lz >= 2 && lz <= 3) || (lz >= 7 && lz <= 8);
	}

	private void roof() {
		BlockState plank = Blocks.DARK_OAK_PLANKS.defaultBlockState();
		for (int lx = -HALF_W - 1; lx <= HALF_W + 1; lx++) {
			for (int lz = -1; lz <= DEPTH + 1; lz++) {
				if (lz == 5) { // ridge
					put(lx, roofY(4), lz, plank);
					put(lx, roofY(4) + 1, lz, slab(Blocks.DARK_OAK_SLAB, SlabType.BOTTOM));
				} else {
					put(lx, roofY(lz), lz, stairs(Blocks.DARK_OAK_STAIRS, lz < 5 ? back : front, Half.BOTTOM));
				}
			}
			// upside-down stair trim under the eaves
			put(lx, WALL_TOP, -1, stairs(Blocks.DARK_OAK_STAIRS, front, Half.TOP));
			put(lx, WALL_TOP, DEPTH + 1, stairs(Blocks.DARK_OAK_STAIRS, back, Half.TOP));
		}
		// close the row between the front/back wall beams and the first roof stairs
		for (int lx = -HALF_W + 1; lx <= HALF_W - 1; lx++) {
			put(lx, WALL_TOP + 1, 0, Blocks.DARK_OAK_PLANKS);
			put(lx, WALL_TOP + 1, DEPTH, Blocks.DARK_OAK_PLANKS);
		}
		// gable ends (calcite triangle with a timber post and a round-ish window)
		for (int lx : new int[] {-HALF_W, HALF_W}) {
			for (int lz = 0; lz <= DEPTH; lz++) {
				int top = lz == 5 ? roofY(4) : roofY(lz); // ridge column ends under the ridge plank
				for (int ly = WALL_TOP + 1; ly < top; ly++) {
					boolean post = lz == 5;
					boolean win = (lz == 4 || lz == 6) && ly == WALL_TOP + 3;
					put(lx, ly, lz, post ? log(Direction.Axis.Y)
							: win ? Blocks.GLASS_PANE.defaultBlockState() : Blocks.CALCITE.defaultBlockState());
				}
			}
		}
	}

	private void porch() {
		fill(-2, -1, -3, 2, -1, -1, Blocks.SPRUCE_PLANKS.defaultBlockState());
		for (int lx = -1; lx <= 1; lx++) {
			put(lx, -1, -4, stairs(Blocks.STONE_BRICK_STAIRS, back, Half.BOTTOM));
		}
		for (int lx : new int[] {-2, 2}) {
			for (int ly = 0; ly <= 2; ly++) {
				put(lx, ly, -3, Blocks.SPRUCE_FENCE);
			}
		}
		fill(-2, 3, -3, 2, 3, -1, slab(Blocks.SPRUCE_SLAB, SlabType.BOTTOM));
		put(0, 2, -3, hangingLantern());
		put(-2, 3, -3, Blocks.SPRUCE_PLANKS);
		put(2, 3, -3, Blocks.SPRUCE_PLANKS);
	}

	private void interior() {
		// hanging lanterns on chains from the ridge
		for (int lx : new int[] {-4, 0, 4}) {
			for (int ly = 6; ly <= roofY(4) - 1; ly++) {
				put(lx, ly, 5, Blocks.IRON_CHAIN);
			}
			put(lx, 5, 5, hangingLantern());
		}
		// Terminal IOL on a raised stone platform
		fill(-1, 0, 6, 1, 0, 8, slab(Blocks.STONE_BRICK_SLAB, SlabType.BOTTOM));
		put(0, 0, 7, Blocks.LODESTONE);
		standingSign(0, 0, 5, front, "", "Terminal IOL", "Clic derecho", "");
		// quote board (Pizarra) on the back wall
		String[] board = {"CEDEARs", "Pizarra IOL", "Acciones", "Bonos", "FCI"};
		for (int i = 0; i < board.length; i++) {
			wallSign(i - 2, 2, DEPTH - 1, front, "", board[i], i == 1 ? "Precios en la" : "", i == 1 ? "Terminal" : "");
		}
		// library corner
		for (int side : new int[] {-1, 1}) {
			fill(side * 6, 0, DEPTH - 1, side * 6, 2, DEPTH - 1, Blocks.BOOKSHELF.defaultBlockState());
			fill(side * 5, 0, DEPTH - 1, side * 5, 1, DEPTH - 1, Blocks.BOOKSHELF.defaultBlockState());
		}
		put(3, 0, 8, Blocks.LECTERN.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, front));
		put(-3, 0, 8, Blocks.POTTED_BLUE_ORCHID);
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
		stall(-5, 3, Blocks.BLAST_FURNACE, VillagerProfession.ARMORER, "Herrero");
		stall(5, 3, Blocks.CARTOGRAPHY_TABLE, VillagerProfession.CARTOGRAPHER, "Cartógrafo");
		stall(-5, 7, Blocks.BREWING_STAND, VillagerProfession.CLERIC, "Clérigo");
		stall(5, 7, Blocks.BARREL, VillagerProfession.NITWIT, "Aldeano tonto");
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

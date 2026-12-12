package dev.julian.iolcraft;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;

/** Builds the "Edificio IOL" (vanilla village style) with the Terminal and four agent villagers. */
public final class Building {
	private static final int HX = 5; // half width  (x: -5..5 -> 11)
	private static final int HZ = 4; // half depth  (z: -4..4 -> 9)
	private static final int WALL = 4; // wall height

	private Building() {}

	public static void build(ServerPlayer player) {
		ServerLevel level = player.level();
		Direction dir = player.getDirection();
		BlockPos c = player.blockPosition().relative(dir, 9);
		int y = player.blockPosition().getY();

		for (int dx = -HX - 1; dx <= HX + 1; dx++) {
			for (int dz = -HZ - 1; dz <= HZ + 1; dz++) {
				// foundation under the floor where there is air
				for (int dy = 2; dy <= 5; dy++) {
					BlockPos below = new BlockPos(c.getX() + dx, y - dy, c.getZ() + dz);
					if (level.getBlockState(below).isAir()) {
						set(level, below, Blocks.COBBLESTONE);
					}
				}
				boolean inside = Math.abs(dx) <= HX && Math.abs(dz) <= HZ;
				set(level, new BlockPos(c.getX() + dx, y - 1, c.getZ() + dz),
						inside ? ((Math.abs(dx) == HX || Math.abs(dz) == HZ) ? Blocks.COBBLESTONE : Blocks.SPRUCE_PLANKS)
								: Blocks.DIRT_PATH);
				for (int dy = 0; dy <= WALL + 2; dy++) {
					set(level, new BlockPos(c.getX() + dx, y + dy, c.getZ() + dz), Blocks.AIR);
				}
			}
		}
		// walls
		for (int dx = -HX; dx <= HX; dx++) {
			for (int dz = -HZ; dz <= HZ; dz++) {
				boolean edgeX = Math.abs(dx) == HX, edgeZ = Math.abs(dz) == HZ;
				if (!edgeX && !edgeZ) {
					continue;
				}
				boolean corner = edgeX && edgeZ;
				boolean door = (edgeZ && dx == 0) || (edgeX && dz == 0);
				for (int dy = 0; dy < WALL; dy++) {
					BlockPos p = new BlockPos(c.getX() + dx, y + dy, c.getZ() + dz);
					Block b;
					if (corner || (edgeZ && Math.abs(dx) == 3) || (edgeX && Math.abs(dz) == 2)) {
						b = Blocks.OAK_LOG;                    // pillars
					} else if (door && dy < 2) {
						b = Blocks.AIR;                        // doorways
					} else if (dy == 0) {
						b = Blocks.COBBLESTONE;
					} else if (dy == 1 || dy == 2) {
						b = Blocks.GLASS_PANE;
					} else {
						b = Blocks.OAK_PLANKS;
					}
					set(level, p, b);
				}
			}
		}
		// roof + lights
		for (int dx = -HX; dx <= HX; dx++) {
			for (int dz = -HZ; dz <= HZ; dz++) {
				boolean light = Math.abs(dx) % 3 == 1 && Math.abs(dz) % 3 == 1;
				set(level, new BlockPos(c.getX() + dx, y + WALL, c.getZ() + dz), light ? Blocks.GLOWSTONE : Blocks.SPRUCE_PLANKS);
			}
		}
		// Terminal: lodestone with a sign in front
		BlockPos terminal = c;
		set(level, terminal, Blocks.LODESTONE);
		placeSign(level, terminal.relative(Direction.SOUTH), 0, "Terminal", "IOL", "Clic derecho");
		placeSign(level, terminal.relative(Direction.NORTH), 8, "Terminal", "IOL", "Clic derecho");

		// stalls: job block + fence lantern + villager
		stall(level, c, -3, -2, Blocks.BLAST_FURNACE, VillagerProfession.ARMORER, "Herrero", -90f);
		stall(level, c, 3, -2, Blocks.CARTOGRAPHY_TABLE, VillagerProfession.CARTOGRAPHER, "Cartógrafo", 90f);
		stall(level, c, -3, 2, Blocks.BREWING_STAND, VillagerProfession.CLERIC, "Clérigo", -90f);
		stall(level, c, 3, 2, Blocks.BARREL, VillagerProfession.NITWIT, "Aldeano tonto", 90f);

		player.sendSystemMessage(Component.literal("Se abrió el Edificio IOL frente a vos.").withStyle(net.minecraft.ChatFormatting.GREEN));
	}

	private static void stall(ServerLevel level, BlockPos c, int dx, int dz, Block job,
			ResourceKey<VillagerProfession> profession, String name, float yaw) {
		int side = Integer.signum(dx);
		set(level, c.offset(dx + side, 0, dz), job);
		set(level, c.offset(dx + side, 0, dz + (dz > 0 ? 1 : -1)), Blocks.OAK_FENCE);
		set(level, c.offset(dx + side, 1, dz + (dz > 0 ? 1 : -1)), Blocks.LANTERN);

		Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
		if (villager == null) {
			return;
		}
		villager.snapTo(c.getX() + dx + 0.5, c.getY(), c.getZ() + dz + 0.5, yaw, 0f);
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

	/** rotation 0 = text faces south, 8 = faces north. */
	private static void placeSign(ServerLevel level, BlockPos pos, int rotation, String l1, String l2, String l3) {
		BlockState state = Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, rotation);
		level.setBlockAndUpdate(pos, state);
		BlockEntity be = level.getBlockEntity(pos);
		if (be instanceof SignBlockEntity sign) {
			List<Component> lines = List.of(Component.empty(), Component.literal(l1), Component.literal(l2), Component.literal(l3));
			sign.setText(new SignText(lines, lines, DyeColor.BLACK, false), SignTextSlot.FRONT);
			sign.setChanged();
			level.sendBlockUpdated(pos, state, state, 3);
		}
	}

	private static void set(ServerLevel level, BlockPos pos, Block block) {
		level.setBlockAndUpdate(pos, block.defaultBlockState());
	}
}

package dev.julian.iolcraft;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class IolCraft implements ModInitializer {
	public static final String MOD_ID = "iolcraft";
	public static final String LOADED_TEXT = "IOL Craft loaded";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		IolConfig.load();
		// Load (not initialize) the classes our mixins target, so a broken hook fails at startup
		// instead of only when a world is opened.
		for (String name : new String[] {"net.minecraft.server.players.PlayerList",
				"net.minecraft.server.level.ServerPlayerGameMode", "net.minecraft.world.entity.npc.villager.Villager",
				"net.minecraft.world.entity.npc.villager.AbstractVillager", "net.minecraft.server.MinecraftServer"}) {
			try {
				Class.forName(name, false, IolCraft.class.getClassLoader());
			} catch (ClassNotFoundException e) {
				throw new IllegalStateException(name + " not found", e);
			}
		}
		LOGGER.info("[iolcraft] loaded! backend_url={}", IolConfig.backendUrl());
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}

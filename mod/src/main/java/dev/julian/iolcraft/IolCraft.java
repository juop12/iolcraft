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
		// Load (not initialize) the class our chat mixin targets, so a broken hook fails at startup
		// instead of only when a world is opened.
		try {
			Class.forName("net.minecraft.server.players.PlayerList", false, IolCraft.class.getClassLoader());
		} catch (ClassNotFoundException e) {
			throw new IllegalStateException("PlayerList not found", e);
		}
		LOGGER.info("[iolcraft] loaded! backend_url={}", IolConfig.backendUrl());
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}

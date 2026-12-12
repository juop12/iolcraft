package dev.julian.iolcraft;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

/** Reads config/iolcraft.properties in the game folder; creates it with defaults if missing. */
public final class IolConfig {
	private static final String DEFAULT_BACKEND_URL = "https://iolcraft-backend.onrender.com";
	private static String backendUrl = DEFAULT_BACKEND_URL;
	private static String accessKey = "";

	private IolConfig() {}

	public static void load() {
		Path file = FabricLoader.getInstance().getConfigDir().resolve("iolcraft.properties");
		Properties props = new Properties();
		try {
			if (Files.exists(file)) {
				try (InputStream in = Files.newInputStream(file)) {
					props.load(in);
				}
			} else {
				props.setProperty("backend_url", DEFAULT_BACKEND_URL);
				props.setProperty("access_key", "");
				Files.createDirectories(file.getParent());
				try (OutputStream out = Files.newOutputStream(file)) {
					props.store(out, "IOL Craft: backend URL and access key (the key is given to judges privately)");
				}
			}
		} catch (IOException e) {
			IolCraft.LOGGER.warn("[iolcraft] could not read/write {}: {}", file, e.toString());
		}
		String url = props.getProperty("backend_url", DEFAULT_BACKEND_URL).trim();
		backendUrl = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
		accessKey = props.getProperty("access_key", "").trim();
	}

	public static String accessKey() {
		return accessKey;
	}

	public static String backendUrl() {
		return backendUrl;
	}
}

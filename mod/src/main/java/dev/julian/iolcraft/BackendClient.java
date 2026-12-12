package dev.julian.iolcraft;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/** Async JSON calls to the agent backend (see docs/api-contract.md). Never blocks the server thread. */
public final class BackendClient {
	private static final HttpClient HTTP = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(5))
			.build();

	private BackendClient() {}

	public static CompletableFuture<JsonObject> post(String path, JsonObject body) {
		return send(HttpRequest.newBuilder(URI.create(IolConfig.backendUrl() + path))
				.header("Content-Type", "application/json; charset=utf-8")
				.POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)));
	}

	public static CompletableFuture<JsonObject> get(String pathAndQuery) {
		return send(HttpRequest.newBuilder(URI.create(IolConfig.backendUrl() + pathAndQuery)).GET());
	}

	public static String q(String value) {
		return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	private static CompletableFuture<JsonObject> send(HttpRequest.Builder builder) {
		HttpRequest request = builder
				.timeout(Duration.ofSeconds(120))
				.header("X-IOLCraft-Key", IolConfig.accessKey())
				.build();
		return HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
				.thenApply(response -> {
					if (response.statusCode() / 100 != 2) {
						throw new IllegalStateException("HTTP " + response.statusCode() + ": " + response.body());
					}
					return JsonParser.parseString(response.body()).getAsJsonObject();
				});
	}
}

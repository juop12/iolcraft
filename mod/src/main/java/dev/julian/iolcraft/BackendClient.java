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
		HttpRequest request = HttpRequest.newBuilder(URI.create(IolConfig.backendUrl() + path))
				.timeout(Duration.ofSeconds(120))
				.header("Content-Type", "application/json; charset=utf-8")
				.header("X-IOLCraft-Key", IolConfig.accessKey())
				.POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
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

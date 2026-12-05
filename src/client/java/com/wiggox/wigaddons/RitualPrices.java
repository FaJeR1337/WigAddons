package com.wiggox.wigaddons;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Live Bazaar prices, from Hypixel's public Bazaar data (no key needed): for every product what an instant buy costs and
 * what an instant sell pays. Fetched when asked and kept for half a minute, as the data is only updated every so often.
 */
public final class RitualPrices {
	private static final URI URL = URI.create("https://api.hypixel.net/v2/skyblock/bazaar");
	private static final long KEEP_MS = 30_000;
	private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	private static Map<String, RitualAltar.Quote> cached;
	private static long fetchedAt;

	private RitualPrices() {
	}

	/** The prices of every Bazaar product by id, from the cache when it is fresh. Completes with an exception when they can't be had. */
	public static CompletableFuture<Map<String, RitualAltar.Quote>> fetch() {
		if (cached != null && System.currentTimeMillis() - fetchedAt < KEEP_MS) {
			return CompletableFuture.completedFuture(cached);
		}
		HttpRequest request = HttpRequest.newBuilder(URL).timeout(Duration.ofSeconds(20)).header("Accept", "application/json").GET().build();
		return CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
			if (response.statusCode() != 200) {
				throw new IllegalStateException("the Bazaar answered " + response.statusCode());
			}
			Map<String, RitualAltar.Quote> prices = parse(response.body());
			cached = prices;
			fetchedAt = System.currentTimeMillis();
			return prices;
		});
	}

	/** The prices in the Bazaar's answer: quick_status has buyPrice (an instant buy) and sellPrice (an instant sell) for each product. */
	static Map<String, RitualAltar.Quote> parse(String json) {
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		if (!root.has("success") || !root.get("success").getAsBoolean()) {
			throw new IllegalStateException("the Bazaar data is not available");
		}
		Map<String, RitualAltar.Quote> prices = new HashMap<>();
		for (Map.Entry<String, JsonElement> product : root.getAsJsonObject("products").entrySet()) {
			JsonObject status = product.getValue().getAsJsonObject().getAsJsonObject("quick_status");
			if (status != null && status.has("buyPrice") && status.has("sellPrice")) {
				prices.put(product.getKey(), new RitualAltar.Quote(status.get("buyPrice").getAsDouble(), status.get("sellPrice").getAsDouble()));
			}
		}
		return prices;
	}
}

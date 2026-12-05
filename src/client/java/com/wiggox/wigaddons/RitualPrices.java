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
 * what an instant sell pays, from the best offers on the book. Fetched when asked and kept for ten seconds.
 */
public final class RitualPrices {
	private static final String URL = "https://api.hypixel.net/v2/skyblock/bazaar";
	private static final long KEEP_MS = 10_000;
	private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	private static Map<String, RitualAltar.Quote> cached;
	private static long fetchedAt;
	private static long dataTime;

	private RitualPrices() {
	}

	/** The prices of every Bazaar product by id, from the cache when it is fresh. Completes with an exception when they can't be had. */
	public static CompletableFuture<Map<String, RitualAltar.Quote>> fetch() {
		if (cached != null && System.currentTimeMillis() - fetchedAt < KEEP_MS) {
			return CompletableFuture.completedFuture(cached);
		}
		// the answer is cached for minutes in front of the API, unless the address is a new one every time
		URI uri = URI.create(URL + "?t=" + System.currentTimeMillis());
		HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).header("Accept", "application/json").header("Cache-Control", "no-cache").GET().build();
		return CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
			if (response.statusCode() != 200) {
				throw new IllegalStateException("the Bazaar answered " + response.statusCode());
			}
			Map<String, RitualAltar.Quote> prices = parse(response.body());
			try {
				dataTime = JsonParser.parseString(response.body()).getAsJsonObject().get("lastUpdated").getAsLong();
			} catch (RuntimeException e) {
				dataTime = 0;
			}
			cached = prices;
			fetchedAt = System.currentTimeMillis();
			return prices;
		});
	}

	/** How old the prices are, in seconds, by the time the Bazaar says they were made; -1 when it does not say. */
	public static long ageSeconds() {
		return dataTime <= 0 ? -1 : Math.max(0, (System.currentTimeMillis() - dataTime) / 1000);
	}

	private static double top(JsonObject product, String list, double fallback) {
		if (product.has(list) && product.get(list).isJsonArray() && !product.getAsJsonArray(list).isEmpty()) {
			return product.getAsJsonArray(list).get(0).getAsJsonObject().get("pricePerUnit").getAsDouble();
		}
		return fallback;
	}

	/** The prices in the Bazaar's answer: quick_status has buyPrice (an instant buy) and sellPrice (an instant sell) for each product. */
	static Map<String, RitualAltar.Quote> parse(String json) {
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		if (!root.has("success") || !root.get("success").getAsBoolean()) {
			throw new IllegalStateException("the Bazaar data is not available");
		}
		Map<String, RitualAltar.Quote> prices = new HashMap<>();
		for (Map.Entry<String, JsonElement> product : root.getAsJsonObject("products").entrySet()) {
			JsonObject item = product.getValue().getAsJsonObject();
			JsonObject status = item.getAsJsonObject("quick_status");
			if (status != null && status.has("buyPrice") && status.has("sellPrice")) {
				// the first of each list is what is really on offer (the quick status averages the top of the book, which is far off for thin products):
				// buy_summary starts with the lowest sell offer, sell_summary with the highest buy order
				prices.put(product.getKey(), new RitualAltar.Quote(top(item, "buy_summary", status.get("buyPrice").getAsDouble()), top(item, "sell_summary", status.get("sellPrice").getAsDouble())));
			}
		}
		return prices;
	}
}

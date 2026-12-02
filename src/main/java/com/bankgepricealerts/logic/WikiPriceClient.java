package com.bankgepricealerts.logic;

import com.bankgepricealerts.model.PriceTimeseriesPoint;
import com.bankgepricealerts.model.SparklineRange;
import com.bankgepricealerts.model.WikiPriceEntry;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

@Slf4j
@Singleton
public class WikiPriceClient
{
	public static final String LATEST_URL = "https://prices.runescape.wiki/api/v1/osrs/latest";
	public static final String DAILY_24H_URL = "https://prices.runescape.wiki/api/v1/osrs/24h";
	public static final String TIMESERIES_URL = "https://prices.runescape.wiki/api/v1/osrs/timeseries";
	public static final String USER_AGENT =
		"Bank GE Price Alerts - RuneLite Plugin by Daniel Cook (github.com/cook0001/bank-ge-price-alerts)";

	private final OkHttpClient okHttpClient;
	private final Gson gson;
	private final Set<Call> activeCalls = ConcurrentHashMap.newKeySet();

	@Inject
	public WikiPriceClient(OkHttpClient okHttpClient, Gson gson)
	{
		this.okHttpClient = okHttpClient;
		this.gson = gson;
	}

	public void cancelActiveRequests()
	{
		for (Call call : activeCalls)
		{
			call.cancel();
		}
		activeCalls.clear();
	}

	@Value
	public static class LatestQuote
	{
		long high;
		long low;
		long highTime;
		long lowTime;
	}

	@Value
	public static class DailyQuote
	{
		long avgHigh;
		long avgLow;
		long highVolume;
		long lowVolume;
	}

	/**
	 * Fetches both OSRS Wiki /latest and /24h price feeds synchronously on a background thread.
	 * Never call on the RuneLite client thread or Swing EDT.
	 */
	public Map<Integer, WikiPriceEntry> fetchAllPrices() throws IOException
	{
		String latestBody = httpGet(LATEST_URL);
		String dailyBody = httpGet(DAILY_24H_URL);
		Map<Integer, LatestQuote> latest = parseLatestJson(gson, latestBody);
		Map<Integer, DailyQuote> daily = parse24hJson(gson, dailyBody);
		return mergeSnapshots(latest, daily);
	}

	/**
	 * Fetches OSRS Wiki /timeseries points for one item on a background thread.
	 * Never call on the RuneLite client thread or Swing EDT.
	 */
	public List<PriceTimeseriesPoint> fetchTimeseries(int itemId, SparklineRange range, long nowEpochSec) throws IOException
	{
		if (itemId <= 0 || range == null)
		{
			return Collections.emptyList();
		}
		String url = TIMESERIES_URL + "?timestep=" + range.getTimestep() + "&id=" + itemId;
		String body = httpGet(url);
		long minTimestampSec = nowEpochSec > range.getWindowSeconds()
			? nowEpochSec - range.getWindowSeconds()
			: 0L;
		return parseTimeseriesJson(gson, body, minTimestampSec);
	}

	public static List<PriceTimeseriesPoint> parseTimeseriesJson(Gson gson, String json, long minTimestampSec)
	{
		if (json == null || json.trim().isEmpty())
		{
			return Collections.emptyList();
		}
		try
		{
			JsonObject root = gson.fromJson(json, JsonObject.class);
			if (root == null || !root.has("data") || !root.get("data").isJsonArray())
			{
				return Collections.emptyList();
			}
			JsonArray arr = root.getAsJsonArray("data");
			List<PriceTimeseriesPoint> points = new ArrayList<>(arr.size());
			for (JsonElement el : arr)
			{
				if (el == null || !el.isJsonObject())
				{
					continue;
				}
				JsonObject obj = el.getAsJsonObject();
				long ts = getLongOrZero(obj, "timestamp");
				if (ts <= 0L || ts < minTimestampSec)
				{
					continue;
				}
				long avgHigh = getLongOrZero(obj, "avgHighPrice");
				long avgLow = getLongOrZero(obj, "avgLowPrice");
				if (avgHigh <= 0L && avgLow <= 0L)
				{
					continue;
				}
				long highVol = getLongOrZero(obj, "highPriceVolume");
				long lowVol = getLongOrZero(obj, "lowPriceVolume");
				points.add(new PriceTimeseriesPoint(ts, avgHigh, avgLow, highVol, lowVol));
			}
			points.sort(Comparator.comparingLong(PriceTimeseriesPoint::getTimestampSec));
			return Collections.unmodifiableList(points);
		}
		catch (JsonSyntaxException ex)
		{
			log.warn("Failed to parse OSRS Wiki timeseries payload", ex);
			return Collections.emptyList();
		}
	}

	private String httpGet(String url) throws IOException
	{
		Request request = new Request.Builder()
			.url(url)
			.header("User-Agent", USER_AGENT)
			.header("Accept", "application/json")
			.build();
		Call call = okHttpClient.newCall(request);
		activeCalls.add(call);
		try (Response response = call.execute())
		{
			if (!response.isSuccessful())
			{
				throw new IOException("OSRS Wiki API returned HTTP " + response.code() + " for " + url);
			}
			ResponseBody body = response.body();
			if (body == null)
			{
				throw new IOException("Empty response body from " + url);
			}
			return body.string();
		}
		finally
		{
			activeCalls.remove(call);
		}
	}

	public static Map<Integer, LatestQuote> parseLatestJson(Gson gson, String json) throws IOException
	{
		Map<Integer, LatestQuote> out = new HashMap<>(4096);
		JsonObject data = extractDataObject(gson, json, "/latest");
		for (Map.Entry<String, JsonElement> entry : data.entrySet())
		{
			int itemId = parseItemId(entry.getKey());
			if (itemId <= 0 || !entry.getValue().isJsonObject())
			{
				continue;
			}
			JsonObject obj = entry.getValue().getAsJsonObject();
			long high = getLongOrZero(obj, "high");
			long low = getLongOrZero(obj, "low");
			long highTime = getLongOrZero(obj, "highTime");
			long lowTime = getLongOrZero(obj, "lowTime");
			if (high > 0L || low > 0L)
			{
				out.put(itemId, new LatestQuote(high, low, highTime, lowTime));
			}
		}
		return out;
	}

	public static Map<Integer, DailyQuote> parse24hJson(Gson gson, String json) throws IOException
	{
		Map<Integer, DailyQuote> out = new HashMap<>(4096);
		JsonObject data = extractDataObject(gson, json, "/24h");
		for (Map.Entry<String, JsonElement> entry : data.entrySet())
		{
			int itemId = parseItemId(entry.getKey());
			if (itemId <= 0 || !entry.getValue().isJsonObject())
			{
				continue;
			}
			JsonObject obj = entry.getValue().getAsJsonObject();
			long avgHigh = getLongOrZero(obj, "avgHighPrice");
			long avgLow = getLongOrZero(obj, "avgLowPrice");
			long highVol = getLongOrZero(obj, "highPriceVolume");
			long lowVol = getLongOrZero(obj, "lowPriceVolume");
			if (avgHigh > 0L || avgLow > 0L)
			{
				out.put(itemId, new DailyQuote(avgHigh, avgLow, highVol, lowVol));
			}
		}
		return out;
	}

	public static Map<Integer, WikiPriceEntry> mergeSnapshots(
		Map<Integer, LatestQuote> latest,
		Map<Integer, DailyQuote> daily)
	{
		Set<Integer> allIds = new HashSet<>(latest.size() + daily.size());
		allIds.addAll(latest.keySet());
		allIds.addAll(daily.keySet());

		Map<Integer, WikiPriceEntry> merged = new HashMap<>(allIds.size() * 2);
		for (int id : allIds)
		{
			LatestQuote lq = latest.get(id);
			DailyQuote dq = daily.get(id);
			merged.put(id, new WikiPriceEntry(
				id,
				lq != null ? lq.getHigh() : 0L,
				lq != null ? lq.getLow() : 0L,
				lq != null ? lq.getHighTime() : 0L,
				lq != null ? lq.getLowTime() : 0L,
				dq != null ? dq.getAvgHigh() : 0L,
				dq != null ? dq.getAvgLow() : 0L,
				dq != null ? dq.getHighVolume() : 0L,
				dq != null ? dq.getLowVolume() : 0L
			));
		}
		return Collections.unmodifiableMap(merged);
	}

	private static JsonObject extractDataObject(Gson gson, String json, String endpointLabel) throws IOException
	{
		if (json == null || json.trim().isEmpty())
		{
			throw new IOException("Empty OSRS Wiki price payload from " + endpointLabel);
		}
		try
		{
			JsonObject root = gson.fromJson(json, JsonObject.class);
			if (root == null || !root.has("data") || !root.get("data").isJsonObject())
			{
				throw new IOException("Malformed OSRS Wiki price payload from " + endpointLabel + ": missing data object");
			}
			return root.getAsJsonObject("data");
		}
		catch (JsonSyntaxException ex)
		{
			throw new IOException("Invalid JSON in OSRS Wiki price payload from " + endpointLabel, ex);
		}
	}

	private static int parseItemId(String rawKey)
	{
		try
		{
			return Integer.parseInt(rawKey);
		}
		catch (NumberFormatException ex)
		{
			return -1;
		}
	}

	private static long getLongOrZero(JsonObject obj, String member)
	{
		if (!obj.has(member))
		{
			return 0L;
		}
		JsonElement el = obj.get(member);
		if (el == null || el.isJsonNull())
		{
			return 0L;
		}
		try
		{
			return el.getAsLong();
		}
		catch (RuntimeException ex)
		{
			return 0L;
		}
	}
}

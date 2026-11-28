package com.bankgepricealerts;

import com.bankgepricealerts.logic.AlertStorage;
import com.bankgepricealerts.logic.GpFormat;
import com.bankgepricealerts.logic.WikiPriceClient;
import com.bankgepricealerts.model.AccountMode;
import com.bankgepricealerts.model.PriceAlertRule;
import com.bankgepricealerts.model.PriceAlertRule.AlertCondition;
import com.bankgepricealerts.model.PriceBasis;
import com.bankgepricealerts.model.WikiPriceEntry;
import com.google.gson.Gson;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class WikiPriceParsingAndFormatTest
{
	private final Gson gson = new Gson();

	@Test
	public void parsesShorthandAndExactGpInputs()
	{
		assertEquals(680_000L, GpFormat.parseGp("680k"));
		assertEquals(1_500_000L, GpFormat.parseGp("1.5M"));
		assertEquals(2_200_000_000L, GpFormat.parseGp("2.2b"));
		assertEquals(12_500L, GpFormat.parseGp("12,500 gp"));
		assertEquals(42L, GpFormat.parseGp(" 42 "));

		assertEquals(-1L, GpFormat.parseGp(null));
		assertEquals(-1L, GpFormat.parseGp(""));
		assertEquals(-1L, GpFormat.parseGp("0"));
		assertEquals(-1L, GpFormat.parseGp("-500"));
		assertEquals(-1L, GpFormat.parseGp("abc"));
		assertEquals(-1L, GpFormat.parseGp("k"));
	}

	@Test
	public void formatsGpAndPercentagesCleanly()
	{
		assertEquals("9,500", GpFormat.formatGp(9_500L));
		assertEquals("125.0k", GpFormat.formatGp(125_000L));
		assertEquals("1.50M", GpFormat.formatGp(1_500_000L));
		assertEquals("15.5M", GpFormat.formatGp(15_500_000L));
		assertEquals("2.15B", GpFormat.formatGp(2_150_000_000L));
		assertEquals("+420.0k", GpFormat.formatSignedGp(420_000L));
		assertEquals("-420.0k", GpFormat.formatSignedGp(-420_000L));
		assertEquals("+8.4%", GpFormat.formatSignedPercent(8.41));
		assertEquals("-6.2%", GpFormat.formatSignedPercent(-6.24));
		assertEquals("+8%", GpFormat.formatShortBadgePercent(8.4));
		assertEquals("-6%", GpFormat.formatShortBadgePercent(-6.2));
	}

	@Test
	public void parsesAndMergesWikiLatestAnd24hPayloads()
	{
		String latestJson = "{\"data\":{"
			+ "\"4151\":{\"high\":1540000,\"highTime\":1700000100,\"low\":1500000,\"lowTime\":1700000050},"
			+ "\"2\":{\"high\":null,\"highTime\":null,\"low\":190,\"lowTime\":1700000010},"
			+ "\"badKey\":{\"high\":100,\"low\":90}"
			+ "}}";
		String dailyJson = "{\"data\":{"
			+ "\"4151\":{\"avgHighPrice\":1420000,\"highPriceVolume\":120,\"avgLowPrice\":1380000,\"lowPriceVolume\":80},"
			+ "\"2\":{\"avgHighPrice\":200,\"highPriceVolume\":50000,\"avgLowPrice\":200,\"lowPriceVolume\":40000}"
			+ "}}";

		Map<Integer, WikiPriceClient.LatestQuote> latest = WikiPriceClient.parseLatestJson(gson, latestJson);
		Map<Integer, WikiPriceClient.DailyQuote> daily = WikiPriceClient.parse24hJson(gson, dailyJson);
		Map<Integer, WikiPriceEntry> merged = WikiPriceClient.mergeSnapshots(latest, daily);

		assertEquals(2, merged.size());

		WikiPriceEntry whip = merged.get(4151);
		assertNotNull(whip);
		assertEquals(1_520_000L, whip.getLatestMid());
		assertEquals(1_400_000L, whip.getAvg24hMid());
		assertEquals(120_000L, whip.getUnitChangeGp());
		assertEquals(200L, whip.getVolume24h());
		assertEquals(8.571, whip.getChangePercent(), 0.01);

		WikiPriceEntry cannonball = merged.get(2);
		assertNotNull(cannonball);
		assertEquals(190L, cannonball.getLatestMid());
		assertEquals(200L, cannonball.getAvg24hMid());
		assertEquals(-10L, cannonball.getUnitChangeGp());
		assertEquals(-5.0, cannonball.getChangePercent(), 0.001);
	}

	@Test
	public void malformedWikiJsonReturnsEmptyMapSafely()
	{
		assertTrue(WikiPriceClient.parseLatestJson(gson, "{not json").isEmpty());
		assertTrue(WikiPriceClient.parse24hJson(gson, "{\"other\":123}").isEmpty());
		assertTrue(WikiPriceClient.parseLatestJson(gson, "").isEmpty());
	}

	@Test
	public void roundTripsAlertsAndUnsignedAccountBankCache()
	{
		PriceAlertRule r1 = new PriceAlertRule("a1", 4151, "Abyssal whip", AlertCondition.SELL_ABOVE, 1_600_000L, true, true, 123456L);
		PriceAlertRule r2 = new PriceAlertRule("a2", 26219, "Osmumten's fang", AlertCondition.BUY_BELOW, 11_000_000L, false, false, 0L);

		String json = AlertStorage.serializeAlerts(gson, Arrays.asList(r1, r2));
		List<PriceAlertRule> restored = AlertStorage.deserializeAlerts(gson, json);

		assertEquals(2, restored.size());
		assertEquals("a1", restored.get(0).getId());
		assertEquals(4151, restored.get(0).getItemId());
		assertEquals(AlertCondition.SELL_ABOVE, restored.get(0).getCondition());
		assertEquals(1_600_000L, restored.get(0).getTargetPrice());
		assertTrue(restored.get(0).isOnlyWhenBanked());
		assertEquals(123456L, restored.get(0).getLastTriggeredEpochMs());

		assertEquals("a2", restored.get(1).getId());
		assertEquals(AlertCondition.BUY_BELOW, restored.get(1).getCondition());
		assertFalse(restored.get(1).isEnabled());

		Map<Integer, Integer> bank = new LinkedHashMap<>();
		bank.put(4151, 3);
		bank.put(2, 15000);
		String encoded = AlertStorage.encodeBankCache(bank);
		Map<Integer, Integer> decoded = AlertStorage.decodeBankCache(encoded);
		assertEquals(bank, decoded);

		// Signed negative account hashes must serialize cleanly as unsigned keys
		String key = AlertStorage.bankCacheKey(-987654321012345L);
		assertTrue(key.startsWith("bank_cache_"));
		assertFalse(key.contains("-"));

		Set<Integer> placeholders = new LinkedHashSet<>(Arrays.asList(4151, 26219));
		String encodedIds = AlertStorage.encodeIdSet(placeholders);
		assertEquals(placeholders, AlertStorage.decodeIdSet(encodedIds));
		String phKey = AlertStorage.placeholderCacheKey(-987654321012345L);
		assertTrue(phKey.startsWith("bank_placeholders_"));
		assertFalse(phKey.contains("-"));
	}

	@Test
	public void evaluatesPriceBasisAndQuoteFreshness()
	{
		WikiPriceEntry entry = new WikiPriceEntry(4151, 1_600_000L, 1_500_000L, 10_000L, 9_500L, 1_500_000L, 1_500_000L, 100L, 100L);
		assertEquals(1_550_000L, entry.getPriceForAlert(AlertCondition.SELL_ABOVE, PriceBasis.WIKI_MID));
		assertEquals(1_500_000L, entry.getPriceForAlert(AlertCondition.SELL_ABOVE, PriceBasis.INSTANT_EXECUTION));
		assertEquals(1_600_000L, entry.getPriceForAlert(AlertCondition.BUY_BELOW, PriceBasis.INSTANT_EXECUTION));
		assertEquals(1_600_000L, entry.getPriceForAlert(AlertCondition.SELL_ABOVE, PriceBasis.TOP_OFFER));
		assertEquals(1_500_000L, entry.getPriceForAlert(AlertCondition.BUY_BELOW, PriceBasis.TOP_OFFER));

		assertTrue(entry.isQuoteFresh(10_000L + 3600L, 24 * 3600L));
		assertFalse(entry.isQuoteFresh(10_000L + 25 * 3600L, 24 * 3600L));
		assertTrue(entry.isQuoteFresh(10_000L + 200 * 3600L, 0L));
	}

	@Test
	public void decodesAllAccountModesFromIronmanVarbit()
	{
		assertEquals(AccountMode.STANDARD, AccountMode.fromVarbit(0));
		assertFalse(AccountMode.STANDARD.isIronman());

		assertEquals(AccountMode.IRONMAN, AccountMode.fromVarbit(1));
		assertEquals(AccountMode.ULTIMATE_IRONMAN, AccountMode.fromVarbit(2));
		assertEquals(AccountMode.HARDCORE_IRONMAN, AccountMode.fromVarbit(3));
		assertEquals(AccountMode.GROUP_IRONMAN, AccountMode.fromVarbit(4));
		assertEquals(AccountMode.HARDCORE_GROUP_IRONMAN, AccountMode.fromVarbit(5));
		assertEquals(AccountMode.UNRANKED_GROUP_IRONMAN, AccountMode.fromVarbit(6));
		assertTrue(AccountMode.IRONMAN.isIronman());
		assertTrue(AccountMode.ULTIMATE_IRONMAN.isIronman());
		assertEquals(AccountMode.STANDARD, AccountMode.fromVarbit(99));
	}
}

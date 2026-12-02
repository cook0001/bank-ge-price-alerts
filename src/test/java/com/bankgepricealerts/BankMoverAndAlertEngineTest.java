package com.bankgepricealerts;

import com.bankgepricealerts.logic.BankMoverAnalyzer;
import com.bankgepricealerts.logic.BankMoverAnalyzer.AlertEvaluation;
import com.bankgepricealerts.logic.BankMoverAnalyzer.AnalysisParams;
import com.bankgepricealerts.logic.BankMoverAnalyzer.BankMarketReport;
import com.bankgepricealerts.logic.BankMoverAnalyzer.BankOverlayTag;
import com.bankgepricealerts.logic.BankMoverAnalyzer.ItemMetadataLookup;
import com.bankgepricealerts.logic.BankMoverAnalyzer.MoverSortMode;
import com.bankgepricealerts.logic.BankMoverAnalyzer.OverlayTagKind;
import com.bankgepricealerts.model.PriceAlertRule;
import com.bankgepricealerts.model.PriceAlertRule.AlertCondition;
import com.bankgepricealerts.model.PriceBasis;
import com.bankgepricealerts.model.WikiPriceEntry;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class BankMoverAndAlertEngineTest
{
	private static final int WHIP_ID = 4151;
	private static final int FANG_ID = 26219;
	private static final int SHARK_ID = 385;
	private static final int LOW_VOL_ID = 99999;
	private static final int STALE_ID = 12345;
	private static final int PLACEHOLDER_AGS_ID = 11802;
	private static final long NOW_EPOCH_MS = 1_700_000_000_000L;
	private static final long NOW_EPOCH_SEC = NOW_EPOCH_MS / 1000L;

	private static final ItemMetadataLookup METADATA = new ItemMetadataLookup()
	{
		@Override
		public String getName(int itemId)
		{
			switch (itemId)
			{
				case WHIP_ID:
					return "Abyssal whip";
				case FANG_ID:
					return "Osmumten's fang";
				case SHARK_ID:
					return "Shark";
				case LOW_VOL_ID:
					return "Thinly traded item";
				case STALE_ID:
					return "Stale rare";
				case PLACEHOLDER_AGS_ID:
					return "Armadyl godsword";
				default:
					return "Item #" + itemId;
			}
		}

		@Override
		public int getHighAlchPrice(int itemId)
		{
			return itemId == WHIP_ID ? 72_000 : 1_000;
		}
	};

	private Map<Integer, Integer> sampleBank()
	{
		Map<Integer, Integer> bank = new HashMap<>();
		bank.put(WHIP_ID, 2);       // 2 x 1.65M = 3.30M (+10%, +300k stack)
		bank.put(FANG_ID, 1);       // 1 x 11.4M = 11.4M (-5%, -600k stack)
		bank.put(SHARK_ID, 500);    // 500 x 800 = 400k (+0%, 0 stack delta)
		bank.put(LOW_VOL_ID, 1);    // Filtered out by min volume
		return bank;
	}

	private Map<Integer, WikiPriceEntry> samplePrices()
	{
		Map<Integer, WikiPriceEntry> prices = new HashMap<>();
		long freshSec = NOW_EPOCH_SEC - 300L;
		prices.put(WHIP_ID, new WikiPriceEntry(WHIP_ID, 1_660_000, 1_640_000, freshSec, freshSec, 1_510_000, 1_490_000, 80, 70));
		prices.put(FANG_ID, new WikiPriceEntry(FANG_ID, 11_450_000, 11_350_000, freshSec, freshSec, 12_050_000, 11_950_000, 200, 200));
		prices.put(SHARK_ID, new WikiPriceEntry(SHARK_ID, 800, 800, freshSec, freshSec, 800, 800, 50000, 50000));
		prices.put(LOW_VOL_ID, new WikiPriceEntry(LOW_VOL_ID, 500_000, 500_000, freshSec, freshSec, 400_000, 400_000, 2, 1));
		return prices;
	}

	@Test
	public void computesBankTotalsMoversAndHighlightsAccurately()
	{
		AnalysisParams params = new AnalysisParams(
			5.0, 100_000L, 20L, 24 * 3600L, 30 * 60_000L, NOW_EPOCH_MS, MoverSortMode.STACK_GP_DELTA, PriceBasis.WIKI_MID);
		BankMarketReport report = BankMoverAnalyzer.analyze(
			sampleBank(), Collections.emptySet(), samplePrices(), Collections.emptyList(), METADATA, params);

		assertTrue(report.isBankLoaded());
		assertTrue(report.isPricesLoaded());
		assertEquals(15_600_000L, report.getTotalBankGeValue());
		assertEquals(-200_000L, report.getTotalBank24hDeltaGp());

		assertEquals(3, report.getMovers().size());
		assertEquals(1, report.getQualifyingGainers());
		assertEquals(1, report.getQualifyingLosers());
		assertEquals(0, report.getStaleSkippedCount());
		// LOW_VOL_ID (+100k) is excluded from Movers list but counted in staleOrLowVolDelta
		assertEquals(1, report.getStaleOrLowVolDeltaCount());
		assertEquals(100_000L, report.getStaleOrLowVolDeltaGp());

		assertEquals(FANG_ID, report.getMovers().get(0).getItemId());
		assertEquals(WHIP_ID, report.getMovers().get(1).getItemId());
		assertEquals(SHARK_ID, report.getMovers().get(2).getItemId());
		assertEquals(72_000, report.getMovers().get(1).getHighAlchPrice());

		BankOverlayTag whipTag = report.getMoverHighlights().get(WHIP_ID);
		assertNotNull(whipTag);
		assertEquals(OverlayTagKind.MOVER_GAIN, whipTag.getKind());
		assertEquals("+10%", whipTag.getBadge());
		assertEquals(300_000L, whipTag.getStackDeltaGp());

		BankOverlayTag fangTag = report.getMoverHighlights().get(FANG_ID);
		assertNotNull(fangTag);
		assertEquals(OverlayTagKind.MOVER_LOSS, fangTag.getKind());
		assertEquals("-5%", fangTag.getBadge());

		assertNull(report.getMoverHighlights().get(SHARK_ID));
		assertNull(report.getMoverHighlights().get(LOW_VOL_ID));
	}

	@Test
	public void sortsMoversDescendingForPercentAndStackValueAndAscendingForName()
	{
		AnalysisParams pctParams = new AnalysisParams(
			5.0, 100_000L, 20L, 24 * 3600L, 30 * 60_000L, NOW_EPOCH_MS, MoverSortMode.PERCENT_MOVE, PriceBasis.WIKI_MID);
		BankMarketReport pctReport = BankMoverAnalyzer.analyze(
			sampleBank(), Collections.emptySet(), samplePrices(), Collections.emptyList(), METADATA, pctParams);
		assertEquals(WHIP_ID, pctReport.getMovers().get(0).getItemId());
		assertEquals(FANG_ID, pctReport.getMovers().get(1).getItemId());

		AnalysisParams valParams = new AnalysisParams(
			5.0, 100_000L, 20L, 24 * 3600L, 30 * 60_000L, NOW_EPOCH_MS, MoverSortMode.STACK_VALUE, PriceBasis.WIKI_MID);
		BankMarketReport valReport = BankMoverAnalyzer.analyze(
			sampleBank(), Collections.emptySet(), samplePrices(), Collections.emptyList(), METADATA, valParams);
		assertEquals(FANG_ID, valReport.getMovers().get(0).getItemId());
		assertEquals(WHIP_ID, valReport.getMovers().get(1).getItemId());

		AnalysisParams nameParams = new AnalysisParams(
			5.0, 100_000L, 20L, 24 * 3600L, 30 * 60_000L, NOW_EPOCH_MS, MoverSortMode.NAME, PriceBasis.WIKI_MID);
		BankMarketReport nameReport = BankMoverAnalyzer.analyze(
			sampleBank(), Collections.emptySet(), samplePrices(), Collections.emptyList(), METADATA, nameParams);
		assertEquals("Abyssal whip", nameReport.getMovers().get(0).getName());
		assertEquals("Osmumten's fang", nameReport.getMovers().get(1).getName());
		assertEquals("Shark", nameReport.getMovers().get(2).getName());
	}

	@Test
	public void skipsStaleQuotesFromMoversWhilePreservingBankTotal()
	{
		Map<Integer, Integer> bank = sampleBank();
		bank.put(STALE_ID, 1);

		Map<Integer, WikiPriceEntry> prices = samplePrices();
		long staleSec = NOW_EPOCH_SEC - (30 * 3600L);
		prices.put(STALE_ID, new WikiPriceEntry(STALE_ID, 2_000_000, 2_000_000, staleSec, staleSec, 1_000_000, 1_000_000, 50, 50));

		AnalysisParams params = new AnalysisParams(
			5.0, 100_000L, 20L, 24 * 3600L, 30 * 60_000L, NOW_EPOCH_MS, MoverSortMode.STACK_GP_DELTA, PriceBasis.WIKI_MID);
		BankMarketReport report = BankMoverAnalyzer.analyze(
			bank, Collections.emptySet(), prices, Collections.emptyList(), METADATA, params);

		// Still included in Bank GE Value (+2M) and tracked in staleOrLowVolDelta
		assertEquals(17_600_000L, report.getTotalBankGeValue());
		// Excluded from movers and bank mover highlights
		assertEquals(1, report.getStaleSkippedCount());
		assertEquals(2, report.getStaleOrLowVolDeltaCount());
		assertEquals(1_100_000L, report.getStaleOrLowVolDeltaGp());
		assertEquals(3, report.getMovers().size());
		assertNull(report.getMoverHighlights().get(STALE_ID));
	}

	@Test
	public void evaluatesAlertsPlaceholdersPriceBasisCooldownAndOrdering()
	{
		long cooldownMs = 30 * 60_000L;
		Set<Integer> placeholders = new HashSet<>(Collections.singletonList(PLACEHOLDER_AGS_ID));

		PriceAlertRule sellHit = new PriceAlertRule("1", WHIP_ID, "Abyssal whip", AlertCondition.SELL_ABOVE, 1_645_000L, true, true, 0L);
		PriceAlertRule buyHitInCooldown = new PriceAlertRule("2", FANG_ID, "Osmumten's fang", AlertCondition.BUY_BELOW, 11_500_000L, true, false, NOW_EPOCH_MS - 60_000L);
		PriceAlertRule placeholderBankGatedSell = new PriceAlertRule("3", PLACEHOLDER_AGS_ID, "Armadyl godsword", AlertCondition.SELL_ABOVE, 1_000L, true, true, 0L);
		PriceAlertRule placeholderBuyRestock = new PriceAlertRule("4", PLACEHOLDER_AGS_ID, "Armadyl godsword", AlertCondition.BUY_BELOW, 12_500_000L, true, false, 0L);
		PriceAlertRule disabledHit = new PriceAlertRule("5", SHARK_ID, "Shark", AlertCondition.BUY_BELOW, 900L, false, false, 0L);

		Map<Integer, WikiPriceEntry> prices = samplePrices();
		long freshSec = NOW_EPOCH_SEC - 120L;
		prices.put(PLACEHOLDER_AGS_ID, new WikiPriceEntry(PLACEHOLDER_AGS_ID, 12_000_000, 11_900_000, freshSec, freshSec, 12_000_000, 11_900_000, 50, 50));

		List<PriceAlertRule> rules = Arrays.asList(disabledHit, placeholderBankGatedSell, placeholderBuyRestock, buyHitInCooldown, sellHit);

		// With WIKI_MID: Whip mid is 1.65M >= 1.645M (SELL hit!), AGS placeholder buy is hit, AGS bank-only sell is NOT hit
		AnalysisParams midParams = new AnalysisParams(
			5.0, 100_000L, 20L, 24 * 3600L, cooldownMs, NOW_EPOCH_MS, MoverSortMode.STACK_GP_DELTA, PriceBasis.WIKI_MID);
		BankMarketReport report = BankMoverAnalyzer.analyze(sampleBank(), placeholders, prices, rules, METADATA, midParams);

		assertEquals(3, report.getActiveTriggeredAlerts());
		assertEquals(1, report.getPlaceholderCount());
		// Placeholder item is NEVER included in bank GE value or mover highlights
		assertEquals(15_600_000L, report.getTotalBankGeValue());
		assertNull(report.getMoverHighlights().get(PLACEHOLDER_AGS_ID));

		List<AlertEvaluation> evals = report.getAlertEvaluations();
		assertEquals(5, evals.size());

		// Triggered alerts sort first alphabetically: Abyssal whip, Armadyl godsword (BUY), Osmumten's fang
		assertEquals("1", evals.get(0).getRule().getId());
		assertTrue(evals.get(0).isTriggered());
		assertTrue(evals.get(0).shouldNotifyNow());

		assertEquals("4", evals.get(1).getRule().getId());
		assertTrue(evals.get(1).isTriggered());
		assertTrue(evals.get(1).isPlaceholderInBank());
		assertEquals(0, evals.get(1).getBankQuantity());

		assertEquals("2", evals.get(2).getRule().getId());
		assertTrue(evals.get(2).isTriggered());
		assertTrue(evals.get(2).isInCooldown());
		assertFalse(evals.get(2).shouldNotifyNow());

		// Placeholder does NOT satisfy onlyWhenBanked!
		assertEquals("3", evals.get(3).getRule().getId());
		assertTrue(evals.get(3).isConditionMet());
		assertTrue(evals.get(3).isPlaceholderInBank());
		assertFalse(evals.get(3).isBankedRequirementMet());
		assertFalse(evals.get(3).isTriggered());

		assertEquals("5", evals.get(4).getRule().getId());
		assertFalse(evals.get(4).isTriggered());

		BankOverlayTag agsTag = report.getAlertHighlights().get(PLACEHOLDER_AGS_ID);
		assertNotNull(agsTag);
		assertEquals(OverlayTagKind.BUY_ALERT, agsTag.getKind());
		assertEquals("BUY", agsTag.getBadge());
		assertNotNull(report.getPlaceholderBuyHighlights().get(PLACEHOLDER_AGS_ID));

		// With INSTANT_EXECUTION: Whip instant-sell low is 1.64M < 1.645M, so sellHit does NOT trigger!
		AnalysisParams execParams = new AnalysisParams(
			5.0, 100_000L, 20L, 24 * 3600L, cooldownMs, NOW_EPOCH_MS, MoverSortMode.STACK_GP_DELTA, PriceBasis.INSTANT_EXECUTION);
		BankMarketReport execReport = BankMoverAnalyzer.analyze(sampleBank(), placeholders, prices, Collections.singletonList(sellHit), METADATA, execParams);
		assertEquals(0, execReport.getActiveTriggeredAlerts());
		assertFalse(execReport.getAlertEvaluations().get(0).isTriggered());
		assertEquals(1_640_000L, execReport.getAlertEvaluations().get(0).getCurrentPrice());
	}

	@Test
	public void evaluatesPercentAlertsStaleGuardAndMultiRuleSameItemHighlights()
	{
		long cooldownMs = 30 * 60_000L;
		Set<Integer> placeholders = new HashSet<>(Collections.singletonList(PLACEHOLDER_AGS_ID));

		Map<Integer, WikiPriceEntry> prices = samplePrices();
		long freshSec = NOW_EPOCH_SEC - 120L;
		long staleSec = NOW_EPOCH_SEC - (30 * 3600L);
		prices.put(PLACEHOLDER_AGS_ID, new WikiPriceEntry(PLACEHOLDER_AGS_ID, 12_000_000, 11_900_000, freshSec, freshSec, 12_000_000, 11_900_000, 50, 50));
		prices.put(STALE_ID, new WikiPriceEntry(STALE_ID, 2_000_000, 2_000_000, staleSec, staleSec, 1_000_000, 1_000_000, 50, 50));

		// Same item has BOTH SELL_ABOVE (non-bank-gated) and BUY_BELOW:
		// alertHighlights prioritizes SELL_ABOVE, while placeholderBuyHighlights still retains BUY_BELOW!
		PriceAlertRule agsSell = new PriceAlertRule("ags-sell", PLACEHOLDER_AGS_ID, "Armadyl godsword", AlertCondition.SELL_ABOVE, 11_000_000L, true, false, 0L);
		PriceAlertRule agsBuy = new PriceAlertRule("ags-buy", PLACEHOLDER_AGS_ID, "Armadyl godsword", AlertCondition.BUY_BELOW, 12_500_000L, true, false, 0L);
		// Whip is +10%, Fang is -5%
		PriceAlertRule whipUp = new PriceAlertRule("whip-up", WHIP_ID, "Abyssal whip", AlertCondition.MOVE_UP_PCT, 1L, 8.0, true, false, true, 0L);
		PriceAlertRule fangDown = new PriceAlertRule("fang-down", FANG_ID, "Osmumten's fang", AlertCondition.MOVE_DOWN_PCT, 1L, 5.0, true, false, false, 0L);
		// Stale item is +100% but quote is 30h old (> 24h maxQuoteAge) so percent alert must be blocked
		PriceAlertRule staleUp = new PriceAlertRule("stale-up", STALE_ID, "Stale rare", AlertCondition.MOVE_UP_PCT, 1L, 10.0, true, false, false, 0L);

		AnalysisParams params = new AnalysisParams(
			5.0, 100_000L, 20L, 24 * 3600L, cooldownMs, NOW_EPOCH_MS, MoverSortMode.STACK_GP_DELTA, PriceBasis.WIKI_MID);
		BankMarketReport report = BankMoverAnalyzer.analyze(
			sampleBank(),
			placeholders,
			prices,
			Arrays.asList(agsSell, agsBuy, whipUp, fangDown, staleUp),
			METADATA,
			params
		);

		assertEquals(4, report.getActiveTriggeredAlerts());
		assertEquals(OverlayTagKind.SELL_ALERT, report.getAlertHighlights().get(PLACEHOLDER_AGS_ID).getKind());
		assertNotNull(report.getPlaceholderBuyHighlights().get(PLACEHOLDER_AGS_ID));
		assertEquals(OverlayTagKind.BUY_ALERT, report.getPlaceholderBuyHighlights().get(PLACEHOLDER_AGS_ID).getKind());

		assertEquals(OverlayTagKind.PCT_UP_ALERT, report.getAlertHighlights().get(WHIP_ID).getKind());
		assertEquals("+10%", report.getAlertHighlights().get(WHIP_ID).getBadge());
		assertEquals(OverlayTagKind.PCT_DOWN_ALERT, report.getAlertHighlights().get(FANG_ID).getKind());
		assertEquals("-5%", report.getAlertHighlights().get(FANG_ID).getBadge());

		AlertEvaluation staleEval = report.getAlertEvaluations().stream()
			.filter(e -> "stale-up".equals(e.getRule().getId()))
			.findFirst()
			.orElseThrow(AssertionError::new);
		assertTrue(staleEval.isStaleQuoteBlocked());
		assertFalse(staleEval.isTriggered());
	}

	@Test
	public void skipsZeroDeltaLowVolCountAndEvaluatesTopOfferAndMissing24h()
	{
		Map<Integer, Integer> bank = new HashMap<>();
		bank.put(LOW_VOL_ID, 1);  // Volume 2 < 20, flat price -> delta 0 must NOT increment staleOrLowVolDeltaCount
		bank.put(SHARK_ID, 10);   // Value 8k < 100k, low vol delta != 0 -> sub-threshold must NOT increment count

		Map<Integer, WikiPriceEntry> prices = new HashMap<>();
		long freshSec = NOW_EPOCH_SEC - 120L;
		prices.put(LOW_VOL_ID, new WikiPriceEntry(LOW_VOL_ID, 500_000, 500_000, freshSec, freshSec, 500_000, 500_000, 1, 1));
		prices.put(SHARK_ID, new WikiPriceEntry(SHARK_ID, 800, 800, freshSec, freshSec, 700, 700, 1, 1));
		prices.put(WHIP_ID, new WikiPriceEntry(WHIP_ID, 1_660_000, 1_640_000, freshSec, freshSec, 0, 0, 50, 50));

		PriceAlertRule topOfferSell = new PriceAlertRule("top-sell", WHIP_ID, "Abyssal whip", AlertCondition.SELL_ABOVE, 1_660_000L, true, false, 0L);
		PriceAlertRule no24hPct = new PriceAlertRule("no-24h", WHIP_ID, "Abyssal whip", AlertCondition.MOVE_UP_PCT, 1L, 5.0, true, false, false, 0L);

		AnalysisParams params = new AnalysisParams(
			5.0, 100_000L, 20L, 24 * 3600L, 30 * 60_000L, NOW_EPOCH_MS, MoverSortMode.STACK_GP_DELTA, PriceBasis.TOP_OFFER);
		BankMarketReport report = BankMoverAnalyzer.analyze(
			bank, Collections.emptySet(), prices, Arrays.asList(topOfferSell, no24hPct), METADATA, params);

		assertEquals(0, report.getStaleOrLowVolDeltaCount());

		AlertEvaluation topEval = report.getAlertEvaluations().stream()
			.filter(e -> "top-sell".equals(e.getRule().getId()))
			.findFirst()
			.orElseThrow(AssertionError::new);
		assertTrue(topEval.isTriggered());
		assertEquals(1_660_000L, topEval.getCurrentPrice());

		AlertEvaluation missing24hEval = report.getAlertEvaluations().stream()
			.filter(e -> "no-24h".equals(e.getRule().getId()))
			.findFirst()
			.orElseThrow(AssertionError::new);
		assertFalse(missing24hEval.isValid24h());
		assertFalse(missing24hEval.isTriggered());
	}
}

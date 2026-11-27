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
import com.bankgepricealerts.model.WikiPriceEntry;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
		prices.put(WHIP_ID, new WikiPriceEntry(WHIP_ID, 1_660_000, 1_640_000, 100, 100, 1_510_000, 1_490_000, 80, 70));
		prices.put(FANG_ID, new WikiPriceEntry(FANG_ID, 11_450_000, 11_350_000, 100, 100, 12_050_000, 11_950_000, 200, 200));
		prices.put(SHARK_ID, new WikiPriceEntry(SHARK_ID, 800, 800, 100, 100, 800, 800, 50000, 50000));
		prices.put(LOW_VOL_ID, new WikiPriceEntry(LOW_VOL_ID, 500_000, 500_000, 100, 100, 400_000, 400_000, 2, 1));
		return prices;
	}

	@Test
	public void computesBankTotalsMoversAndHighlightsAccurately()
	{
		AnalysisParams params = new AnalysisParams(5.0, 100_000L, 20L, 30 * 60_000L, 1_000_000L, MoverSortMode.STACK_GP_DELTA);
		BankMarketReport report = BankMoverAnalyzer.analyze(sampleBank(), samplePrices(), Collections.emptyList(), METADATA, params);

		assertTrue(report.isBankLoaded());
		assertTrue(report.isPricesLoaded());
		// 3.3M + 11.4M + 400k + 500k = 15.6M
		assertEquals(15_600_000L, report.getTotalBankGeValue());
		// +300k - 600k + 0 + 100k = -200k
		assertEquals(-200_000L, report.getTotalBank24hDeltaGp());

		// LOW_VOL_ID excluded from movers because volume (3) < 20
		assertEquals(3, report.getMovers().size());
		assertEquals(1, report.getQualifyingGainers());
		assertEquals(1, report.getQualifyingLosers());

		// STACK_GP_DELTA sorts largest absolute GP impact first: Fang (-600k), Whip (+300k), Shark (0)
		assertEquals(FANG_ID, report.getMovers().get(0).getItemId());
		assertEquals(WHIP_ID, report.getMovers().get(1).getItemId());
		assertEquals(SHARK_ID, report.getMovers().get(2).getItemId());
		assertEquals(72_000, report.getMovers().get(1).getHighAlchPrice());

		BankOverlayTag whipTag = report.getMoverHighlights().get(WHIP_ID);
		assertNotNull(whipTag);
		assertEquals(OverlayTagKind.MOVER_GAIN, whipTag.getKind());
		assertEquals("+10%", whipTag.getBadge());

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
		AnalysisParams pctParams = new AnalysisParams(5.0, 100_000L, 20L, 30 * 60_000L, 1_000_000L, MoverSortMode.PERCENT_MOVE);
		BankMarketReport pctReport = BankMoverAnalyzer.analyze(sampleBank(), samplePrices(), Collections.emptyList(), METADATA, pctParams);
		// Whip (+10%) > Fang (-5%) > Shark (0%)
		assertEquals(WHIP_ID, pctReport.getMovers().get(0).getItemId());
		assertEquals(FANG_ID, pctReport.getMovers().get(1).getItemId());

		AnalysisParams valParams = new AnalysisParams(5.0, 100_000L, 20L, 30 * 60_000L, 1_000_000L, MoverSortMode.STACK_VALUE);
		BankMarketReport valReport = BankMoverAnalyzer.analyze(sampleBank(), samplePrices(), Collections.emptyList(), METADATA, valParams);
		// Fang (11.4M) > Whip (3.3M) > Shark (400k)
		assertEquals(FANG_ID, valReport.getMovers().get(0).getItemId());
		assertEquals(WHIP_ID, valReport.getMovers().get(1).getItemId());

		AnalysisParams nameParams = new AnalysisParams(5.0, 100_000L, 20L, 30 * 60_000L, 1_000_000L, MoverSortMode.NAME);
		BankMarketReport nameReport = BankMoverAnalyzer.analyze(sampleBank(), samplePrices(), Collections.emptyList(), METADATA, nameParams);
		assertEquals("Abyssal whip", nameReport.getMovers().get(0).getName());
		assertEquals("Osmumten's fang", nameReport.getMovers().get(1).getName());
		assertEquals("Shark", nameReport.getMovers().get(2).getName());
	}

	@Test
	public void evaluatesAlertsCooldownOnlyWhenBankedAndOrdering()
	{
		long now = 5_000_000L;
		long cooldownMs = 30 * 60_000L;

		PriceAlertRule sellHit = new PriceAlertRule("1", WHIP_ID, "Abyssal whip", AlertCondition.SELL_ABOVE, 1_600_000L, true, true, 0L);
		PriceAlertRule buyHitInCooldown = new PriceAlertRule("2", FANG_ID, "Osmumten's fang", AlertCondition.BUY_BELOW, 11_500_000L, true, false, now - 60_000L);
		PriceAlertRule bankGatedMiss = new PriceAlertRule("3", 11802, "Armadyl godsword", AlertCondition.SELL_ABOVE, 1_000L, true, true, 0L);
		PriceAlertRule disabledHit = new PriceAlertRule("4", SHARK_ID, "Shark", AlertCondition.BUY_BELOW, 900L, false, false, 0L);

		Map<Integer, WikiPriceEntry> prices = samplePrices();
		prices.put(11802, new WikiPriceEntry(11802, 12_000_000, 11_900_000, 100, 100, 12_000_000, 11_900_000, 50, 50));

		List<PriceAlertRule> rules = Arrays.asList(disabledHit, bankGatedMiss, buyHitInCooldown, sellHit);
		AnalysisParams params = new AnalysisParams(5.0, 100_000L, 20L, cooldownMs, now, MoverSortMode.STACK_GP_DELTA);
		BankMarketReport report = BankMoverAnalyzer.analyze(sampleBank(), prices, rules, METADATA, params);

		assertEquals(2, report.getActiveTriggeredAlerts());
		List<AlertEvaluation> evals = report.getAlertEvaluations();
		assertEquals(4, evals.size());

		// Triggered alerts must sort first (alphabetically: Abyssal whip, Osmumten's fang), then enabled non-triggered, then disabled
		assertEquals("1", evals.get(0).getRule().getId());
		assertTrue(evals.get(0).isTriggered());
		assertTrue(evals.get(0).shouldNotifyNow());

		assertEquals("2", evals.get(1).getRule().getId());
		assertTrue(evals.get(1).isTriggered());
		assertTrue(evals.get(1).isInCooldown());
		assertFalse(evals.get(1).shouldNotifyNow());

		assertEquals("3", evals.get(2).getRule().getId());
		assertTrue(evals.get(2).isConditionMet());
		assertFalse(evals.get(2).isBankedRequirementMet());
		assertFalse(evals.get(2).isTriggered());

		assertEquals("4", evals.get(3).getRule().getId());
		assertFalse(evals.get(3).isTriggered());

		BankOverlayTag whipAlert = report.getAlertHighlights().get(WHIP_ID);
		assertNotNull(whipAlert);
		assertEquals(OverlayTagKind.SELL_ALERT, whipAlert.getKind());
		assertEquals("SELL", whipAlert.getBadge());

		BankOverlayTag fangAlert = report.getAlertHighlights().get(FANG_ID);
		assertNotNull(fangAlert);
		assertEquals(OverlayTagKind.BUY_ALERT, fangAlert.getKind());
		assertEquals("BUY", fangAlert.getBadge());

		assertNull(report.getAlertHighlights().get(SHARK_ID));
	}
}

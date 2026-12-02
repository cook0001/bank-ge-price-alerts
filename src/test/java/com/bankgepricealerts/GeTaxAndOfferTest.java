package com.bankgepricealerts;

import com.bankgepricealerts.logic.GeOfferAnalyzer;
import com.bankgepricealerts.logic.GeOfferAnalyzer.GeOfferEvaluation;
import com.bankgepricealerts.logic.GeOfferAnalyzer.GeOffersReport;
import com.bankgepricealerts.logic.GeOfferAnalyzer.OfferStatus;
import com.bankgepricealerts.logic.GeTaxCalculator;
import com.bankgepricealerts.model.GeOfferSnapshot;
import com.bankgepricealerts.model.GeOfferSnapshot.OfferProgress;
import com.bankgepricealerts.model.GeOfferSnapshot.OfferSide;
import com.bankgepricealerts.model.WikiPriceEntry;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import net.runelite.api.gameval.ItemID;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GeTaxAndOfferTest
{
	@Test
	public void calculatesGeTaxCapExemptionsAndMargins()
	{
		// Items under 50 gp pay 0 tax
		assertTrue(GeTaxCalculator.isTaxExempt(385, 49L));
		assertEquals(0L, GeTaxCalculator.taxPerItem(385, 49L));
		assertEquals(49L, GeTaxCalculator.netSellPerItem(385, 49L));

		// Floor rounding at 2%
		assertEquals(1L, GeTaxCalculator.taxPerItem(385, 50L));
		assertEquals(1L, GeTaxCalculator.taxPerItem(385, 99L));
		assertEquals(2L, GeTaxCalculator.taxPerItem(385, 100L));
		assertEquals(33_000L, GeTaxCalculator.taxPerItem(4151, 1_650_000L));
		assertEquals(1_617_000L, GeTaxCalculator.netSellPerItem(4151, 1_650_000L));

		// 5M cap at 250M+
		assertEquals(5_000_000L, GeTaxCalculator.taxPerItem(20997, 250_000_000L));
		assertEquals(5_000_000L, GeTaxCalculator.taxPerItem(20997, 1_500_000_000L));
		assertEquals(1_495_000_000L, GeTaxCalculator.netSellPerItem(20997, 1_500_000_000L));

		// Old School Bonds and curated exempt items pay 0 tax
		assertTrue(GeTaxCalculator.isTaxExempt(ItemID.OSRS_BOND, 14_000_000L));
		assertTrue(GeTaxCalculator.isTaxExempt(ItemID.BOUGHT_OSRS_BOND, 14_000_000L));
		assertEquals(0L, GeTaxCalculator.taxPerItem(ItemID.OSRS_BOND, 14_000_000L));
		assertEquals(0L, GeTaxCalculator.taxPerItem(ItemID.BOUGHT_OSRS_BOND, 14_000_000L));
		assertEquals(14_000_000L, GeTaxCalculator.netSellPerItem(ItemID.OSRS_BOND, 14_000_000L));
		assertTrue(GeTaxCalculator.isTaxExempt(ItemID.POH_TABLET_VARROCKTELEPORT, 500L));
		assertTrue(GeTaxCalculator.isTaxExempt(ItemID.HAMMER, 100L));
		assertTrue(GeTaxCalculator.isTaxExempt(ItemID.LOBSTER, 250L));
		assertTrue(GeTaxCalculator.isTaxExempt(ItemID.BRONZE_ARROW, 100L));
		assertTrue(GeTaxCalculator.isTaxExempt(ItemID.WATERING_CAN_8, 500L));
		assertEquals(0L, GeTaxCalculator.taxPerItem(ItemID.POH_TABLET_VARROCKTELEPORT, 500L));

		// Stack proceeds & post-tax flip margin
		assertEquals(3_234_000L, GeTaxCalculator.netSellStack(4151, 1_650_000L, 2));
		// Buy at 1,600,000 -> sell at 1,650,000 (tax 33,000 -> net 1,617,000 -> +17,000 margin)
		assertEquals(17_000L, GeTaxCalculator.postTaxFlipMargin(4151, 1_650_000L, 1_600_000L));
	}

	@Test
	public void analyzesGeOffersUndercutsCooldownAndSorting()
	{
		long nowMs = 1_700_000_000_000L;
		long cooldownMs = 30 * 60_000L;

		Map<Integer, WikiPriceEntry> prices = new HashMap<>();
		prices.put(4151, new WikiPriceEntry(4151, 1_600_000L, 1_550_000L, 100L, 100L, 1_575_000L, 1_575_000L, 100L, 100L));
		prices.put(26219, new WikiPriceEntry(26219, 12_000_000L, 11_800_000L, 100L, 100L, 11_900_000L, 11_900_000L, 100L, 100L));
		prices.put(385, new WikiPriceEntry(385, 800L, 780L, 100L, 100L, 790L, 790L, 1000L, 1000L));

		GeOfferSnapshot competitiveBuy = new GeOfferSnapshot(0, 385, "Shark", OfferSide.BUY, OfferProgress.ACTIVE, 785L, 100, 500, 78_500L);
		GeOfferSnapshot completedSell = new GeOfferSnapshot(1, 385, "Shark", OfferSide.SELL, OfferProgress.COMPLETED, 800L, 500, 500, 400_000L);
		GeOfferSnapshot undercutSell = new GeOfferSnapshot(2, 4151, "Abyssal whip", OfferSide.SELL, OfferProgress.ACTIVE, 1_650_000L, 1, 3, 1_650_000L);
		GeOfferSnapshot outbidBuy = new GeOfferSnapshot(3, 26219, "Osmumten's fang", OfferSide.BUY, OfferProgress.ACTIVE, 11_500_000L, 0, 1, 0L);

		Map<String, Long> notified = Collections.singletonMap(outbidBuy.getOfferKey(), nowMs - 60_000L);

		GeOffersReport report = GeOfferAnalyzer.analyze(
			Arrays.asList(competitiveBuy, completedSell, undercutSell, outbidBuy),
			prices,
			nowMs,
			cooldownMs,
			notified
		);

		assertEquals(3, report.getActiveCount());
		assertEquals(2, report.getUndercutCount());
		assertEquals(1, report.getCompletedCount());

		// Sorted: flagged first (slot 2 undercut, slot 3 outbid), then completed (slot 1), then competitive (slot 0)
		GeOfferEvaluation e0 = report.getEvaluations().get(0);
		assertEquals(OfferStatus.UNDERCUT, e0.getStatus());
		assertEquals(50_000L, e0.getGapGp());
		assertEquals(1_617_000L, e0.getNetSellPerItem());
		assertEquals(3_234_000L, e0.getNetRemainingProceeds());
		assertFalse(e0.isInCooldown());
		assertTrue(e0.isShouldNotifyNow());

		GeOfferEvaluation e1 = report.getEvaluations().get(1);
		assertEquals(OfferStatus.OUTBID, e1.getStatus());
		assertEquals(300_000L, e1.getGapGp());
		assertTrue(e1.isInCooldown());
		assertFalse(e1.isShouldNotifyNow());

		GeOfferEvaluation e2 = report.getEvaluations().get(2);
		assertEquals(OfferStatus.COMPLETED, e2.getStatus());

		GeOfferEvaluation e3 = report.getEvaluations().get(3);
		assertEquals(OfferStatus.COMPETITIVE, e3.getStatus());
		assertFalse(e3.isFlagged());
	}

	@Test
	public void enforcesQuoteAgeAndTracksCompletedBuys()
	{
		long nowMs = 1_700_000_000_000L;
		long nowSec = nowMs / 1000L;
		long maxAgeSec = 24L * 3600L;

		Map<Integer, WikiPriceEntry> prices = new HashMap<>();
		prices.put(4151, new WikiPriceEntry(4151, 1_500_000L, 1_450_000L, nowSec - 30L * 3600L, nowSec - 30L * 3600L, 1_475_000L, 1_475_000L, 50L, 50L));
		prices.put(385, new WikiPriceEntry(385, 800L, 780L, nowSec - 60L, nowSec - 60L, 790L, 790L, 500L, 500L));

		GeOfferSnapshot staleSell = new GeOfferSnapshot(0, 4151, "Abyssal whip", OfferSide.SELL, OfferProgress.ACTIVE, 1_650_000L, 0, 1, 0L);
		GeOfferSnapshot completedBuy = new GeOfferSnapshot(1, 385, "Shark", OfferSide.BUY, OfferProgress.COMPLETED, 790L, 500, 500, 395_000L);

		GeOffersReport report = GeOfferAnalyzer.analyze(
			Arrays.asList(staleSell, completedBuy),
			prices,
			nowMs,
			30 * 60_000L,
			Collections.emptyMap(),
			maxAgeSec
		);

		assertEquals(1, report.getActiveCount());
		assertEquals(0, report.getUndercutCount());
		assertEquals(1, report.getCompletedCount());

		GeOfferEvaluation doneEval = report.getEvaluations().get(0);
		assertEquals(OfferStatus.COMPLETED, doneEval.getStatus());
		assertEquals(OfferSide.BUY, doneEval.getOffer().getSide());

		GeOfferEvaluation staleEval = report.getEvaluations().get(1);
		assertEquals(OfferStatus.NO_PRICE, staleEval.getStatus());
		assertFalse(staleEval.isShouldNotifyNow());
	}
}

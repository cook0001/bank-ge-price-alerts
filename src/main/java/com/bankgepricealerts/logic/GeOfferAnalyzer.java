package com.bankgepricealerts.logic;

import com.bankgepricealerts.model.GeOfferSnapshot;
import com.bankgepricealerts.model.GeOfferSnapshot.OfferProgress;
import com.bankgepricealerts.model.GeOfferSnapshot.OfferSide;
import com.bankgepricealerts.model.WikiPriceEntry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import lombok.Value;

public final class GeOfferAnalyzer
{
	private GeOfferAnalyzer()
	{
	}

	public enum OfferStatus
	{
		COMPETITIVE,
		UNDERCUT,
		OUTBID,
		COMPLETED,
		NO_PRICE
	}

	@Value
	public static class GeOfferEvaluation
	{
		GeOfferSnapshot offer;
		OfferStatus status;
		long wikiHigh;
		long wikiLow;
		long gapGp;
		double gapPercent;
		long netSellPerItem;
		long netRemainingProceeds;
		boolean inCooldown;
		boolean shouldNotifyNow;

		public boolean isFlagged()
		{
			return status == OfferStatus.UNDERCUT || status == OfferStatus.OUTBID;
		}
	}

	@Value
	public static class GeOffersReport
	{
		List<GeOfferEvaluation> evaluations;
		int activeCount;
		int undercutCount;
		int completedCount;

		public static GeOffersReport empty()
		{
			return new GeOffersReport(Collections.emptyList(), 0, 0, 0);
		}
	}

	public static GeOffersReport analyze(
		List<GeOfferSnapshot> offers,
		Map<Integer, WikiPriceEntry> prices,
		long nowEpochMs,
		long cooldownMs,
		Map<String, Long> lastNotifiedByOfferKey)
	{
		return analyze(offers, prices, nowEpochMs, cooldownMs, lastNotifiedByOfferKey, 0L);
	}

	public static GeOffersReport analyze(
		List<GeOfferSnapshot> offers,
		Map<Integer, WikiPriceEntry> prices,
		long nowEpochMs,
		long cooldownMs,
		Map<String, Long> lastNotifiedByOfferKey,
		long maxQuoteAgeSec)
	{
		List<GeOfferSnapshot> safeOffers = offers != null ? offers : Collections.emptyList();
		Map<Integer, WikiPriceEntry> safePrices = prices != null ? prices : Collections.emptyMap();
		Map<String, Long> safeNotified = lastNotifiedByOfferKey != null ? lastNotifiedByOfferKey : Collections.emptyMap();
		long nowEpochSec = nowEpochMs / 1000L;

		List<GeOfferEvaluation> evaluations = new ArrayList<>(safeOffers.size());
		int activeCount = 0;
		int undercutCount = 0;
		int completedCount = 0;

		for (GeOfferSnapshot offer : safeOffers)
		{
			if (offer == null || offer.getItemId() <= 0 || offer.getOfferPrice() <= 0L)
			{
				continue;
			}
			WikiPriceEntry wiki = safePrices.get(offer.getItemId());
			long wikiHigh = 0L;
			long wikiLow = 0L;
			if (wiki != null)
			{
				boolean highFresh = maxQuoteAgeSec <= 0L
					|| (wiki.getLatestHighTime() > 0L && (nowEpochSec - wiki.getLatestHighTime()) <= maxQuoteAgeSec);
				boolean lowFresh = maxQuoteAgeSec <= 0L
					|| (wiki.getLatestLowTime() > 0L && (nowEpochSec - wiki.getLatestLowTime()) <= maxQuoteAgeSec);
				wikiHigh = highFresh ? wiki.getLatestHigh() : 0L;
				wikiLow = lowFresh ? wiki.getLatestLow() : 0L;
			}

			long netUnit = 0L;
			long netRemaining = 0L;
			if (offer.getSide() == OfferSide.SELL)
			{
				netUnit = GeTaxCalculator.netSellPerItem(offer.getItemId(), offer.getOfferPrice());
				netRemaining = GeTaxCalculator.netSellStack(
					offer.getItemId(),
					offer.getOfferPrice(),
					offer.getRemainingQuantity()
				);
			}

			OfferStatus status;
			long gapGp = 0L;
			double gapPct = 0.0;

			if (offer.getProgress() == OfferProgress.COMPLETED)
			{
				status = OfferStatus.COMPLETED;
				completedCount++;
			}
			else
			{
				activeCount++;
				if (offer.getSide() == OfferSide.SELL)
				{
					if (wikiHigh <= 0L)
					{
						status = OfferStatus.NO_PRICE;
					}
					else if (offer.getOfferPrice() > wikiHigh)
					{
						status = OfferStatus.UNDERCUT;
						gapGp = offer.getOfferPrice() - wikiHigh;
						gapPct = ((double) gapGp * 100.0) / (double) wikiHigh;
						undercutCount++;
					}
					else
					{
						status = OfferStatus.COMPETITIVE;
						gapGp = wikiHigh - offer.getOfferPrice();
					}
				}
				else
				{
					if (wikiLow <= 0L)
					{
						status = OfferStatus.NO_PRICE;
					}
					else if (offer.getOfferPrice() < wikiLow)
					{
						status = OfferStatus.OUTBID;
						gapGp = wikiLow - offer.getOfferPrice();
						gapPct = ((double) gapGp * 100.0) / (double) wikiLow;
						undercutCount++;
					}
					else
					{
						status = OfferStatus.COMPETITIVE;
						gapGp = offer.getOfferPrice() - wikiLow;
					}
				}
			}

			boolean flagged = status == OfferStatus.UNDERCUT || status == OfferStatus.OUTBID;
			Long lastNotified = safeNotified.get(offer.getOfferKey());
			boolean inCooldown = lastNotified != null && lastNotified > 0L
				&& (nowEpochMs - lastNotified) < cooldownMs;
			boolean shouldNotify = flagged && !inCooldown;

			evaluations.add(new GeOfferEvaluation(
				offer,
				status,
				wikiHigh,
				wikiLow,
				gapGp,
				gapPct,
				netUnit,
				netRemaining,
				inCooldown,
				shouldNotify
			));
		}

		evaluations.sort(Comparator
			.comparingInt((GeOfferEvaluation e) -> statusSortRank(e.getStatus()))
			.thenComparingInt(e -> e.getOffer().getSlot()));

		return new GeOffersReport(
			Collections.unmodifiableList(evaluations),
			activeCount,
			undercutCount,
			completedCount
		);
	}

	private static int statusSortRank(OfferStatus status)
	{
		switch (status)
		{
			case UNDERCUT:
			case OUTBID:
				return 0;
			case COMPLETED:
				return 1;
			case COMPETITIVE:
				return 2;
			case NO_PRICE:
			default:
				return 3;
		}
	}
}

package com.bankgepricealerts.logic;

import com.bankgepricealerts.model.BankMoverItem;
import com.bankgepricealerts.model.PriceAlertRule;
import com.bankgepricealerts.model.PriceAlertRule.AlertCondition;
import com.bankgepricealerts.model.PriceBasis;
import com.bankgepricealerts.model.WikiPriceEntry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.Value;

public final class BankMoverAnalyzer
{
	private BankMoverAnalyzer()
	{
	}

	public enum MoverSortMode
	{
		STACK_GP_DELTA("GP Impact"),
		PERCENT_MOVE("% Change"),
		STACK_VALUE("Stack Value"),
		NAME("Name");

		private final String label;

		MoverSortMode(String label)
		{
			this.label = label;
		}

		@Override
		public String toString()
		{
			return label;
		}
	}

	public interface ItemMetadataLookup
	{
		String getName(int itemId);
		int getHighAlchPrice(int itemId);
	}

	@Value
	public static class AnalysisParams
	{
		double minMoverPercent;
		long minStackValueGp;
		long minDailyVolume;
		long maxQuoteAgeSec;
		long cooldownMs;
		long nowEpochMs;
		MoverSortMode sortMode;
		PriceBasis priceBasis;
	}

	@Value
	public static class AlertEvaluation
	{
		PriceAlertRule rule;
		long currentPrice;
		long latestHigh;
		long latestLow;
		int bankQuantity;
		boolean placeholderInBank;
		boolean conditionMet;
		boolean bankedRequirementMet;
		boolean triggered;
		boolean inCooldown;
		double distancePercent;
		double currentChangePercent;
		boolean valid24h;
		boolean staleQuoteBlocked;
		PriceBasis priceBasis;

		public boolean shouldNotifyNow()
		{
			return triggered && rule.isEnabled() && !inCooldown;
		}
	}

	public enum OverlayTagKind
	{
		SELL_ALERT,
		BUY_ALERT,
		PCT_UP_ALERT,
		PCT_DOWN_ALERT,
		MOVER_GAIN,
		MOVER_LOSS
	}

	@Value
	public static class BankOverlayTag
	{
		int itemId;
		String itemName;
		OverlayTagKind kind;
		String badge;
		long currentPrice;
		long latestHigh;
		long latestLow;
		long targetPrice;
		double targetPercent;
		double changePercent;
		long stackDeltaGp;
		int bankQuantity;
		@Nullable
		PriceBasis priceBasis;
	}

	@Value
	public static class BankMarketReport
	{
		boolean bankLoaded;
		boolean pricesLoaded;
		int bankedUniqueCount;
		int placeholderCount;
		int staleSkippedCount;
		int staleOrLowVolDeltaCount;
		long staleOrLowVolDeltaGp;
		long totalBankGeValue;
		long totalBank24hDeltaGp;
		double totalBank24hDeltaPercent;
		int qualifyingGainers;
		int qualifyingLosers;
		int activeTriggeredAlerts;
		List<BankMoverItem> movers;
		List<AlertEvaluation> alertEvaluations;
		Map<Integer, BankOverlayTag> alertHighlights;
		Map<Integer, BankOverlayTag> placeholderBuyHighlights;
		Map<Integer, BankOverlayTag> moverHighlights;

		public static BankMarketReport empty()
		{
			return new BankMarketReport(
				false, false, 0, 0, 0, 0, 0L, 0L, 0L, 0.0, 0, 0, 0,
				Collections.emptyList(),
				Collections.emptyList(),
				Collections.emptyMap(),
				Collections.emptyMap(),
				Collections.emptyMap()
			);
		}
	}

	public static BankMarketReport analyze(
		Map<Integer, Integer> bankCounts,
		Set<Integer> placeholderIds,
		Map<Integer, WikiPriceEntry> prices,
		List<PriceAlertRule> rules,
		ItemMetadataLookup metadata,
		AnalysisParams params)
	{
		Map<Integer, Integer> safeBank = bankCounts != null ? bankCounts : Collections.emptyMap();
		Set<Integer> safePlaceholders = placeholderIds != null ? placeholderIds : Collections.emptySet();
		Map<Integer, WikiPriceEntry> safePrices = prices != null ? prices : Collections.emptyMap();
		List<PriceAlertRule> safeRules = rules != null ? rules : Collections.emptyList();
		PriceBasis basis = params.getPriceBasis() != null ? params.getPriceBasis() : PriceBasis.WIKI_MID;

		boolean bankLoaded = !safeBank.isEmpty() || !safePlaceholders.isEmpty();
		boolean pricesLoaded = !safePrices.isEmpty();
		long nowEpochSec = params.getNowEpochMs() / 1000L;

		long totalValue = 0L;
		long totalBaseline24h = 0L;
		long totalDeltaGp = 0L;
		int qualifyingGainers = 0;
		int qualifyingLosers = 0;
		int staleSkipped = 0;
		int staleOrLowVolDeltaCount = 0;
		long staleOrLowVolDeltaGp = 0L;

		List<BankMoverItem> movers = new ArrayList<>();
		Map<Integer, BankOverlayTag> moverHighlights = new LinkedHashMap<>();

		for (Map.Entry<Integer, Integer> entry : safeBank.entrySet())
		{
			int itemId = entry.getKey();
			int qty = entry.getValue();
			if (itemId <= 0 || qty <= 0)
			{
				continue;
			}
			WikiPriceEntry price = safePrices.get(itemId);
			if (price == null || !price.hasValidLatest())
			{
				continue;
			}

			long latest = price.getLatestMid();
			long stackValue = safeMultiply(latest, qty);
			totalValue = safeAdd(totalValue, stackValue);

			long avg24h = price.getAvg24hMid();
			long unitChange = price.getUnitChangeGp();
			long stackDelta = safeMultiply(unitChange, qty);
			double pct = price.getChangePercent();
			long vol = price.getVolume24h();
			boolean freshQuote = price.isQuoteFresh(nowEpochSec, params.getMaxQuoteAgeSec());

			if (avg24h > 0L)
			{
				totalBaseline24h = safeAdd(totalBaseline24h, safeMultiply(avg24h, qty));
				totalDeltaGp = safeAdd(totalDeltaGp, stackDelta);

				if (vol < params.getMinDailyVolume() || !freshQuote)
				{
					if (stackDelta != 0L && stackValue >= params.getMinStackValueGp())
					{
						staleOrLowVolDeltaCount++;
					}
					staleOrLowVolDeltaGp = safeAdd(staleOrLowVolDeltaGp, stackDelta);
				}
			}

			boolean passesValueAndVol = stackValue >= params.getMinStackValueGp()
				&& vol >= params.getMinDailyVolume()
				&& avg24h > 0L;

			if (passesValueAndVol)
			{
				if (!freshQuote)
				{
					staleSkipped++;
					continue;
				}

				String name = metadata != null ? metadata.getName(itemId) : ("Item #" + itemId);
				int ha = metadata != null ? metadata.getHighAlchPrice(itemId) : 0;

				movers.add(new BankMoverItem(
					itemId,
					name,
					qty,
					latest,
					price.getLatestHigh(),
					price.getLatestLow(),
					avg24h,
					unitChange,
					stackValue,
					stackDelta,
					pct,
					vol,
					ha
				));

				if (Math.abs(pct) >= params.getMinMoverPercent())
				{
					if (pct > 0.0)
					{
						qualifyingGainers++;
						moverHighlights.put(itemId, new BankOverlayTag(
							itemId,
							name,
							OverlayTagKind.MOVER_GAIN,
							GpFormat.formatShortBadgePercent(pct),
							latest,
							price.getLatestHigh(),
							price.getLatestLow(),
							0L,
							0.0,
							pct,
							stackDelta,
							qty,
							null
						));
					}
					else if (pct < 0.0)
					{
						qualifyingLosers++;
						moverHighlights.put(itemId, new BankOverlayTag(
							itemId,
							name,
							OverlayTagKind.MOVER_LOSS,
							GpFormat.formatShortBadgePercent(pct),
							latest,
							price.getLatestHigh(),
							price.getLatestLow(),
							0L,
							0.0,
							pct,
							stackDelta,
							qty,
							null
						));
					}
				}
			}
		}

		sortMovers(movers, params.getSortMode());

		double overallPct = totalBaseline24h > 0L
			? ((double) totalDeltaGp * 100.0) / (double) totalBaseline24h
			: 0.0;

		List<AlertEvaluation> evaluations = new ArrayList<>(safeRules.size());
		Map<Integer, BankOverlayTag> alertHighlights = new LinkedHashMap<>();
		Map<Integer, BankOverlayTag> placeholderBuyHighlights = new LinkedHashMap<>();
		int triggeredCount = 0;

		for (PriceAlertRule rule : safeRules)
		{
			WikiPriceEntry price = safePrices.get(rule.getItemId());
			AlertCondition cond = rule.getCondition();
			long latestHigh = price != null ? price.getLatestHigh() : 0L;
			long latestLow = price != null ? price.getLatestLow() : 0L;
			double pct = price != null ? price.getChangePercent() : 0.0;
			int bankQty = safeBank.getOrDefault(rule.getItemId(), 0);
			boolean isPlaceholder = bankQty <= 0 && safePlaceholders.contains(rule.getItemId());

			long currentPrice;
			boolean condMet;
			boolean has24h = price != null && price.hasValidLatest() && price.hasValid24h();
			boolean staleQuoteBlocked = false;
			double distancePct = 0.0;

			if (cond.isPercentCondition())
			{
				currentPrice = price != null ? price.getLatestMid() : 0L;
				boolean fresh = has24h && price.isQuoteFresh(nowEpochSec, params.getMaxQuoteAgeSec());
				staleQuoteBlocked = has24h && !fresh;
				condMet = fresh && rule.isPercentConditionMet(pct);
				if (has24h)
				{
					double targetPct = rule.getTargetPercent();
					distancePct = cond == AlertCondition.MOVE_UP_PCT
						? (pct - targetPct)
						: ((-pct) - targetPct);
				}
			}
			else
			{
				currentPrice = price != null ? price.getPriceForAlert(cond, basis) : 0L;
				condMet = rule.isConditionMet(currentPrice);
				if (currentPrice > 0L && rule.getTargetPrice() > 0L)
				{
					distancePct = ((double) (currentPrice - rule.getTargetPrice()) * 100.0) / (double) rule.getTargetPrice();
				}
			}

			boolean bankOk = !rule.isOnlyWhenBanked() || bankQty > 0;
			boolean triggered = rule.isEnabled() && condMet && bankOk;
			boolean inCooldown = rule.getLastTriggeredEpochMs() > 0L
				&& (params.getNowEpochMs() - rule.getLastTriggeredEpochMs()) < params.getCooldownMs();

			AlertEvaluation eval = new AlertEvaluation(
				rule,
				currentPrice,
				latestHigh,
				latestLow,
				bankQty,
				isPlaceholder,
				condMet,
				bankOk,
				triggered,
				inCooldown,
				distancePct,
				pct,
				has24h,
				staleQuoteBlocked,
				basis
			);
			evaluations.add(eval);

			if (triggered)
			{
				triggeredCount++;
				OverlayTagKind kind = tagKindForCondition(cond);
				String badge = badgeForCondition(cond, pct);
				long stackDelta = price != null && bankQty > 0 ? safeMultiply(price.getUnitChangeGp(), bankQty) : 0L;
				BankOverlayTag candidate = new BankOverlayTag(
					rule.getItemId(),
					rule.getItemName(),
					kind,
					badge,
					currentPrice,
					latestHigh,
					latestLow,
					cond.isPercentCondition() ? 0L : rule.getTargetPrice(),
					cond.isPercentCondition() ? rule.getTargetPercent() : 0.0,
					pct,
					stackDelta,
					bankQty,
					cond.isPercentCondition() ? null : basis
				);
				mergeAlertHighlight(alertHighlights, candidate);
				if (cond == AlertCondition.BUY_BELOW)
				{
					mergePlaceholderBuyHighlight(placeholderBuyHighlights, candidate);
				}
			}
		}

		// Sort triggered alerts first, then enabled, then alphabetically
		evaluations.sort(Comparator
			.comparing(AlertEvaluation::isTriggered, Comparator.reverseOrder())
			.thenComparing((AlertEvaluation e) -> e.getRule().isEnabled(), Comparator.reverseOrder())
			.thenComparing(e -> e.getRule().getItemName(), String.CASE_INSENSITIVE_ORDER));

		return new BankMarketReport(
			bankLoaded,
			pricesLoaded,
			safeBank.size(),
			safePlaceholders.size(),
			staleSkipped,
			staleOrLowVolDeltaCount,
			staleOrLowVolDeltaGp,
			totalValue,
			totalDeltaGp,
			overallPct,
			qualifyingGainers,
			qualifyingLosers,
			triggeredCount,
			Collections.unmodifiableList(movers),
			Collections.unmodifiableList(evaluations),
			Collections.unmodifiableMap(alertHighlights),
			Collections.unmodifiableMap(placeholderBuyHighlights),
			Collections.unmodifiableMap(moverHighlights)
		);
	}

	private static OverlayTagKind tagKindForCondition(AlertCondition cond)
	{
		switch (cond)
		{
			case SELL_ABOVE:
				return OverlayTagKind.SELL_ALERT;
			case BUY_BELOW:
				return OverlayTagKind.BUY_ALERT;
			case MOVE_UP_PCT:
				return OverlayTagKind.PCT_UP_ALERT;
			case MOVE_DOWN_PCT:
			default:
				return OverlayTagKind.PCT_DOWN_ALERT;
		}
	}

	private static String badgeForCondition(AlertCondition cond, double changePct)
	{
		switch (cond)
		{
			case SELL_ABOVE:
				return "SELL";
			case BUY_BELOW:
				return "BUY";
			case MOVE_UP_PCT:
			case MOVE_DOWN_PCT:
			default:
				return GpFormat.formatShortBadgePercent(changePct);
		}
	}

	private static void mergeAlertHighlight(Map<Integer, BankOverlayTag> highlights, BankOverlayTag candidate)
	{
		BankOverlayTag existing = highlights.get(candidate.getItemId());
		if (existing == null || shouldReplaceAlertTag(existing, candidate))
		{
			highlights.put(candidate.getItemId(), candidate);
		}
	}

	private static void mergePlaceholderBuyHighlight(Map<Integer, BankOverlayTag> buyHighlights, BankOverlayTag candidate)
	{
		BankOverlayTag existing = buyHighlights.get(candidate.getItemId());
		if (existing == null || candidate.getTargetPrice() < existing.getTargetPrice())
		{
			buyHighlights.put(candidate.getItemId(), candidate);
		}
	}

	private static boolean shouldReplaceAlertTag(BankOverlayTag existing, BankOverlayTag candidate)
	{
		int existingRank = alertKindPriority(existing.getKind());
		int candidateRank = alertKindPriority(candidate.getKind());
		if (candidateRank != existingRank)
		{
			return candidateRank < existingRank;
		}
		switch (candidate.getKind())
		{
			case SELL_ALERT:
				return candidate.getTargetPrice() > existing.getTargetPrice();
			case BUY_ALERT:
				return candidate.getTargetPrice() < existing.getTargetPrice();
			case PCT_UP_ALERT:
			case PCT_DOWN_ALERT:
				return candidate.getTargetPercent() > existing.getTargetPercent();
			default:
				return false;
		}
	}

	private static int alertKindPriority(OverlayTagKind kind)
	{
		switch (kind)
		{
			case SELL_ALERT:
				return 0;
			case BUY_ALERT:
				return 1;
			case PCT_UP_ALERT:
				return 2;
			case PCT_DOWN_ALERT:
				return 3;
			default:
				return 4;
		}
	}

	private static void sortMovers(List<BankMoverItem> movers, @Nullable MoverSortMode mode)
	{
		MoverSortMode m = mode != null ? mode : MoverSortMode.STACK_GP_DELTA;
		switch (m)
		{
			case PERCENT_MOVE:
				movers.sort(Comparator
					.comparingDouble((BankMoverItem i) -> Math.abs(i.getChangePercent())).reversed()
					.thenComparing(Comparator.comparingLong((BankMoverItem i) -> Math.abs(i.getTotalStackChangeGp())).reversed()));
				break;
			case STACK_VALUE:
				movers.sort(Comparator
					.comparingLong(BankMoverItem::getTotalStackValue).reversed()
					.thenComparing(BankMoverItem::getName, String.CASE_INSENSITIVE_ORDER));
				break;
			case NAME:
				movers.sort(Comparator.comparing(BankMoverItem::getName, String.CASE_INSENSITIVE_ORDER));
				break;
			case STACK_GP_DELTA:
			default:
				movers.sort(Comparator
					.comparingLong((BankMoverItem i) -> Math.abs(i.getTotalStackChangeGp())).reversed()
					.thenComparing(Comparator.comparingDouble((BankMoverItem i) -> Math.abs(i.getChangePercent())).reversed()));
				break;
		}
	}

	private static long safeMultiply(long a, long b)
	{
		try
		{
			return Math.multiplyExact(a, b);
		}
		catch (ArithmeticException ex)
		{
			return (a < 0) ^ (b < 0) ? Long.MIN_VALUE / 2 : Long.MAX_VALUE / 2;
		}
	}

	private static long safeAdd(long a, long b)
	{
		try
		{
			return Math.addExact(a, b);
		}
		catch (ArithmeticException ex)
		{
			return b > 0 ? Long.MAX_VALUE / 2 : Long.MIN_VALUE / 2;
		}
	}
}

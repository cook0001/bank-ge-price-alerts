package com.bankgepricealerts.logic;

import com.bankgepricealerts.model.BankMoverItem;
import com.bankgepricealerts.model.PriceAlertRule;
import com.bankgepricealerts.model.PriceAlertRule.AlertCondition;
import com.bankgepricealerts.model.WikiPriceEntry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
		long cooldownMs;
		long nowEpochMs;
		MoverSortMode sortMode;
	}

	@Value
	public static class AlertEvaluation
	{
		PriceAlertRule rule;
		long currentPrice;
		long latestHigh;
		long latestLow;
		int bankQuantity;
		boolean conditionMet;
		boolean bankedRequirementMet;
		boolean triggered;
		boolean inCooldown;
		double distancePercent;

		public boolean shouldNotifyNow()
		{
			return triggered && rule.isEnabled() && !inCooldown;
		}
	}

	public enum OverlayTagKind
	{
		SELL_ALERT,
		BUY_ALERT,
		MOVER_GAIN,
		MOVER_LOSS
	}

	@Value
	public static class BankOverlayTag
	{
		int itemId;
		OverlayTagKind kind;
		String badge;
		String tooltip;
	}

	@Value
	public static class BankMarketReport
	{
		boolean bankLoaded;
		boolean pricesLoaded;
		int bankedUniqueCount;
		long totalBankGeValue;
		long totalBank24hDeltaGp;
		double totalBank24hDeltaPercent;
		int qualifyingGainers;
		int qualifyingLosers;
		int activeTriggeredAlerts;
		List<BankMoverItem> movers;
		List<AlertEvaluation> alertEvaluations;
		Map<Integer, BankOverlayTag> alertHighlights;
		Map<Integer, BankOverlayTag> moverHighlights;

		public static BankMarketReport empty()
		{
			return new BankMarketReport(
				false, false, 0, 0L, 0L, 0.0, 0, 0, 0,
				Collections.emptyList(),
				Collections.emptyList(),
				Collections.emptyMap(),
				Collections.emptyMap()
			);
		}
	}

	public static BankMarketReport analyze(
		Map<Integer, Integer> bankCounts,
		Map<Integer, WikiPriceEntry> prices,
		List<PriceAlertRule> rules,
		ItemMetadataLookup metadata,
		AnalysisParams params)
	{
		Map<Integer, Integer> safeBank = bankCounts != null ? bankCounts : Collections.emptyMap();
		Map<Integer, WikiPriceEntry> safePrices = prices != null ? prices : Collections.emptyMap();
		List<PriceAlertRule> safeRules = rules != null ? rules : Collections.emptyList();

		boolean bankLoaded = !safeBank.isEmpty();
		boolean pricesLoaded = !safePrices.isEmpty();

		long totalValue = 0L;
		long totalBaseline24h = 0L;
		long totalDeltaGp = 0L;
		int qualifyingGainers = 0;
		int qualifyingLosers = 0;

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

			if (avg24h > 0L)
			{
				totalBaseline24h = safeAdd(totalBaseline24h, safeMultiply(avg24h, qty));
				totalDeltaGp = safeAdd(totalDeltaGp, stackDelta);
			}

			boolean passesValueAndVol = stackValue >= params.getMinStackValueGp()
				&& vol >= params.getMinDailyVolume()
				&& avg24h > 0L;

			if (passesValueAndVol)
			{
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
							OverlayTagKind.MOVER_GAIN,
							GpFormat.formatShortBadgePercent(pct),
							name + ": " + GpFormat.formatSignedPercent(pct) + " (" + GpFormat.formatSignedGp(stackDelta) + ")"
						));
					}
					else if (pct < 0.0)
					{
						qualifyingLosers++;
						moverHighlights.put(itemId, new BankOverlayTag(
							itemId,
							OverlayTagKind.MOVER_LOSS,
							GpFormat.formatShortBadgePercent(pct),
							name + ": " + GpFormat.formatSignedPercent(pct) + " (" + GpFormat.formatSignedGp(stackDelta) + ")"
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
		int triggeredCount = 0;

		for (PriceAlertRule rule : safeRules)
		{
			WikiPriceEntry price = safePrices.get(rule.getItemId());
			long currentPrice = price != null ? price.getLatestMid() : 0L;
			long latestHigh = price != null ? price.getLatestHigh() : 0L;
			long latestLow = price != null ? price.getLatestLow() : 0L;
			int bankQty = safeBank.getOrDefault(rule.getItemId(), 0);

			boolean condMet = rule.isConditionMet(currentPrice);
			boolean bankOk = !rule.isOnlyWhenBanked() || bankQty > 0;
			boolean triggered = rule.isEnabled() && condMet && bankOk;
			boolean inCooldown = rule.getLastTriggeredEpochMs() > 0L
				&& (params.getNowEpochMs() - rule.getLastTriggeredEpochMs()) < params.getCooldownMs();

			double distancePct = 0.0;
			if (currentPrice > 0L && rule.getTargetPrice() > 0L)
			{
				distancePct = ((double) (currentPrice - rule.getTargetPrice()) * 100.0) / (double) rule.getTargetPrice();
			}

			AlertEvaluation eval = new AlertEvaluation(
				rule,
				currentPrice,
				latestHigh,
				latestLow,
				bankQty,
				condMet,
				bankOk,
				triggered,
				inCooldown,
				distancePct
			);
			evaluations.add(eval);

			if (triggered)
			{
				triggeredCount++;
				OverlayTagKind kind = rule.getCondition() == AlertCondition.SELL_ABOVE
					? OverlayTagKind.SELL_ALERT
					: OverlayTagKind.BUY_ALERT;
				String badge = kind == OverlayTagKind.SELL_ALERT ? "SELL" : "BUY";
				alertHighlights.putIfAbsent(rule.getItemId(), new BankOverlayTag(
					rule.getItemId(),
					kind,
					badge,
					rule.getItemName() + " " + rule.getCondition().getDisplayName() + " " + GpFormat.formatGp(rule.getTargetPrice())
				));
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
			totalValue,
			totalDeltaGp,
			overallPct,
			qualifyingGainers,
			qualifyingLosers,
			triggeredCount,
			Collections.unmodifiableList(movers),
			Collections.unmodifiableList(evaluations),
			Collections.unmodifiableMap(alertHighlights),
			Collections.unmodifiableMap(moverHighlights)
		);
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

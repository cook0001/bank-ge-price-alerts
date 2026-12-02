package com.bankgepricealerts.model;

public class PriceAlertRule
{
	public enum AlertCondition
	{
		SELL_ABOVE("Sell Above", false),
		BUY_BELOW("Buy Below", false),
		MOVE_UP_PCT("24h Up %", true),
		MOVE_DOWN_PCT("24h Down %", true);

		private final String displayName;
		private final boolean percentCondition;

		AlertCondition(String displayName, boolean percentCondition)
		{
			this.displayName = displayName;
			this.percentCondition = percentCondition;
		}

		public String getDisplayName()
		{
			return displayName;
		}

		public boolean isPercentCondition()
		{
			return percentCondition;
		}

		@Override
		public String toString()
		{
			return displayName;
		}
	}

	private final String id;
	private final int itemId;
	private final String itemName;
	private final AlertCondition condition;
	private final long targetPrice;
	private final double targetPercent;
	private final boolean enabled;
	private final boolean onlyWhenBanked;
	private final boolean oneShot;
	private final long lastTriggeredEpochMs;

	public PriceAlertRule()
	{
		this.id = "";
		this.itemId = 0;
		this.itemName = "";
		this.condition = AlertCondition.SELL_ABOVE;
		this.targetPrice = 1L;
		this.targetPercent = 0.0;
		this.enabled = true;
		this.onlyWhenBanked = false;
		this.oneShot = false;
		this.lastTriggeredEpochMs = 0L;
	}

	public PriceAlertRule(
		String id,
		int itemId,
		String itemName,
		AlertCondition condition,
		long targetPrice,
		boolean enabled,
		boolean onlyWhenBanked,
		long lastTriggeredEpochMs)
	{
		this(id, itemId, itemName, condition, targetPrice, 0.0, enabled, onlyWhenBanked, false, lastTriggeredEpochMs);
	}

	public PriceAlertRule(
		String id,
		int itemId,
		String itemName,
		AlertCondition condition,
		long targetPrice,
		double targetPercent,
		boolean enabled,
		boolean onlyWhenBanked,
		boolean oneShot,
		long lastTriggeredEpochMs)
	{
		this.id = id;
		this.itemId = itemId;
		this.itemName = itemName != null ? itemName : ("Item #" + itemId);
		this.condition = condition != null ? condition : AlertCondition.SELL_ABOVE;
		this.targetPrice = Math.max(1L, targetPrice);
		this.targetPercent = this.condition.isPercentCondition() ? clampPercent(targetPercent) : 0.0;
		this.enabled = enabled;
		this.onlyWhenBanked = onlyWhenBanked;
		this.oneShot = oneShot;
		this.lastTriggeredEpochMs = Math.max(0L, lastTriggeredEpochMs);
	}

	private static double clampPercent(double pct)
	{
		if (!Double.isFinite(pct) || pct < 0.1)
		{
			return 0.1;
		}
		return Math.min(1000.0, pct);
	}

	public String getId()
	{
		return id;
	}

	public int getItemId()
	{
		return itemId;
	}

	public String getItemName()
	{
		return itemName != null ? itemName : ("Item #" + itemId);
	}

	public AlertCondition getCondition()
	{
		return condition != null ? condition : AlertCondition.SELL_ABOVE;
	}

	public PriceAlertRule withEnabled(boolean enabled)
	{
		return new PriceAlertRule(
			id,
			itemId,
			itemName,
			condition,
			targetPrice,
			targetPercent,
			enabled,
			onlyWhenBanked,
			oneShot,
			lastTriggeredEpochMs
		);
	}

	public PriceAlertRule withTriggered(long triggerEpochMs, boolean applyOneShot)
	{
		return new PriceAlertRule(
			id,
			itemId,
			itemName,
			condition,
			targetPrice,
			targetPercent,
			applyOneShot && oneShot ? false : enabled,
			onlyWhenBanked,
			oneShot,
			triggerEpochMs
		);
	}

	public long getTargetPrice()
	{
		return Math.max(1L, targetPrice);
	}

	public double getTargetPercent()
	{
		return getCondition().isPercentCondition() ? clampPercent(targetPercent) : 0.0;
	}

	public boolean isEnabled()
	{
		return enabled;
	}

	public boolean isOnlyWhenBanked()
	{
		return onlyWhenBanked;
	}

	public boolean isOneShot()
	{
		return oneShot;
	}

	public long getLastTriggeredEpochMs()
	{
		return Math.max(0L, lastTriggeredEpochMs);
	}

	public boolean isConditionMet(long currentPrice)
	{
		if (currentPrice <= 0L)
		{
			return false;
		}
		AlertCondition cond = getCondition();
		if (cond == AlertCondition.SELL_ABOVE)
		{
			return currentPrice >= getTargetPrice();
		}
		if (cond == AlertCondition.BUY_BELOW)
		{
			return currentPrice <= getTargetPrice();
		}
		return false;
	}

	public boolean isPercentConditionMet(double changePercent)
	{
		if (!Double.isFinite(changePercent))
		{
			return false;
		}
		AlertCondition cond = getCondition();
		if (cond == AlertCondition.MOVE_UP_PCT)
		{
			return changePercent >= getTargetPercent();
		}
		if (cond == AlertCondition.MOVE_DOWN_PCT)
		{
			return changePercent <= -getTargetPercent();
		}
		return false;
	}
}

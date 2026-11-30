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

	private String id;
	private int itemId;
	private String itemName;
	private AlertCondition condition;
	private long targetPrice;
	private double targetPercent;
	private boolean enabled;
	private boolean onlyWhenBanked;
	private boolean oneShot;
	private long lastTriggeredEpochMs;

	public PriceAlertRule()
	{
		this.condition = AlertCondition.SELL_ABOVE;
		this.enabled = true;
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

	public void setCondition(AlertCondition condition)
	{
		this.condition = condition != null ? condition : AlertCondition.SELL_ABOVE;
	}

	public long getTargetPrice()
	{
		return Math.max(1L, targetPrice);
	}

	public void setTargetPrice(long targetPrice)
	{
		this.targetPrice = Math.max(1L, targetPrice);
	}

	public double getTargetPercent()
	{
		return getCondition().isPercentCondition() ? clampPercent(targetPercent) : 0.0;
	}

	public void setTargetPercent(double targetPercent)
	{
		this.targetPercent = getCondition().isPercentCondition() ? clampPercent(targetPercent) : 0.0;
	}

	public boolean isEnabled()
	{
		return enabled;
	}

	public void setEnabled(boolean enabled)
	{
		this.enabled = enabled;
	}

	public boolean isOnlyWhenBanked()
	{
		return onlyWhenBanked;
	}

	public void setOnlyWhenBanked(boolean onlyWhenBanked)
	{
		this.onlyWhenBanked = onlyWhenBanked;
	}

	public boolean isOneShot()
	{
		return oneShot;
	}

	public void setOneShot(boolean oneShot)
	{
		this.oneShot = oneShot;
	}

	public long getLastTriggeredEpochMs()
	{
		return Math.max(0L, lastTriggeredEpochMs);
	}

	public void setLastTriggeredEpochMs(long lastTriggeredEpochMs)
	{
		this.lastTriggeredEpochMs = Math.max(0L, lastTriggeredEpochMs);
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

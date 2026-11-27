package com.bankgepricealerts.model;

public class PriceAlertRule
{
	public enum AlertCondition
	{
		SELL_ABOVE("Sell Above"),
		BUY_BELOW("Buy Below");

		private final String displayName;

		AlertCondition(String displayName)
		{
			this.displayName = displayName;
		}

		public String getDisplayName()
		{
			return displayName;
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
	private boolean enabled;
	private boolean onlyWhenBanked;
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
		this.id = id;
		this.itemId = itemId;
		this.itemName = itemName != null ? itemName : ("Item #" + itemId);
		this.condition = condition != null ? condition : AlertCondition.SELL_ABOVE;
		this.targetPrice = Math.max(1L, targetPrice);
		this.enabled = enabled;
		this.onlyWhenBanked = onlyWhenBanked;
		this.lastTriggeredEpochMs = Math.max(0L, lastTriggeredEpochMs);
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
		if (getCondition() == AlertCondition.SELL_ABOVE)
		{
			return currentPrice >= getTargetPrice();
		}
		return currentPrice <= getTargetPrice();
	}
}

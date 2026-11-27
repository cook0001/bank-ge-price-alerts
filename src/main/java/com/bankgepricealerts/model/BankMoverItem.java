package com.bankgepricealerts.model;

import lombok.Value;

@Value
public class BankMoverItem
{
	int itemId;
	String name;
	int bankQuantity;
	long latestPrice;
	long latestHigh;
	long latestLow;
	long avg24hPrice;
	long unitChangeGp;
	long totalStackValue;
	long totalStackChangeGp;
	double changePercent;
	long volume24h;
	int highAlchPrice;
}

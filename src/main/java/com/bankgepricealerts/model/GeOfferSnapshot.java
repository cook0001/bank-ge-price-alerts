package com.bankgepricealerts.model;

import lombok.Value;

@Value
public class GeOfferSnapshot
{
	public enum OfferSide
	{
		BUY,
		SELL
	}

	public enum OfferProgress
	{
		ACTIVE,
		COMPLETED
	}

	int slot;
	int itemId;
	String itemName;
	OfferSide side;
	OfferProgress progress;
	long offerPrice;
	int quantitySold;
	int totalQuantity;
	long spent;

	public int getRemainingQuantity()
	{
		return Math.max(0, totalQuantity - quantitySold);
	}

	public String getOfferKey()
	{
		return slot + ":" + itemId + ":" + side + ":" + offerPrice;
	}
}

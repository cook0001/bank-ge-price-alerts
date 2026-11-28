package com.bankgepricealerts.model;

import lombok.Getter;

@Getter
public enum PriceBasis
{
	WIKI_MID("Wiki Mid"),
	INSTANT_EXECUTION("Instant Sell / Buy"),
	TOP_OFFER("Top Offer (High / Low)");

	private final String displayName;

	PriceBasis(String displayName)
	{
		this.displayName = displayName;
	}

	@Override
	public String toString()
	{
		return displayName;
	}
}

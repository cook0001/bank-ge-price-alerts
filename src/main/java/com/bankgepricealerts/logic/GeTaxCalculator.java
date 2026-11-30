package com.bankgepricealerts.logic;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import net.runelite.api.gameval.ItemID;

public final class GeTaxCalculator
{
	public static final long TAX_CAP_PER_ITEM = 5_000_000L;
	public static final long TAX_FREE_UNDER_GP = 50L;

	private static final Set<Integer> EXEMPT_ITEM_IDS;

	static
	{
		Set<Integer> exempt = new HashSet<>();
		exempt.add(ItemID.OSRS_BOND);
		exempt.add(ItemID.BOUGHT_OSRS_BOND);
		EXEMPT_ITEM_IDS = Collections.unmodifiableSet(exempt);
	}

	private GeTaxCalculator()
	{
	}

	public static boolean isTaxExempt(int itemId, long grossPrice)
	{
		return grossPrice < TAX_FREE_UNDER_GP || EXEMPT_ITEM_IDS.contains(itemId);
	}

	public static long taxPerItem(int itemId, long grossPrice)
	{
		if (grossPrice <= 0L || isTaxExempt(itemId, grossPrice))
		{
			return 0L;
		}
		long rawTax;
		try
		{
			rawTax = Math.multiplyExact(grossPrice, 2L) / 100L;
		}
		catch (ArithmeticException ex)
		{
			rawTax = TAX_CAP_PER_ITEM;
		}
		return Math.min(rawTax, TAX_CAP_PER_ITEM);
	}

	public static long netSellPerItem(int itemId, long grossPrice)
	{
		if (grossPrice <= 0L)
		{
			return 0L;
		}
		return Math.max(0L, grossPrice - taxPerItem(itemId, grossPrice));
	}

	public static long netSellStack(int itemId, long grossPrice, int qty)
	{
		int safeQty = Math.max(0, qty);
		if (grossPrice <= 0L || safeQty == 0)
		{
			return 0L;
		}
		long netUnit = netSellPerItem(itemId, grossPrice);
		try
		{
			return Math.multiplyExact(netUnit, (long) safeQty);
		}
		catch (ArithmeticException ex)
		{
			return Long.MAX_VALUE / 2L;
		}
	}

	public static long postTaxFlipMargin(int itemId, long instantBuyHigh, long instantSellLow)
	{
		if (instantBuyHigh <= 0L || instantSellLow <= 0L)
		{
			return 0L;
		}
		return netSellPerItem(itemId, instantBuyHigh) - instantSellLow;
	}
}

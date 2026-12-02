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
		// Bonds
		exempt.add(ItemID.OSRS_BOND);
		exempt.add(ItemID.BOUGHT_OSRS_BOND);
		// Energy potions
		exempt.add(ItemID._4DOSE1ENERGY);
		exempt.add(ItemID._3DOSE1ENERGY);
		exempt.add(ItemID._2DOSE1ENERGY);
		exempt.add(ItemID._1DOSE1ENERGY);
		// Low-level combat consumables
		exempt.add(ItemID.BRONZE_ARROW);
		exempt.add(ItemID.BRONZE_DART);
		exempt.add(ItemID.IRON_ARROW);
		exempt.add(ItemID.IRON_DART);
		exempt.add(ItemID.MINDRUNE);
		exempt.add(ItemID.STEEL_ARROW);
		exempt.add(ItemID.STEEL_DART);
		// Low-level food
		exempt.add(ItemID.BASS);
		exempt.add(ItemID.BREAD);
		exempt.add(ItemID.CAKE);
		exempt.add(ItemID.COOKED_CHICKEN);
		exempt.add(ItemID.COOKED_MEAT);
		exempt.add(ItemID.HERRING);
		exempt.add(ItemID.LOBSTER);
		exempt.add(ItemID.MACKEREL);
		exempt.add(ItemID.MEAT_PIE);
		exempt.add(ItemID.PIKE);
		exempt.add(ItemID.SALMON);
		exempt.add(ItemID.SHRIMP);
		exempt.add(ItemID.TUNA);
		// Teleports & jewellery
		exempt.add(ItemID.POH_TABLET_ARDOUGNETELEPORT);
		exempt.add(ItemID.POH_TABLET_CAMELOTTELEPORT);
		exempt.add(ItemID.POH_TABLET_FORTISTELEPORT);
		exempt.add(ItemID.POH_TABLET_FALADORTELEPORT);
		exempt.add(ItemID.NECKLACE_OF_MINIGAMES_8);
		exempt.add(ItemID.POH_TABLET_KOURENDTELEPORT);
		exempt.add(ItemID.POH_TABLET_LUMBRIDGETELEPORT);
		exempt.add(ItemID.RING_OF_DUELING_8);
		exempt.add(ItemID.POH_TABLET_TELEPORTTOHOUSE);
		exempt.add(ItemID.POH_TABLET_VARROCKTELEPORT);
		// Tools
		exempt.add(ItemID.CHISEL);
		exempt.add(ItemID.GARDENING_TROWEL);
		exempt.add(ItemID.GLASSBLOWINGPIPE);
		exempt.add(ItemID.HAMMER);
		exempt.add(ItemID.NEEDLE);
		exempt.add(ItemID.PESTLE_AND_MORTAR);
		exempt.add(ItemID.RAKE);
		exempt.add(ItemID.POH_SAW);
		exempt.add(ItemID.SECATEURS);
		exempt.add(ItemID.DIBBER);
		exempt.add(ItemID.SHEARS);
		exempt.add(ItemID.SPADE);
		exempt.add(ItemID.WATERING_CAN_0);
		exempt.add(ItemID.WATERING_CAN_1);
		exempt.add(ItemID.WATERING_CAN_2);
		exempt.add(ItemID.WATERING_CAN_3);
		exempt.add(ItemID.WATERING_CAN_4);
		exempt.add(ItemID.WATERING_CAN_5);
		exempt.add(ItemID.WATERING_CAN_6);
		exempt.add(ItemID.WATERING_CAN_7);
		exempt.add(ItemID.WATERING_CAN_8);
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

package com.bankgepricealerts;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public class BankGePriceAlertsPluginTest
{
	@SuppressWarnings("unchecked")
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(BankGePriceAlertsPlugin.class);
		RuneLite.main(args);
	}
}

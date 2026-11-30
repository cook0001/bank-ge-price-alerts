package com.bankgepricealerts;

import com.bankgepricealerts.logic.AlertStorage;
import com.bankgepricealerts.model.PriceBasis;
import java.awt.Color;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Notification;
import net.runelite.client.config.Range;

@ConfigGroup(AlertStorage.CONFIG_GROUP)
public interface BankGePriceAlertsConfig extends Config
{
	@ConfigSection(
		name = "Polling & Notifications",
		description = "Control OSRS Wiki price refresh cadence and alert notifications",
		position = 0
	)
	String pollingSection = "pollingSection";

	@ConfigSection(
		name = "Bank Movers",
		description = "Filter thresholds for automatic 24-hour bank mover tracking",
		position = 1
	)
	String moversSection = "moversSection";

	@ConfigSection(
		name = "Bank Highlights",
		description = "Customize item borders and badges inside the open bank window",
		position = 2
	)
	String highlightsSection = "highlightsSection";

	@ConfigSection(
		name = "GE Offers",
		description = "Monitor active Grand Exchange offers against live Wiki instant buy/sell prices",
		position = 3
	)
	String geOffersSection = "geOffersSection";

	@Range(min = 5, max = 30)
	@ConfigItem(
		keyName = "refreshIntervalMinutes",
		name = "Refresh interval (min)",
		description = "Minutes between automatic OSRS Wiki price refreshes (minimum 5 minutes)",
		section = pollingSection,
		position = 0
	)
	default int refreshIntervalMinutes()
	{
		return 5;
	}

	@ConfigItem(
		keyName = "notifyChat",
		name = "In-game chat alerts",
		description = "Print a message in the game chat when a price alert triggers",
		section = pollingSection,
		position = 1
	)
	default boolean notifyChat()
	{
		return true;
	}

	@ConfigItem(
		keyName = "desktopNotification",
		name = "Desktop notification",
		description = "Send a RuneLite notification when a price alert triggers",
		section = pollingSection,
		position = 2
	)
	default Notification desktopNotification()
	{
		return Notification.ON;
	}

	@Range(min = 5, max = 1440)
	@ConfigItem(
		keyName = "alertCooldownMinutes",
		name = "Alert cooldown (min)",
		description = "Minimum minutes before the same alert sends another chat or desktop notification",
		section = pollingSection,
		position = 3
	)
	default int alertCooldownMinutes()
	{
		return 30;
	}

	@ConfigItem(
		keyName = "priceBasis",
		name = "Alert price basis",
		description = "Wiki price used when evaluating alerts: Wiki Mid, Instant Sell/Buy (low for sell, high for buy), or Top Offer (high for sell, low for buy)",
		section = pollingSection,
		position = 4
	)
	default PriceBasis priceBasis()
	{
		return PriceBasis.WIKI_MID;
	}

	@Range(min = 1, max = 50)
	@ConfigItem(
		keyName = "minMoverPercent",
		name = "Min 24h move (%)",
		description = "Minimum absolute 24-hour percentage change required to highlight a bank mover",
		section = moversSection,
		position = 0
	)
	default int minMoverPercent()
	{
		return 5;
	}

	@Range(min = 0, max = 2_000_000_000)
	@ConfigItem(
		keyName = "minStackValueGp",
		name = "Min stack value (GP)",
		description = "Ignore banked stacks worth less than this GP value in the Movers tab and bank highlights",
		section = moversSection,
		position = 1
	)
	default int minStackValueGp()
	{
		return 100_000;
	}

	@Range(min = 0, max = 1_000_000)
	@ConfigItem(
		keyName = "minDailyVolume",
		name = "Min 24h GE volume",
		description = "Ignore thinly traded items with fewer than this many 24-hour Wiki trades",
		section = moversSection,
		position = 2
	)
	default int minDailyVolume()
	{
		return 20;
	}

	@Range(min = 0, max = 168)
	@ConfigItem(
		keyName = "maxQuoteAgeHours",
		name = "Max quote age (hrs)",
		description = "Ignore bank movers whose latest Wiki trade is older than this many hours (0 disables stale filtering)",
		section = moversSection,
		position = 3
	)
	default int maxQuoteAgeHours()
	{
		return 24;
	}

	@ConfigItem(
		keyName = "highlightAlertsInBank",
		name = "Highlight triggered alerts",
		description = "Draw SELL and BUY borders and badges on triggered alert items inside your bank",
		section = highlightsSection,
		position = 0
	)
	default boolean highlightAlertsInBank()
	{
		return true;
	}

	@ConfigItem(
		keyName = "highlightMoversInBank",
		name = "Highlight 24h bank movers",
		description = "Draw percentage change borders and badges on qualifying 24h movers inside your bank",
		section = highlightsSection,
		position = 1
	)
	default boolean highlightMoversInBank()
	{
		return true;
	}

	@ConfigItem(
		keyName = "highlightBuyOnPlaceholders",
		name = "Mark BUY alerts on placeholders",
		description = "Draw a dashed BUY border and badge on empty bank placeholders when a Buy Below alert triggers",
		section = highlightsSection,
		position = 2
	)
	default boolean highlightBuyOnPlaceholders()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showBankHoverTooltip",
		name = "Bank hover price tooltip",
		description = "Show live Wiki buy/sell spread, 24h move, and target details when hovering highlighted items in your bank",
		section = highlightsSection,
		position = 3
	)
	default boolean showBankHoverTooltip()
	{
		return true;
	}

	@ConfigItem(
		keyName = "alertSellColor",
		name = "Sell alert color",
		description = "Border and badge color for triggered Sell Above alerts in the bank",
		section = highlightsSection,
		position = 4
	)
	default Color alertSellColor()
	{
		return new Color(74, 214, 124);
	}

	@ConfigItem(
		keyName = "alertBuyColor",
		name = "Buy alert color",
		description = "Border and badge color for triggered Buy Below alerts in the bank",
		section = highlightsSection,
		position = 5
	)
	default Color alertBuyColor()
	{
		return new Color(77, 168, 255);
	}

	@ConfigItem(
		keyName = "moverGainColor",
		name = "Mover gain color",
		description = "Border and badge color for positive 24h movers in the bank",
		section = highlightsSection,
		position = 6
	)
	default Color moverGainColor()
	{
		return new Color(82, 204, 130);
	}

	@ConfigItem(
		keyName = "moverLossColor",
		name = "Mover loss color",
		description = "Border and badge color for negative 24h movers in the bank",
		section = highlightsSection,
		position = 7
	)
	default Color moverLossColor()
	{
		return new Color(235, 95, 85);
	}

	@ConfigItem(
		keyName = "notifyGeUndercuts",
		name = "Notify on GE undercuts",
		description = "Send chat and desktop notifications when an active GE offer is undercut or outbid (uses alert cooldown)",
		section = geOffersSection,
		position = 0
	)
	default boolean notifyGeUndercuts()
	{
		return false;
	}
}

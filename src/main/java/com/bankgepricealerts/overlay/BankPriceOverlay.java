package com.bankgepricealerts.overlay;

import com.bankgepricealerts.BankGePriceAlertsConfig;
import com.bankgepricealerts.BankGePriceAlertsPlugin;
import com.bankgepricealerts.logic.BankMoverAnalyzer.BankMarketReport;
import com.bankgepricealerts.logic.BankMoverAnalyzer.BankOverlayTag;
import com.bankgepricealerts.logic.BankMoverAnalyzer.OverlayTagKind;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.WidgetItemOverlay;

@Singleton
public class BankPriceOverlay extends WidgetItemOverlay
{
	private static final Color DEFAULT_SELL = new Color(74, 214, 124);
	private static final Color DEFAULT_BUY = new Color(77, 168, 255);
	private static final Color DEFAULT_GAIN = new Color(82, 204, 130);
	private static final Color DEFAULT_LOSS = new Color(235, 95, 85);
	private static final Color BADGE_BG = new Color(18, 18, 20, 210);
	private static final Color TEXT_SHADOW = new Color(0, 0, 0, 220);

	private final BankGePriceAlertsPlugin plugin;
	private final BankGePriceAlertsConfig config;

	private volatile Color sellBorder = DEFAULT_SELL;
	private volatile Color sellFill = withAlpha(DEFAULT_SELL, 42);
	private volatile Color buyBorder = DEFAULT_BUY;
	private volatile Color buyFill = withAlpha(DEFAULT_BUY, 42);
	private volatile Color gainBorder = DEFAULT_GAIN;
	private volatile Color gainFill = withAlpha(DEFAULT_GAIN, 30);
	private volatile Color lossBorder = DEFAULT_LOSS;
	private volatile Color lossFill = withAlpha(DEFAULT_LOSS, 30);

	@Inject
	public BankPriceOverlay(BankGePriceAlertsPlugin plugin, BankGePriceAlertsConfig config)
	{
		this.plugin = plugin;
		this.config = config;
		showOnBank();
		refreshCachedColors();
	}

	public void refreshCachedColors()
	{
		Color sell = nonNull(config.alertSellColor(), DEFAULT_SELL);
		Color buy = nonNull(config.alertBuyColor(), DEFAULT_BUY);
		Color gain = nonNull(config.moverGainColor(), DEFAULT_GAIN);
		Color loss = nonNull(config.moverLossColor(), DEFAULT_LOSS);

		sellBorder = sell;
		sellFill = withAlpha(sell, 46);
		buyBorder = buy;
		buyFill = withAlpha(buy, 46);
		gainBorder = gain;
		gainFill = withAlpha(gain, 30);
		lossBorder = loss;
		lossFill = withAlpha(loss, 30);
	}

	@Override
	public void renderItemOverlay(Graphics2D graphics, int itemId, WidgetItem widgetItem)
	{
		if (widgetItem == null || widgetItem.getQuantity() <= 0)
		{
			return;
		}
		boolean showAlerts = config.highlightAlertsInBank();
		boolean showMovers = config.highlightMoversInBank();
		if (!showAlerts && !showMovers)
		{
			return;
		}

		BankMarketReport report = plugin.getLatestReport();
		if (report == null)
		{
			return;
		}

		int canonicalId = plugin.resolveCanonicalId(itemId);
		BankOverlayTag tag = null;
		if (showAlerts)
		{
			tag = report.getAlertHighlights().get(canonicalId);
		}
		if (tag == null && showMovers)
		{
			tag = report.getMoverHighlights().get(canonicalId);
		}
		if (tag == null)
		{
			return;
		}

		Rectangle bounds = widgetItem.getCanvasBounds();
		if (bounds == null || bounds.width <= 0 || bounds.height <= 0)
		{
			return;
		}

		Color border;
		Color fill;
		switch (tag.getKind())
		{
			case SELL_ALERT:
				border = sellBorder;
				fill = sellFill;
				break;
			case BUY_ALERT:
				border = buyBorder;
				fill = buyFill;
				break;
			case MOVER_GAIN:
				border = gainBorder;
				fill = gainFill;
				break;
			case MOVER_LOSS:
			default:
				border = lossBorder;
				fill = lossFill;
				break;
		}

		graphics.setColor(fill);
		graphics.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);

		graphics.setColor(border);
		graphics.drawRect(bounds.x, bounds.y, bounds.width - 1, bounds.height - 1);

		String badge = tag.getBadge();
		if (badge == null || badge.isEmpty())
		{
			return;
		}

		Font smallFont = FontManager.getRunescapeSmallFont();
		graphics.setFont(smallFont);
		FontMetrics fm = graphics.getFontMetrics();
		int textW = fm.stringWidth(badge);
		int textH = fm.getAscent();
		int pillW = Math.min(bounds.width - 2, textW + 4);
		int pillH = textH + 2;
		int pillX = bounds.x + bounds.width - pillW - 1;
		int pillY = bounds.y + bounds.height - pillH - 1;

		graphics.setColor(BADGE_BG);
		graphics.fillRect(pillX, pillY, pillW, pillH);

		int textX = pillX + Math.max(1, (pillW - textW) / 2);
		int textY = pillY + textH;

		graphics.setColor(TEXT_SHADOW);
		graphics.drawString(badge, textX + 1, textY + 1);
		graphics.setColor(border);
		graphics.drawString(badge, textX, textY);
	}

	private static Color nonNull(Color color, Color fallback)
	{
		return color != null ? color : fallback;
	}

	private static Color withAlpha(Color color, int alpha)
	{
		return new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha);
	}
}

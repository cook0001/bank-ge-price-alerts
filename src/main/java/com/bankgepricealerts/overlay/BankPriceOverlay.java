package com.bankgepricealerts.overlay;

import com.bankgepricealerts.BankGePriceAlertsConfig;
import com.bankgepricealerts.BankGePriceAlertsPlugin;
import com.bankgepricealerts.logic.BankMoverAnalyzer.BankMarketReport;
import com.bankgepricealerts.logic.BankMoverAnalyzer.BankOverlayTag;
import com.bankgepricealerts.logic.BankMoverAnalyzer.OverlayTagKind;
import com.bankgepricealerts.logic.GeTaxCalculator;
import com.bankgepricealerts.logic.GpFormat;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.Stroke;
import java.util.Locale;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.Point;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.WidgetItemOverlay;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;
import net.runelite.client.util.ColorUtil;

@Singleton
public class BankPriceOverlay extends WidgetItemOverlay
{
	private static final Color DEFAULT_SELL = new Color(74, 214, 124);
	private static final Color DEFAULT_BUY = new Color(77, 168, 255);
	private static final Color DEFAULT_GAIN = new Color(82, 204, 130);
	private static final Color DEFAULT_LOSS = new Color(235, 95, 85);
	private static final Color TOOLTIP_MUTED = new Color(190, 190, 196);
	private static final Color TOOLTIP_AMBER = new Color(238, 185, 68);
	private static final Color BADGE_BG = new Color(18, 18, 20, 210);
	private static final Color TEXT_SHADOW = new Color(0, 0, 0, 220);
	private static final Stroke DASHED_STROKE = new BasicStroke(
		1.0f,
		BasicStroke.CAP_BUTT,
		BasicStroke.JOIN_MITER,
		10.0f,
		new float[]{3.0f, 3.0f},
		0.0f
	);

	private final Client client;
	private final TooltipManager tooltipManager;
	private final BankGePriceAlertsPlugin plugin;
	private final BankGePriceAlertsConfig config;

	private volatile Color sellBorder = DEFAULT_SELL;
	private volatile Color sellFill = withAlpha(DEFAULT_SELL, 46);
	private volatile Color buyBorder = DEFAULT_BUY;
	private volatile Color buyFill = withAlpha(DEFAULT_BUY, 46);
	private volatile Color buyPlaceholderFill = withAlpha(DEFAULT_BUY, 22);
	private volatile Color gainBorder = DEFAULT_GAIN;
	private volatile Color gainFill = withAlpha(DEFAULT_GAIN, 30);
	private volatile Color lossBorder = DEFAULT_LOSS;
	private volatile Color lossFill = withAlpha(DEFAULT_LOSS, 30);

	@Inject
	public BankPriceOverlay(
		Client client,
		TooltipManager tooltipManager,
		BankGePriceAlertsPlugin plugin,
		BankGePriceAlertsConfig config)
	{
		this.client = client;
		this.tooltipManager = tooltipManager;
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
		buyPlaceholderFill = withAlpha(buy, 22);
		gainBorder = gain;
		gainFill = withAlpha(gain, 30);
		lossBorder = loss;
		lossFill = withAlpha(loss, 30);
	}

	@Override
	public void renderItemOverlay(Graphics2D graphics, int itemId, WidgetItem widgetItem)
	{
		if (widgetItem == null)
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

		Widget widget = widgetItem.getWidget();
		boolean isPlaceholder = plugin.isPlaceholderRawItem(itemId)
			|| widgetItem.getQuantity() <= 0
			|| (widget != null && widget.getOpacity() > 0);

		int canonicalId = plugin.resolveCanonicalId(itemId);
		BankOverlayTag tag = null;
		if (isPlaceholder)
		{
			if (showAlerts && config.highlightBuyOnPlaceholders())
			{
				tag = report.getPlaceholderBuyHighlights().get(canonicalId);
			}
		}
		else
		{
			if (showAlerts)
			{
				tag = report.getAlertHighlights().get(canonicalId);
			}
			if (tag == null && showMovers)
			{
				tag = report.getMoverHighlights().get(canonicalId);
			}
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
				fill = isPlaceholder ? buyPlaceholderFill : buyFill;
				break;
			case PCT_UP_ALERT:
				border = sellBorder;
				fill = sellFill;
				break;
			case PCT_DOWN_ALERT:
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
		if (isPlaceholder)
		{
			Stroke previous = graphics.getStroke();
			graphics.setStroke(DASHED_STROKE);
			graphics.drawRect(bounds.x, bounds.y, bounds.width - 1, bounds.height - 1);
			graphics.setStroke(previous);
		}
		else
		{
			graphics.drawRect(bounds.x, bounds.y, bounds.width - 1, bounds.height - 1);
		}

		String badge = tag.getBadge();
		if (badge != null && !badge.isEmpty() && bounds.width > 6)
		{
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

			int textX = textW <= pillW - 2
				? pillX + (pillW - textW) / 2
				: pillX + 1;
			int textY = pillY + textH;

			Shape prevClip = graphics.getClip();
			graphics.clipRect(pillX, pillY, pillW, pillH);
			graphics.setColor(TEXT_SHADOW);
			graphics.drawString(badge, textX + 1, textY + 1);
			graphics.setColor(border);
			graphics.drawString(badge, textX, textY);
			graphics.setClip(prevClip);
		}

		if (config.showBankHoverTooltip() && !client.isMenuOpen())
		{
			Point mouse = client.getMouseCanvasPosition();
			if (isMouseOverVisibleSlot(mouse, bounds, widget))
			{
				tooltipManager.add(new Tooltip(buildHoverTooltip(tag, border, isPlaceholder)));
			}
		}
	}

	private static boolean isMouseOverVisibleSlot(Point mouse, Rectangle bounds, Widget widget)
	{
		if (mouse == null)
		{
			return false;
		}
		int mx = mouse.getX();
		int my = mouse.getY();
		int x1 = bounds.x;
		int y1 = bounds.y;
		int x2 = bounds.x + bounds.width;
		int y2 = bounds.y + bounds.height;

		if (widget != null)
		{
			Widget parent = widget.getParent();
			if (parent != null)
			{
				Rectangle parentBounds = parent.getBounds();
				if (parentBounds != null && parentBounds.width > 0 && parentBounds.height > 0)
				{
					x1 = Math.max(x1, parentBounds.x);
					y1 = Math.max(y1, parentBounds.y);
					x2 = Math.min(x2, parentBounds.x + parentBounds.width);
					y2 = Math.min(y2, parentBounds.y + parentBounds.height);
				}
			}
		}
		return x2 > x1 && y2 > y1 && mx >= x1 && mx < x2 && my >= y1 && my < y2;
	}

	private String buildHoverTooltip(BankOverlayTag tag, Color accent, boolean isPlaceholder)
	{
		StringBuilder sb = new StringBuilder(220);
		String headerTag = isPlaceholder ? (tag.getBadge() + " - Placeholder") : tag.getBadge();
		if (tag.getKind() == OverlayTagKind.PCT_UP_ALERT || tag.getKind() == OverlayTagKind.PCT_DOWN_ALERT)
		{
			headerTag += " Alert";
		}
		sb.append(ColorUtil.wrapWithColorTag("[" + headerTag + "] ", accent))
			.append(ColorUtil.wrapWithColorTag(tag.getItemName(), Color.WHITE));

		if (tag.getKind() == OverlayTagKind.SELL_ALERT || tag.getKind() == OverlayTagKind.BUY_ALERT)
		{
			if (tag.getTargetPrice() > 0L)
			{
				String op = tag.getKind() == OverlayTagKind.SELL_ALERT ? ">=" : "<=";
				String basisTxt = tag.getPriceBasis() != null ? (" (" + tag.getPriceBasis().getDisplayName() + ")") : "";
				sb.append("</br>")
					.append(ColorUtil.wrapWithColorTag("Target: " + op + " " + GpFormat.formatGp(tag.getTargetPrice()) + " gp", accent))
					.append(ColorUtil.wrapWithColorTag(basisTxt, TOOLTIP_MUTED));
				if (tag.getKind() == OverlayTagKind.SELL_ALERT)
				{
					long netTarget = GeTaxCalculator.netSellPerItem(tag.getItemId(), tag.getTargetPrice());
					sb.append("</br>")
						.append(ColorUtil.wrapWithColorTag("Net at target: " + GpFormat.formatGp(netTarget) + " gp (after 2% tax)", TOOLTIP_MUTED));
				}
			}
		}
		else if (tag.getKind() == OverlayTagKind.PCT_UP_ALERT || tag.getKind() == OverlayTagKind.PCT_DOWN_ALERT)
		{
			boolean isUp = tag.getKind() == OverlayTagKind.PCT_UP_ALERT;
			String op = isUp ? ">=" : "<=";
			double signedTarget = isUp ? tag.getTargetPercent() : -tag.getTargetPercent();
			sb.append("</br>")
				.append(ColorUtil.wrapWithColorTag(
					String.format(Locale.US, "Target: %s %s (24h)", op, GpFormat.formatSignedPercent(signedTarget)),
					accent
				));
		}

		sb.append("</br>")
			.append(ColorUtil.wrapWithColorTag("Wiki Now: " + GpFormat.formatGp(tag.getCurrentPrice()) + " gp", Color.WHITE));

		if (tag.getLatestHigh() > 0L || tag.getLatestLow() > 0L)
		{
			sb.append("</br>")
				.append(ColorUtil.wrapWithColorTag(
					"Buy: " + GpFormat.formatGp(tag.getLatestHigh()) + " | Sell: " + GpFormat.formatGp(tag.getLatestLow()),
					TOOLTIP_MUTED
				));
			if (!isPlaceholder && tag.getLatestHigh() > 0L && tag.getLatestLow() > 0L)
			{
				long netInstantSell = GeTaxCalculator.netSellPerItem(tag.getItemId(), tag.getLatestLow());
				long margin = GeTaxCalculator.postTaxFlipMargin(tag.getItemId(), tag.getLatestHigh(), tag.getLatestLow());
				sb.append("</br>")
					.append(ColorUtil.wrapWithColorTag(
						"Net sell: " + GpFormat.formatGp(netInstantSell) + " | Margin: " + GpFormat.formatSignedGp(margin),
						TOOLTIP_MUTED
					));
			}
		}

		if (isPlaceholder)
		{
			sb.append("</br>")
				.append(ColorUtil.wrapWithColorTag("Placeholder (0 owned in bank)", TOOLTIP_AMBER));
		}
		else if (tag.getChangePercent() != 0.0)
		{
			Color moveColor = tag.getChangePercent() > 0.0 ? gainBorder : lossBorder;
			String moveLine = "24h: " + GpFormat.formatSignedPercent(tag.getChangePercent());
			if (tag.getStackDeltaGp() != 0L)
			{
				moveLine += " (" + GpFormat.formatSignedGp(tag.getStackDeltaGp()) + " stack)";
			}
			sb.append("</br>").append(ColorUtil.wrapWithColorTag(moveLine, moveColor));
		}

		return sb.toString();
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

package com.bankgepricealerts.ui;

import com.bankgepricealerts.logic.GpFormat;
import com.bankgepricealerts.model.PriceTimeseriesPoint;
import com.bankgepricealerts.model.SparklineRange;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

public class PriceSparklineComponent extends JPanel
{
	private static final Color CARD_BG = new Color(36, 36, 40);
	private static final Color CARD_BORDER = new Color(56, 56, 62);
	private static final Color BTN_BG = new Color(48, 48, 54);
	private static final Color TAB_ACTIVE_BG = new Color(54, 78, 110);
	private static final Color ACCENT_GREEN = new Color(74, 214, 124);
	private static final Color ACCENT_CORAL = new Color(235, 95, 85);
	private static final Color ACCENT_BLUE = new Color(77, 168, 255);
	private static final Color ACCENT_AMBER = new Color(238, 185, 68);
	private static final Color TEXT_PRIMARY = Color.WHITE;
	private static final Color TEXT_MUTED = ColorScheme.LIGHT_GRAY_COLOR;
	private static final Color TEXT_DIM = new Color(138, 138, 146);
	private static final Stroke CURVE_STROKE = new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	private static final Stroke TARGET_STROKE = new BasicStroke(
		1.0f,
		BasicStroke.CAP_BUTT,
		BasicStroke.JOIN_MITER,
		10.0f,
		new float[]{4.0f, 3.0f},
		0.0f
	);

	private final Map<SparklineRange, JButton> rangeButtons = new EnumMap<>(SparklineRange.class);
	private final JLabel rangeStatsLabel = new JLabel("--");
	private final PlotCanvas plotCanvas = new PlotCanvas();

	private SparklineRange activeRange = SparklineRange.H24;
	private List<PriceTimeseriesPoint> points = Collections.emptyList();
	private boolean loading = false;
	@Nullable
	private String errorMessage = null;
	private long targetPrice = 0L;
	@Nullable
	private Consumer<SparklineRange> onRangeChanged;

	public PriceSparklineComponent()
	{
		setLayout(new BorderLayout(0, 4));
		setBackground(CARD_BG);
		setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(CARD_BORDER),
			new EmptyBorder(5, 7, 6, 7)
		));
		setPreferredSize(new Dimension(0, 88));
		setMaximumSize(new Dimension(Integer.MAX_VALUE, 88));

		JPanel topBar = new JPanel(new BorderLayout(4, 0));
		topBar.setBackground(CARD_BG);

		JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
		btnRow.setBackground(CARD_BG);
		for (SparklineRange range : SparklineRange.values())
		{
			JButton btn = createRangeButton(range);
			rangeButtons.put(range, btn);
			btnRow.add(btn);
		}

		rangeStatsLabel.setFont(FontManager.getRunescapeSmallFont());
		rangeStatsLabel.setForeground(TEXT_DIM);

		topBar.add(btnRow, BorderLayout.WEST);
		topBar.add(rangeStatsLabel, BorderLayout.EAST);

		add(topBar, BorderLayout.NORTH);
		add(plotCanvas, BorderLayout.CENTER);
		updateRangeButtons();
	}

	public SparklineRange getActiveRange()
	{
		return activeRange;
	}

	public void setOnRangeChanged(@Nullable Consumer<SparklineRange> onRangeChanged)
	{
		this.onRangeChanged = onRangeChanged;
	}

	public void setLoading(boolean loading)
	{
		this.loading = loading;
		if (loading)
		{
			this.errorMessage = null;
			this.rangeStatsLabel.setText("Loading...");
		}
		plotCanvas.repaint();
	}

	public void setSeries(List<PriceTimeseriesPoint> points, @Nullable String errorMessage)
	{
		this.loading = false;
		this.errorMessage = errorMessage;
		this.points = points != null ? points : Collections.emptyList();
		updateStatsLabel();
		plotCanvas.repaint();
	}

	public void setTargetPrice(long targetPrice)
	{
		long normalized = Math.max(0L, targetPrice);
		if (this.targetPrice != normalized)
		{
			this.targetPrice = normalized;
			plotCanvas.repaint();
		}
	}

	public void clear()
	{
		this.loading = false;
		this.errorMessage = null;
		this.points = Collections.emptyList();
		this.targetPrice = 0L;
		this.rangeStatsLabel.setText("--");
		plotCanvas.repaint();
	}

	private JButton createRangeButton(SparklineRange range)
	{
		JButton btn = new JButton(range.getLabel());
		btn.setFont(FontManager.getRunescapeSmallFont());
		btn.setFocusPainted(false);
		btn.setBorderPainted(false);
		btn.setOpaque(true);
		btn.setMargin(new Insets(1, 5, 1, 5));
		btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		btn.addActionListener(e ->
		{
			if (activeRange != range)
			{
				activeRange = range;
				updateRangeButtons();
				if (onRangeChanged != null)
				{
					onRangeChanged.accept(range);
				}
			}
		});
		return btn;
	}

	private void updateRangeButtons()
	{
		for (Map.Entry<SparklineRange, JButton> entry : rangeButtons.entrySet())
		{
			boolean active = entry.getKey() == activeRange;
			entry.getValue().setBackground(active ? TAB_ACTIVE_BG : BTN_BG);
			entry.getValue().setForeground(active ? TEXT_PRIMARY : TEXT_MUTED);
		}
	}

	private void updateStatsLabel()
	{
		if (errorMessage != null)
		{
			rangeStatsLabel.setText("--");
			return;
		}
		if (points.isEmpty())
		{
			rangeStatsLabel.setText("No data");
			return;
		}
		long min = Long.MAX_VALUE;
		long max = Long.MIN_VALUE;
		for (PriceTimeseriesPoint pt : points)
		{
			long mid = pt.getMid();
			if (mid > 0L)
			{
				min = Math.min(min, mid);
				max = Math.max(max, mid);
			}
		}
		if (min == Long.MAX_VALUE)
		{
			rangeStatsLabel.setText("--");
			return;
		}
		rangeStatsLabel.setText(GpFormat.formatGp(min) + " - " + GpFormat.formatGp(max));
	}

	private final class PlotCanvas extends JPanel
	{
		PlotCanvas()
		{
			setBackground(new Color(26, 26, 30));
			setBorder(BorderFactory.createLineBorder(new Color(46, 46, 52)));
		}

		@Override
		protected void paintComponent(Graphics g)
		{
			super.paintComponent(g);
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

			int w = getWidth();
			int h = getHeight();
			if (w <= 8 || h <= 8)
			{
				g2.dispose();
				return;
			}

			if (loading)
			{
				drawCenteredMessage(g2, "Loading " + activeRange.getLabel() + " trend...", w, h);
				g2.dispose();
				return;
			}
			if (errorMessage != null)
			{
				drawCenteredMessage(g2, errorMessage, w, h);
				g2.dispose();
				return;
			}
			if (points.size() < 2)
			{
				drawCenteredMessage(g2, "Not enough trend data", w, h);
				g2.dispose();
				return;
			}

			long min = Long.MAX_VALUE;
			long max = Long.MIN_VALUE;
			long minTs = Long.MAX_VALUE;
			long maxTs = Long.MIN_VALUE;
			long first = 0L;
			long last = 0L;
			for (PriceTimeseriesPoint pt : points)
			{
				long mid = pt.getMid();
				if (mid <= 0L)
				{
					continue;
				}
				if (first == 0L)
				{
					first = mid;
				}
				last = mid;
				min = Math.min(min, mid);
				max = Math.max(max, mid);
				long ts = pt.getTimestampSec();
				if (ts > 0L)
				{
					minTs = Math.min(minTs, ts);
					maxTs = Math.max(maxTs, ts);
				}
			}
			if (first == 0L || min == Long.MAX_VALUE)
			{
				drawCenteredMessage(g2, "No trend points", w, h);
				g2.dispose();
				return;
			}

			int padX = 5;
			int padY = 6;
			int plotW = Math.max(1, w - padX * 2);
			int plotH = Math.max(1, h - padY * 2);
			long span = Math.max(1L, max - min);
			boolean useTimestampX = maxTs > minTs && minTs != Long.MAX_VALUE;
			long tsSpan = useTimestampX ? (maxTs - minTs) : 1L;

			Color lineColor = last > first ? ACCENT_GREEN : (last < first ? ACCENT_CORAL : ACCENT_BLUE);
			Color fillColor = new Color(lineColor.getRed(), lineColor.getGreen(), lineColor.getBlue(), 34);

			int n = points.size();
			int[] xs = new int[n];
			int[] ys = new int[n];
			int count = 0;

			for (int i = 0; i < n; i++)
			{
				PriceTimeseriesPoint pt = points.get(i);
				long mid = pt.getMid();
				if (mid <= 0L)
				{
					continue;
				}
				double xRatio = (useTimestampX && pt.getTimestampSec() > 0L)
					? (double) (pt.getTimestampSec() - minTs) / (double) tsSpan
					: (double) i / (double) Math.max(1, n - 1);
				int x = padX + (int) Math.round(xRatio * plotW);
				double norm = max == min ? 0.5 : (double) (mid - min) / (double) span;
				int y = padY + (int) Math.round((1.0 - norm) * plotH);
				xs[count] = x;
				ys[count] = y;
				count++;
			}

			if (count >= 2)
			{
				Polygon fillPoly = new Polygon();
				for (int i = 0; i < count; i++)
				{
					fillPoly.addPoint(xs[i], ys[i]);
				}
				fillPoly.addPoint(xs[count - 1], h - 1);
				fillPoly.addPoint(xs[0], h - 1);
				g2.setColor(fillColor);
				g2.fillPolygon(fillPoly);

				Stroke prev = g2.getStroke();
				g2.setStroke(CURVE_STROKE);
				g2.setColor(lineColor);
				g2.drawPolyline(xs, ys, count);
				g2.setStroke(prev);

				int endX = xs[count - 1];
				int endY = ys[count - 1];
				g2.fillOval(endX - 2, endY - 2, 5, 5);
			}

			if (targetPrice > 0L)
			{
				int targetY;
				String targetLabel;
				if (targetPrice > max)
				{
					targetY = padY;
					targetLabel = "Target ^";
				}
				else if (targetPrice < min)
				{
					targetY = h - padY;
					targetLabel = "Target v";
				}
				else
				{
					double norm = max == min ? 0.5 : (double) (targetPrice - min) / (double) span;
					targetY = padY + (int) Math.round((1.0 - norm) * plotH);
					targetLabel = "Target";
				}

				Stroke prev = g2.getStroke();
				g2.setStroke(TARGET_STROKE);
				g2.setColor(ACCENT_AMBER);
				g2.drawLine(padX, targetY, w - padX, targetY);
				g2.setStroke(prev);

				g2.setFont(FontManager.getRunescapeSmallFont());
				FontMetrics fm = g2.getFontMetrics();
				int lblW = fm.stringWidth(targetLabel);
				int lblY = targetY > fm.getAscent() + 2 ? targetY - 2 : targetY + fm.getAscent();
				g2.setColor(ACCENT_AMBER);
				g2.drawString(targetLabel, Math.max(padX, w - padX - lblW), lblY);
			}

			g2.dispose();
		}

		private void drawCenteredMessage(Graphics2D g2, String msg, int w, int h)
		{
			g2.setFont(FontManager.getRunescapeSmallFont());
			g2.setColor(TEXT_DIM);
			FontMetrics fm = g2.getFontMetrics();
			int tx = Math.max(4, (w - fm.stringWidth(msg)) / 2);
			int ty = (h + fm.getAscent() - fm.getDescent()) / 2;
			g2.drawString(msg, tx, ty);
		}
	}
}

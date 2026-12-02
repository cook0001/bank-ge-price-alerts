package com.bankgepricealerts.ui;

import com.bankgepricealerts.BankGePriceAlertsConfig;
import com.bankgepricealerts.BankGePriceAlertsPlugin;
import com.bankgepricealerts.BankGePriceAlertsPlugin.SearchResultItem;
import com.bankgepricealerts.logic.BankMoverAnalyzer.AlertEvaluation;
import com.bankgepricealerts.logic.BankMoverAnalyzer.BankMarketReport;
import com.bankgepricealerts.logic.BankMoverAnalyzer.MoverSortMode;
import com.bankgepricealerts.logic.GeOfferAnalyzer.GeOfferEvaluation;
import com.bankgepricealerts.logic.GeOfferAnalyzer.GeOffersReport;
import com.bankgepricealerts.logic.GeOfferAnalyzer.OfferStatus;
import com.bankgepricealerts.logic.GeTaxCalculator;
import com.bankgepricealerts.logic.GpFormat;
import com.bankgepricealerts.model.AccountMode;
import com.bankgepricealerts.model.BankMoverItem;
import com.bankgepricealerts.model.GeOfferSnapshot;
import com.bankgepricealerts.model.GeOfferSnapshot.OfferSide;
import com.bankgepricealerts.model.PriceAlertRule;
import com.bankgepricealerts.model.PriceAlertRule.AlertCondition;
import com.bankgepricealerts.model.PriceBasis;
import com.bankgepricealerts.model.WikiPriceEntry;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ScrollPaneConstants;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.util.AsyncBufferedImage;

public class BankGePriceAlertsPanel extends PluginPanel
{
	private static final int TAB_ALERTS = 0;
	private static final int TAB_MOVERS = 1;
	private static final int TAB_GE_OFFERS = 2;
	private static final int TAB_WATCH = 3;
	private static final int MAX_VISIBLE_MOVERS = 80;
	private static final int MAX_ICON_CACHE = 200;

	private static final Color SURFACE_BG = ColorScheme.DARKER_GRAY_COLOR;
	private static final Color CARD_BG = new Color(36, 36, 40);
	private static final Color CARD_BORDER = new Color(56, 56, 62);
	private static final Color INPUT_BG = new Color(24, 24, 28);
	private static final Color ACCENT_GREEN = new Color(74, 214, 124);
	private static final Color ACCENT_BLUE = new Color(77, 168, 255);
	private static final Color ACCENT_CORAL = new Color(235, 95, 85);
	private static final Color ACCENT_AMBER = new Color(238, 185, 68);
	private static final Color TEXT_PRIMARY = Color.WHITE;
	private static final Color TEXT_MUTED = ColorScheme.LIGHT_GRAY_COLOR;
	private static final Color TEXT_DIM = new Color(138, 138, 146);
	private static final Color BTN_BG = new Color(48, 48, 54);
	private static final Color BTN_HOVER = new Color(62, 62, 70);
	private static final Color TAB_ACTIVE_BG = new Color(54, 78, 110);

	private final BankGePriceAlertsPlugin plugin;
	private final ItemManager itemManager;

	private final Map<String, ImageIcon> scaledIconCache = new LinkedHashMap<String, ImageIcon>(64, 0.75f, true)
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, ImageIcon> eldest)
		{
			return size() > MAX_ICON_CACHE;
		}
	};

	private int selectedTab;
	private boolean disposed = false;
	private boolean alertsDirty = true;
	private boolean moversDirty = true;
	private boolean geOffersDirty = true;

	// Header widgets
	private final JLabel headerDeltaPill = new JLabel("Open Bank");
	private final JLabel lastUpdatedLabel = new JLabel("Wiki: loading...");
	private final JButton refreshBtn = createCompactButton("Refresh", BTN_BG, TEXT_PRIMARY);
	private final JButton alertsTabBtn = createTabButton("Alerts");
	private final JButton moversTabBtn = createTabButton("Movers");
	private final JButton geOffersTabBtn = createTabButton("GE Offers");
	private final JButton watchTabBtn = createTabButton("Watch");
	private final JLabel statusBar = new JLabel("Ready");

	// Center card holder + scroll
	private final JPanel bodyHost = new JPanel(new BorderLayout());

	// Alerts tab
	private final ViewportWidthPanel alertsListPanel = new ViewportWidthPanel();
	private final JScrollPane alertsScroll = createCleanScrollPane(alertsListPanel);
	private boolean confirmClearArmed = false;
	private final Timer confirmClearResetTimer;

	// Movers tab
	private final JPanel moversTabRoot = new JPanel(new BorderLayout(0, 6));
	private final ViewportWidthPanel moversListPanel = new ViewportWidthPanel();
	private final JScrollPane moversScroll = createCleanScrollPane(moversListPanel);
	private final JLabel bankTotalValueLabel = new JLabel("--");
	private final JLabel bankDeltaLabel = new JLabel("--");
	private final JLabel moverCountsLabel = new JLabel("0 up / 0 down");
	private final JLabel ironmanNoticeLabel = new JLabel();
	private final JComboBox<MoverSortMode> sortCombo = new JComboBox<>(MoverSortMode.values());
	private final JButton filterAllBtn = createCompactButton("All", TAB_ACTIVE_BG, TEXT_PRIMARY);
	private final JButton filterGainersBtn = createCompactButton("Gainers", BTN_BG, TEXT_MUTED);
	private final JButton filterLosersBtn = createCompactButton("Losers", BTN_BG, TEXT_MUTED);
	private final PlaceholderTextField moverSearchField = new PlaceholderTextField("Filter banked items...");
	private boolean updatingSortCombo = false;

	// GE Offers tab
	private final JPanel geOffersTabRoot = new JPanel(new BorderLayout(0, 6));
	private final ViewportWidthPanel geOffersListPanel = new ViewportWidthPanel();
	private final JScrollPane geOffersScroll = createCleanScrollPane(geOffersListPanel);
	private final JLabel geActiveCountLabel = new JLabel("0");
	private final JLabel geFlaggedCountLabel = new JLabel("0");
	private final JLabel geCompletedCountLabel = new JLabel("0");
	private final JLabel geIronmanNoticeLabel = new JLabel();

	// Watch (Add / Edit) tab
	private final ViewportWidthPanel watchTabPanel = new ViewportWidthPanel();
	private final JScrollPane watchScroll = createCleanScrollPane(watchTabPanel);
	private final JLabel watchHeaderLabel = new JLabel("Add Price Alert");
	private final JButton cancelEditBtn = createCompactButton("Cancel", BTN_BG, TEXT_MUTED);
	private final PlaceholderTextField itemSearchField = new PlaceholderTextField("Search any GE item...");
	private final ViewportWidthPanel searchResultsPanel = new ViewportWidthPanel();
	private final JPanel selectedItemCard = new JPanel(new BorderLayout(8, 2));
	private final JLabel selectedIconLabel = new JLabel();
	private final JLabel selectedNameLabel = new JLabel("No item selected");
	private final JLabel selectedPriceLabel = new JLabel("Search above or click + Alert on a bank mover");
	private final JLabel selectedSpreadLabel = new JLabel(" ");
	private final JLabel selectedMarginLabel = new JLabel(" ");
	private final PriceSparklineComponent sparklineComponent = new PriceSparklineComponent();
	private final ViewportWidthPanel existingItemRulesPanel = new ViewportWidthPanel();
	private final JButton sellAboveBtn = createCompactButton("Sell Above", TAB_ACTIVE_BG, ACCENT_GREEN);
	private final JButton buyBelowBtn = createCompactButton("Buy Below", BTN_BG, TEXT_MUTED);
	private final JButton moveUpPctBtn = createCompactButton("24h Up %", BTN_BG, TEXT_MUTED);
	private final JButton moveDownPctBtn = createCompactButton("24h Down %", BTN_BG, TEXT_MUTED);
	private final JLabel targetFieldLabel = new JLabel("Target Price (GP)");
	private final PlaceholderTextField targetGpField = new PlaceholderTextField("Target GP (e.g. 680k, 1.5m)");
	private final JLabel parsedTargetHint = new JLabel("Accepts shorthand: 680k, 1.5m, 2.2b");
	private final JLabel taxHintLabel = new JLabel(" ");
	private final JPanel presetRow = new JPanel(new GridLayout(1, 4, 4, 0));
	private final JButton onlyBankedToggle = createCompactButton("Only when banked: OFF", BTN_BG, TEXT_MUTED);
	private final JButton oneShotToggle = createCompactButton("One-shot (auto-pause): OFF", BTN_BG, TEXT_MUTED);
	private final JButton saveAlertBtn = createCompactButton("Save Alert", new Color(46, 118, 72), TEXT_PRIMARY);

	// Watch editor state
	@Nullable
	private String editingRuleId = null;
	private int selectedItemId = -1;
	private String selectedItemName = "";
	private AlertCondition selectedCondition = AlertCondition.SELL_ABOVE;
	private boolean selectedOnlyWhenBanked = false;
	private boolean selectedOneShot = false;
	private boolean targetManuallyEdited = false;
	private boolean programmaticTargetUpdate = false;
	private int sparklineRequestToken = 0;
	private int iconRequestToken = 0;
	private final Timer searchDebounceTimer;
	private final Timer clockRefreshTimer;

	public BankGePriceAlertsPanel(BankGePriceAlertsPlugin plugin, ItemManager itemManager)
	{
		super(false);
		this.plugin = plugin;
		this.itemManager = itemManager;
		this.selectedTab = plugin.getSavedSelectedTab();

		setLayout(new BorderLayout(0, 6));
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		setBorder(new EmptyBorder(8, 8, 8, 8));

		searchDebounceTimer = new Timer(160, e -> runItemSearch());
		searchDebounceTimer.setRepeats(false);

		confirmClearResetTimer = new Timer(4000, e ->
		{
			if (confirmClearArmed)
			{
				confirmClearArmed = false;
				renderAlertsList(plugin.getLatestReport());
			}
		});
		confirmClearResetTimer.setRepeats(false);

		clockRefreshTimer = new Timer(30_000, e -> updateLastUpdatedLabel());
		clockRefreshTimer.setRepeats(true);
		clockRefreshTimer.start();

		add(buildHeader(), BorderLayout.NORTH);
		add(bodyHost, BorderLayout.CENTER);
		add(buildStatusBar(), BorderLayout.SOUTH);

		buildMoversTab();
		buildGeOffersTab();
		buildWatchTab();

		switchTab(selectedTab, false);
		refreshView();
	}

	public void dispose()
	{
		disposed = true;
		searchDebounceTimer.stop();
		confirmClearResetTimer.stop();
		clockRefreshTimer.stop();
		scaledIconCache.clear();
	}

	private JPanel buildHeader()
	{
		JPanel header = new JPanel();
		header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
		header.setBackground(ColorScheme.DARK_GRAY_COLOR);

		JPanel titleRow = new JPanel(new BorderLayout(6, 0));
		titleRow.setBackground(ColorScheme.DARK_GRAY_COLOR);
		titleRow.setAlignmentX(Component.LEFT_ALIGNMENT);

		JLabel title = new JLabel("Bank GE Alerts");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(TEXT_PRIMARY);

		headerDeltaPill.setFont(FontManager.getRunescapeSmallFont());
		headerDeltaPill.setOpaque(true);
		headerDeltaPill.setBackground(CARD_BG);
		headerDeltaPill.setForeground(TEXT_MUTED);
		headerDeltaPill.setBorder(new EmptyBorder(2, 6, 2, 6));

		titleRow.add(title, BorderLayout.WEST);
		titleRow.add(headerDeltaPill, BorderLayout.EAST);
		header.add(titleRow);
		header.add(Box.createVerticalStrut(4));

		JPanel metaRow = new JPanel(new BorderLayout(6, 0));
		metaRow.setBackground(ColorScheme.DARK_GRAY_COLOR);
		metaRow.setAlignmentX(Component.LEFT_ALIGNMENT);

		lastUpdatedLabel.setFont(FontManager.getRunescapeSmallFont());
		lastUpdatedLabel.setForeground(TEXT_DIM);

		refreshBtn.setToolTipText("Refresh OSRS Wiki GE prices (60s cooldown)");
		refreshBtn.addActionListener(e ->
		{
			String msg = plugin.requestManualRefresh();
			setStatusMessage(msg, msg.startsWith("Wait"));
		});

		metaRow.add(lastUpdatedLabel, BorderLayout.WEST);
		metaRow.add(refreshBtn, BorderLayout.EAST);
		header.add(metaRow);
		header.add(Box.createVerticalStrut(6));

		JPanel tabsGrid = new JPanel(new GridLayout(2, 2, 4, 4));
		tabsGrid.setBackground(ColorScheme.DARK_GRAY_COLOR);
		tabsGrid.setAlignmentX(Component.LEFT_ALIGNMENT);

		alertsTabBtn.addActionListener(e -> switchTab(TAB_ALERTS, true));
		moversTabBtn.addActionListener(e -> switchTab(TAB_MOVERS, true));
		geOffersTabBtn.addActionListener(e -> switchTab(TAB_GE_OFFERS, true));
		watchTabBtn.addActionListener(e -> switchTab(TAB_WATCH, true));

		tabsGrid.add(alertsTabBtn);
		tabsGrid.add(moversTabBtn);
		tabsGrid.add(geOffersTabBtn);
		tabsGrid.add(watchTabBtn);
		header.add(tabsGrid);

		return header;
	}

	private JPanel buildStatusBar()
	{
		JPanel bar = new JPanel(new BorderLayout());
		bar.setBackground(SURFACE_BG);
		bar.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(CARD_BORDER),
			new EmptyBorder(4, 6, 4, 6)
		));
		statusBar.setFont(FontManager.getRunescapeSmallFont());
		statusBar.setForeground(TEXT_MUTED);
		bar.add(statusBar, BorderLayout.CENTER);
		return bar;
	}

	private void buildMoversTab()
	{
		moversTabRoot.setBackground(ColorScheme.DARK_GRAY_COLOR);

		JPanel topStack = new JPanel();
		topStack.setLayout(new BoxLayout(topStack, BoxLayout.Y_AXIS));
		topStack.setBackground(ColorScheme.DARK_GRAY_COLOR);

		JPanel summaryCard = createSummaryCard();
		addSummaryRow(summaryCard, "Bank GE Value", bankTotalValueLabel, true);
		summaryCard.add(Box.createVerticalStrut(2));
		addSummaryRow(summaryCard, "24h Net Change", bankDeltaLabel, false);
		summaryCard.add(Box.createVerticalStrut(2));
		addSummaryRow(summaryCard, "Qualifying Movers", moverCountsLabel, false);

		ironmanNoticeLabel.setFont(FontManager.getRunescapeSmallFont());
		ironmanNoticeLabel.setForeground(ACCENT_AMBER);
		ironmanNoticeLabel.setBorder(new EmptyBorder(4, 0, 0, 0));
		ironmanNoticeLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
		ironmanNoticeLabel.setVisible(false);
		summaryCard.add(ironmanNoticeLabel);

		topStack.add(summaryCard);
		topStack.add(Box.createVerticalStrut(6));

		JPanel sortRow = new JPanel(new BorderLayout(6, 0));
		sortRow.setBackground(ColorScheme.DARK_GRAY_COLOR);
		sortRow.setAlignmentX(Component.LEFT_ALIGNMENT);

		JLabel sortLbl = new JLabel("Sort");
		sortLbl.setFont(FontManager.getRunescapeSmallFont());
		sortLbl.setForeground(TEXT_MUTED);

		sortCombo.setFont(FontManager.getRunescapeSmallFont());
		sortCombo.setBackground(INPUT_BG);
		sortCombo.setForeground(TEXT_PRIMARY);
		sortCombo.setFocusable(false);
		sortCombo.setSelectedItem(plugin.getActiveSortMode());
		sortCombo.addActionListener(e ->
		{
			if (!updatingSortCombo)
			{
				MoverSortMode chosen = (MoverSortMode) sortCombo.getSelectedItem();
				if (chosen != null)
				{
					plugin.setActiveSortMode(chosen);
				}
			}
		});

		sortRow.add(sortLbl, BorderLayout.WEST);
		sortRow.add(sortCombo, BorderLayout.CENTER);
		topStack.add(sortRow);
		topStack.add(Box.createVerticalStrut(4));

		JPanel filterRow = new JPanel(new GridLayout(1, 3, 4, 0));
		filterRow.setBackground(ColorScheme.DARK_GRAY_COLOR);
		filterRow.setAlignmentX(Component.LEFT_ALIGNMENT);

		filterAllBtn.addActionListener(e -> plugin.setActiveMoverFilter("ALL"));
		filterGainersBtn.addActionListener(e -> plugin.setActiveMoverFilter("GAINERS"));
		filterLosersBtn.addActionListener(e -> plugin.setActiveMoverFilter("LOSERS"));

		filterRow.add(filterAllBtn);
		filterRow.add(filterGainersBtn);
		filterRow.add(filterLosersBtn);
		topStack.add(filterRow);
		topStack.add(Box.createVerticalStrut(4));

		moverSearchField.setAlignmentX(Component.LEFT_ALIGNMENT);
		moverSearchField.getDocument().addDocumentListener(simpleDocumentListener(() ->
		{
			if (selectedTab == TAB_MOVERS)
			{
				renderMoversList(plugin.getLatestReport());
			}
			else
			{
				moversDirty = true;
			}
		}));
		topStack.add(moverSearchField);

		moversTabRoot.add(topStack, BorderLayout.NORTH);
		moversTabRoot.add(moversScroll, BorderLayout.CENTER);
	}

	private void buildGeOffersTab()
	{
		geOffersTabRoot.setBackground(ColorScheme.DARK_GRAY_COLOR);

		JPanel summaryCard = createSummaryCard();
		addSummaryRow(summaryCard, "Active Offers", geActiveCountLabel, true);
		summaryCard.add(Box.createVerticalStrut(2));
		addSummaryRow(summaryCard, "Undercut / Outbid", geFlaggedCountLabel, false);
		summaryCard.add(Box.createVerticalStrut(2));
		addSummaryRow(summaryCard, "Ready to Collect", geCompletedCountLabel, false);

		geIronmanNoticeLabel.setFont(FontManager.getRunescapeSmallFont());
		geIronmanNoticeLabel.setForeground(ACCENT_AMBER);
		geIronmanNoticeLabel.setBorder(new EmptyBorder(4, 0, 0, 0));
		geIronmanNoticeLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
		geIronmanNoticeLabel.setVisible(false);
		summaryCard.add(geIronmanNoticeLabel);

		geOffersTabRoot.add(summaryCard, BorderLayout.NORTH);
		geOffersTabRoot.add(geOffersScroll, BorderLayout.CENTER);
	}

	private static JPanel createSummaryCard()
	{
		JPanel card = new JPanel();
		card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
		card.setBackground(CARD_BG);
		card.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(CARD_BORDER),
			new EmptyBorder(6, 8, 6, 8)
		));
		card.setAlignmentX(Component.LEFT_ALIGNMENT);
		return card;
	}

	private static void addSummaryRow(JPanel card, String labelText, JLabel valueLabel, boolean boldValue)
	{
		JPanel row = new JPanel(new BorderLayout());
		row.setBackground(CARD_BG);
		row.setAlignmentX(Component.LEFT_ALIGNMENT);
		JLabel title = new JLabel(labelText);
		title.setFont(FontManager.getRunescapeSmallFont());
		title.setForeground(TEXT_MUTED);
		valueLabel.setFont(boldValue ? FontManager.getRunescapeBoldFont() : FontManager.getRunescapeSmallFont());
		valueLabel.setForeground(boldValue ? TEXT_PRIMARY : TEXT_MUTED);
		row.add(title, BorderLayout.WEST);
		row.add(valueLabel, BorderLayout.EAST);
		card.add(row);
	}

	private void buildWatchTab()
	{
		watchTabPanel.setLayout(new BoxLayout(watchTabPanel, BoxLayout.Y_AXIS));
		watchTabPanel.setBackground(ColorScheme.DARK_GRAY_COLOR);

		JPanel headerRow = new JPanel(new BorderLayout(4, 0));
		headerRow.setBackground(ColorScheme.DARK_GRAY_COLOR);
		headerRow.setAlignmentX(Component.LEFT_ALIGNMENT);
		headerRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));

		watchHeaderLabel.setFont(FontManager.getRunescapeBoldFont());
		watchHeaderLabel.setForeground(TEXT_PRIMARY);
		cancelEditBtn.setVisible(false);
		cancelEditBtn.addActionListener(e -> resetWatchEditor());

		headerRow.add(watchHeaderLabel, BorderLayout.WEST);
		headerRow.add(cancelEditBtn, BorderLayout.EAST);
		watchTabPanel.add(headerRow);
		watchTabPanel.add(Box.createVerticalStrut(6));

		itemSearchField.setAlignmentX(Component.LEFT_ALIGNMENT);
		itemSearchField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
		itemSearchField.getDocument().addDocumentListener(simpleDocumentListener(() -> searchDebounceTimer.restart()));
		watchTabPanel.add(itemSearchField);
		watchTabPanel.add(Box.createVerticalStrut(4));

		searchResultsPanel.setLayout(new BoxLayout(searchResultsPanel, BoxLayout.Y_AXIS));
		searchResultsPanel.setBackground(ColorScheme.DARK_GRAY_COLOR);
		searchResultsPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
		watchTabPanel.add(searchResultsPanel);
		watchTabPanel.add(Box.createVerticalStrut(4));

		// Selected item preview card
		selectedItemCard.setBackground(CARD_BG);
		selectedItemCard.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(CARD_BORDER),
			new EmptyBorder(6, 8, 6, 8)
		));
		selectedItemCard.setAlignmentX(Component.LEFT_ALIGNMENT);
		selectedItemCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 88));

		selectedIconLabel.setPreferredSize(new Dimension(28, 26));
		selectedIconLabel.setHorizontalAlignment(SwingConstants.CENTER);

		JPanel selText = new JPanel();
		selText.setLayout(new BoxLayout(selText, BoxLayout.Y_AXIS));
		selText.setBackground(CARD_BG);
		selectedNameLabel.setFont(FontManager.getRunescapeBoldFont());
		selectedNameLabel.setForeground(TEXT_PRIMARY);
		selectedPriceLabel.setFont(FontManager.getRunescapeSmallFont());
		selectedPriceLabel.setForeground(TEXT_MUTED);
		selectedSpreadLabel.setFont(FontManager.getRunescapeSmallFont());
		selectedSpreadLabel.setForeground(TEXT_DIM);
		selectedMarginLabel.setFont(FontManager.getRunescapeSmallFont());
		selectedMarginLabel.setForeground(TEXT_DIM);

		selText.add(selectedNameLabel);
		selText.add(Box.createVerticalStrut(2));
		selText.add(selectedPriceLabel);
		selText.add(selectedSpreadLabel);
		selText.add(selectedMarginLabel);

		selectedItemCard.add(selectedIconLabel, BorderLayout.WEST);
		selectedItemCard.add(selText, BorderLayout.CENTER);
		watchTabPanel.add(selectedItemCard);
		watchTabPanel.add(Box.createVerticalStrut(5));

		// Sparkline
		sparklineComponent.setAlignmentX(Component.LEFT_ALIGNMENT);
		sparklineComponent.setVisible(false);
		sparklineComponent.setOnRangeChanged(range -> loadSparklineForSelectedItem());
		watchTabPanel.add(sparklineComponent);
		watchTabPanel.add(Box.createVerticalStrut(5));

		// Existing rules for selected item
		existingItemRulesPanel.setLayout(new BoxLayout(existingItemRulesPanel, BoxLayout.Y_AXIS));
		existingItemRulesPanel.setBackground(ColorScheme.DARK_GRAY_COLOR);
		existingItemRulesPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
		existingItemRulesPanel.setVisible(false);
		watchTabPanel.add(existingItemRulesPanel);
		watchTabPanel.add(Box.createVerticalStrut(6));

		// Condition 2x2 pills
		JLabel condLbl = new JLabel("Trigger Condition");
		condLbl.setFont(FontManager.getRunescapeSmallFont());
		condLbl.setForeground(TEXT_MUTED);
		condLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
		watchTabPanel.add(condLbl);
		watchTabPanel.add(Box.createVerticalStrut(3));

		JPanel condGrid = new JPanel(new GridLayout(2, 2, 4, 4));
		condGrid.setBackground(ColorScheme.DARK_GRAY_COLOR);
		condGrid.setAlignmentX(Component.LEFT_ALIGNMENT);
		condGrid.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));

		sellAboveBtn.addActionListener(e -> onUserConditionSelected(AlertCondition.SELL_ABOVE));
		buyBelowBtn.addActionListener(e -> onUserConditionSelected(AlertCondition.BUY_BELOW));
		moveUpPctBtn.addActionListener(e -> onUserConditionSelected(AlertCondition.MOVE_UP_PCT));
		moveDownPctBtn.addActionListener(e -> onUserConditionSelected(AlertCondition.MOVE_DOWN_PCT));

		condGrid.add(sellAboveBtn);
		condGrid.add(buyBelowBtn);
		condGrid.add(moveUpPctBtn);
		condGrid.add(moveDownPctBtn);
		watchTabPanel.add(condGrid);
		watchTabPanel.add(Box.createVerticalStrut(8));

		// Target field + hints + preset buttons
		targetFieldLabel.setFont(FontManager.getRunescapeSmallFont());
		targetFieldLabel.setForeground(TEXT_MUTED);
		targetFieldLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
		watchTabPanel.add(targetFieldLabel);
		watchTabPanel.add(Box.createVerticalStrut(3));

		targetGpField.setAlignmentX(Component.LEFT_ALIGNMENT);
		targetGpField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
		targetGpField.getDocument().addDocumentListener(simpleDocumentListener(() ->
		{
			if (!programmaticTargetUpdate)
			{
				targetManuallyEdited = true;
			}
			updateParsedTargetHint();
			updateSparklineTargetLine();
		}));
		watchTabPanel.add(targetGpField);
		watchTabPanel.add(Box.createVerticalStrut(3));

		parsedTargetHint.setFont(FontManager.getRunescapeSmallFont());
		parsedTargetHint.setForeground(TEXT_DIM);
		parsedTargetHint.setAlignmentX(Component.LEFT_ALIGNMENT);
		watchTabPanel.add(parsedTargetHint);

		taxHintLabel.setFont(FontManager.getRunescapeSmallFont());
		taxHintLabel.setForeground(TEXT_MUTED);
		taxHintLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
		taxHintLabel.setVisible(false);
		watchTabPanel.add(taxHintLabel);
		watchTabPanel.add(Box.createVerticalStrut(5));

		presetRow.setBackground(ColorScheme.DARK_GRAY_COLOR);
		presetRow.setAlignmentX(Component.LEFT_ALIGNMENT);
		presetRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
		watchTabPanel.add(presetRow);
		watchTabPanel.add(Box.createVerticalStrut(8));

		// Toggles
		onlyBankedToggle.setAlignmentX(Component.LEFT_ALIGNMENT);
		onlyBankedToggle.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
		onlyBankedToggle.setToolTipText("When ON, this alert only triggers if at least 1 of the item is in your bank");
		onlyBankedToggle.addActionListener(e ->
		{
			selectedOnlyWhenBanked = !selectedOnlyWhenBanked;
			updateOnlyBankedToggleStyle();
		});
		watchTabPanel.add(onlyBankedToggle);
		watchTabPanel.add(Box.createVerticalStrut(4));

		oneShotToggle.setAlignmentX(Component.LEFT_ALIGNMENT);
		oneShotToggle.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
		oneShotToggle.setToolTipText("When ON, this alert automatically pauses after sending its first notification");
		oneShotToggle.addActionListener(e ->
		{
			selectedOneShot = !selectedOneShot;
			updateOneShotToggleStyle();
		});
		watchTabPanel.add(oneShotToggle);
		watchTabPanel.add(Box.createVerticalStrut(10));

		// Save CTA
		saveAlertBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
		saveAlertBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
		saveAlertBtn.setFont(FontManager.getRunescapeBoldFont());
		saveAlertBtn.addActionListener(e -> commitAlertFromForm());
		watchTabPanel.add(saveAlertBtn);
		watchTabPanel.add(Box.createVerticalGlue());

		setConditionSelection(AlertCondition.SELL_ABOVE);
		updateOnlyBankedToggleStyle();
		updateOneShotToggleStyle();
	}

	private void rebuildPresetButtons()
	{
		presetRow.removeAll();
		if (selectedCondition.isPercentCondition())
		{
			Color fg = selectedCondition == AlertCondition.MOVE_UP_PCT ? ACCENT_GREEN : ACCENT_BLUE;
			double[] pcts = {3.0, 5.0, 10.0, 20.0};
			for (double p : pcts)
			{
				String lbl = ((int) p) + "%";
				JButton btn = createCompactButton(lbl, BTN_BG, fg);
				btn.addActionListener(e ->
				{
					if (selectedItemId <= 0)
					{
						setStatusMessage("Select an item first", true);
						return;
					}
					setTargetFieldProgrammatically(Integer.toString((int) p));
				});
				presetRow.add(btn);
			}
		}
		else
		{
			presetRow.add(createGpPercentPresetButton("-10%", -0.10, AlertCondition.BUY_BELOW));
			presetRow.add(createGpPercentPresetButton("-5%", -0.05, AlertCondition.BUY_BELOW));
			presetRow.add(createGpPercentPresetButton("+5%", 0.05, AlertCondition.SELL_ABOVE));
			presetRow.add(createGpPercentPresetButton("+10%", 0.10, AlertCondition.SELL_ABOVE));
		}
		presetRow.revalidate();
		presetRow.repaint();
	}

	private JButton createGpPercentPresetButton(String label, double delta, AlertCondition suggestedCondition)
	{
		JButton btn = createCompactButton(label, BTN_BG, delta > 0 ? ACCENT_GREEN : ACCENT_BLUE);
		btn.addActionListener(e ->
		{
			if (selectedItemId <= 0)
			{
				setStatusMessage("Select an item first", true);
				return;
			}
			long basePrice = resolveLivePrice(selectedItemId, suggestedCondition);
			if (basePrice <= 0L)
			{
				setStatusMessage("No live Wiki price yet for " + selectedItemName, true);
				return;
			}
			long target = Math.max(1L, Math.round(basePrice * (1.0 + delta)));
			setConditionSelection(suggestedCondition);
			setTargetFieldProgrammatically(Long.toString(target));
		});
		return btn;
	}

	private void onUserConditionSelected(AlertCondition cond)
	{
		boolean modeChanged = cond.isPercentCondition() != selectedCondition.isPercentCondition();
		setConditionSelection(cond);
		if (editingRuleId == null && selectedItemId > 0 && !targetManuallyEdited)
		{
			if (cond.isPercentCondition())
			{
				if (modeChanged || targetGpField.getText().trim().isEmpty())
				{
					setTargetFieldProgrammatically("5");
				}
			}
			else
			{
				long live = resolveLivePrice(selectedItemId, cond);
				if (live > 0L)
				{
					double mult = cond == AlertCondition.SELL_ABOVE ? 1.05 : 0.95;
					setTargetFieldProgrammatically(Long.toString(Math.max(1L, Math.round(live * mult))));
				}
			}
		}
	}

	private void setTargetFieldProgrammatically(String text)
	{
		programmaticTargetUpdate = true;
		try
		{
			targetGpField.setText(text);
		}
		finally
		{
			programmaticTargetUpdate = false;
		}
		updateParsedTargetHint();
		updateSparklineTargetLine();
	}

	private void switchTab(int tabIndex, boolean persist)
	{
		selectedTab = Math.max(0, Math.min(3, tabIndex));
		if (persist)
		{
			plugin.setSavedSelectedTab(selectedTab);
		}
		styleTabButton(alertsTabBtn, selectedTab == TAB_ALERTS);
		styleTabButton(moversTabBtn, selectedTab == TAB_MOVERS);
		styleTabButton(geOffersTabBtn, selectedTab == TAB_GE_OFFERS);
		styleTabButton(watchTabBtn, selectedTab == TAB_WATCH);

		bodyHost.removeAll();
		if (selectedTab == TAB_ALERTS)
		{
			bodyHost.add(alertsScroll, BorderLayout.CENTER);
			if (alertsDirty)
			{
				alertsDirty = false;
				renderAlertsList(plugin.getLatestReport());
			}
		}
		else if (selectedTab == TAB_MOVERS)
		{
			bodyHost.add(moversTabRoot, BorderLayout.CENTER);
			if (moversDirty)
			{
				moversDirty = false;
				BankMarketReport report = plugin.getLatestReport();
				renderMoversSummary(report);
				renderMoversList(report);
			}
		}
		else if (selectedTab == TAB_GE_OFFERS)
		{
			bodyHost.add(geOffersTabRoot, BorderLayout.CENTER);
			if (geOffersDirty)
			{
				geOffersDirty = false;
				renderGeOffersTab(plugin.getLatestGeReport());
			}
		}
		else
		{
			bodyHost.add(watchScroll, BorderLayout.CENTER);
			updateSelectedItemPreview();
			renderExistingItemRules();
		}
		bodyHost.revalidate();
		bodyHost.repaint();
	}

	public void refreshView()
	{
		if (disposed)
		{
			return;
		}
		BankMarketReport report = plugin.getLatestReport();
		GeOffersReport geReport = plugin.getLatestGeReport();
		updateHeaderSummary(report, geReport);
		updateLastUpdatedLabel();

		alertsDirty = true;
		moversDirty = true;
		geOffersDirty = true;

		if (selectedTab == TAB_ALERTS)
		{
			alertsDirty = false;
			renderAlertsList(report);
		}
		else if (selectedTab == TAB_MOVERS)
		{
			moversDirty = false;
			renderMoversSummary(report);
			renderMoversList(report);
		}
		else if (selectedTab == TAB_GE_OFFERS)
		{
			geOffersDirty = false;
			renderGeOffersTab(geReport);
		}
		else if (selectedTab == TAB_WATCH && selectedItemId > 0)
		{
			updateSelectedItemPreview();
			renderExistingItemRules();
		}
	}

	public void setStatusMessage(String text, boolean isWarning)
	{
		if (disposed)
		{
			return;
		}
		statusBar.setText(text);
		statusBar.setForeground(isWarning ? ACCENT_AMBER : TEXT_MUTED);
	}

	private void updateHeaderSummary(BankMarketReport report, GeOffersReport geReport)
	{
		int alertCount = report.getAlertEvaluations().size();
		int triggered = report.getActiveTriggeredAlerts();
		if (triggered > 0)
		{
			alertsTabBtn.setText("Alerts (" + triggered + "!)");
		}
		else if (alertCount > 0)
		{
			alertsTabBtn.setText("Alerts (" + alertCount + ")");
		}
		else
		{
			alertsTabBtn.setText("Alerts");
		}

		int geUndercut = geReport.getUndercutCount();
		int geTotal = geReport.getEvaluations().size();
		if (geUndercut > 0)
		{
			geOffersTabBtn.setText("GE Offers (" + geUndercut + "!)");
		}
		else if (geTotal > 0)
		{
			geOffersTabBtn.setText("GE Offers (" + geTotal + ")");
		}
		else
		{
			geOffersTabBtn.setText("GE Offers");
		}

		if (!report.isBankLoaded())
		{
			headerDeltaPill.setText("Open Bank");
			headerDeltaPill.setForeground(TEXT_MUTED);
			headerDeltaPill.setToolTipText("Open your bank once in-game to scan tradeable items");
		}
		else if (!report.isPricesLoaded())
		{
			headerDeltaPill.setText("Loading...");
			headerDeltaPill.setForeground(TEXT_MUTED);
			headerDeltaPill.setToolTipText(null);
		}
		else
		{
			long delta = report.getTotalBank24hDeltaGp();
			double pct = report.getTotalBank24hDeltaPercent();
			headerDeltaPill.setText(GpFormat.formatSignedGp(delta) + " (" + GpFormat.formatSignedPercent(pct) + ")");
			headerDeltaPill.setForeground(delta > 0L ? ACCENT_GREEN : (delta < 0L ? ACCENT_CORAL : TEXT_MUTED));
			StringBuilder tip = new StringBuilder();
			tip.append("Bank GE Value: ").append(GpFormat.formatGp(report.getTotalBankGeValue())).append(" gp");
			if (report.getStaleOrLowVolDeltaCount() > 0)
			{
				tip.append(" | Includes ").append(report.getStaleOrLowVolDeltaCount())
					.append(" stale/low-vol item(s) contributing ")
					.append(GpFormat.formatSignedGp(report.getStaleOrLowVolDeltaGp()));
			}
			headerDeltaPill.setToolTipText(tip.toString());
		}
	}

	private void updateLastUpdatedLabel()
	{
		if (disposed)
		{
			return;
		}
		if (plugin.isFetchingPrices())
		{
			lastUpdatedLabel.setText("Wiki: refreshing...");
			lastUpdatedLabel.setForeground(ACCENT_BLUE);
			return;
		}
		String err = plugin.getLastErrorMessage();
		long updated = plugin.getLastPriceUpdateEpochMs();
		if (updated <= 0L)
		{
			lastUpdatedLabel.setText(err != null ? err : "Wiki: waiting...");
			lastUpdatedLabel.setForeground(err != null ? ACCENT_AMBER : TEXT_DIM);
			return;
		}
		long ageSec = Math.max(0L, (System.currentTimeMillis() - updated) / 1000L);
		String ageText = ageSec < 60L ? "just now" : (ageSec / 60L) + "m ago";
		if (err != null)
		{
			lastUpdatedLabel.setText("Wiki: " + ageText + " (stale)");
			lastUpdatedLabel.setForeground(ACCENT_AMBER);
		}
		else
		{
			lastUpdatedLabel.setText("Wiki: " + ageText);
			lastUpdatedLabel.setForeground(TEXT_DIM);
		}
	}

	private void renderAlertsList(BankMarketReport report)
	{
		int scrollPos = alertsScroll.getVerticalScrollBar().getValue();
		alertsListPanel.removeAll();
		alertsListPanel.setLayout(new BoxLayout(alertsListPanel, BoxLayout.Y_AXIS));
		alertsListPanel.setBackground(ColorScheme.DARK_GRAY_COLOR);

		List<AlertEvaluation> evals = report.getAlertEvaluations();
		if (evals.isEmpty())
		{
			confirmClearArmed = false;
			JPanel emptyCard = buildEmptyStateCard(
				"No Price Alerts Yet",
				"Watch any tradeable OSRS item for Sell Above, Buy Below, or 24h % Move targets, right-click an item in your bank, or click + Alert on a bank mover.",
				"+ Add First Alert",
				() -> switchTab(TAB_WATCH, true)
			);
			alertsListPanel.add(emptyCard);
		}
		else
		{
			int unsnoozedTriggered = 0;
			for (AlertEvaluation ev : evals)
			{
				if (ev.isTriggered() && !ev.isInCooldown())
				{
					unsnoozedTriggered++;
				}
			}

			String alertFilter = plugin.getActiveAlertFilter();
			JPanel filterBar = new JPanel(new BorderLayout(4, 0));
			filterBar.setBackground(ColorScheme.DARK_GRAY_COLOR);
			filterBar.setAlignmentX(Component.LEFT_ALIGNMENT);
			filterBar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));

			JPanel filterPills = new JPanel(new GridLayout(1, 2, 4, 0));
			filterPills.setBackground(ColorScheme.DARK_GRAY_COLOR);

			JButton allBtn = createCompactButton("All (" + evals.size() + ")", BTN_BG, TEXT_MUTED);
			styleFilterButton(allBtn, "ALL".equals(alertFilter), TEXT_PRIMARY);
			allBtn.addActionListener(e -> plugin.setActiveAlertFilter("ALL"));

			JButton trigBtn = createCompactButton("Hit (" + report.getActiveTriggeredAlerts() + ")", BTN_BG, TEXT_MUTED);
			styleFilterButton(trigBtn, "TRIGGERED".equals(alertFilter), ACCENT_GREEN);
			trigBtn.addActionListener(e -> plugin.setActiveAlertFilter("TRIGGERED"));

			filterPills.add(allBtn);
			filterPills.add(trigBtn);

			JButton clearBtn = createCompactButton(
				confirmClearArmed ? "Confirm?" : "Clear",
				confirmClearArmed ? new Color(120, 42, 42) : BTN_BG,
				confirmClearArmed ? TEXT_PRIMARY : ACCENT_CORAL
			);
			clearBtn.setToolTipText(confirmClearArmed ? "Click again to remove all alerts" : "Remove all configured price alerts");
			clearBtn.addActionListener(e ->
			{
				if (!confirmClearArmed)
				{
					confirmClearArmed = true;
					confirmClearResetTimer.restart();
					renderAlertsList(plugin.getLatestReport());
					setStatusMessage("Click Confirm? again to clear all alerts", true);
				}
				else
				{
					confirmClearArmed = false;
					confirmClearResetTimer.stop();
					int removed = plugin.clearAllAlerts();
					setStatusMessage("Cleared " + removed + " alert" + (removed == 1 ? "" : "s"), false);
				}
			});

			filterBar.add(filterPills, BorderLayout.CENTER);
			filterBar.add(clearBtn, BorderLayout.EAST);
			alertsListPanel.add(filterBar);
			alertsListPanel.add(Box.createVerticalStrut(6));

			if (report.getActiveTriggeredAlerts() > 0)
			{
				JPanel banner = new JPanel(new BorderLayout(6, 0));
				banner.setBackground(new Color(44, 58, 48));
				banner.setBorder(BorderFactory.createCompoundBorder(
					BorderFactory.createLineBorder(ACCENT_GREEN),
					new EmptyBorder(5, 8, 5, 8)
				));
				banner.setAlignmentX(Component.LEFT_ALIGNMENT);
				banner.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));

				String bannerTxt = report.getActiveTriggeredAlerts() == 1
					? "1 target hit"
					: report.getActiveTriggeredAlerts() + " targets hit";
				JLabel lbl = new JLabel(bannerTxt);
				lbl.setFont(FontManager.getRunescapeBoldFont());
				lbl.setForeground(ACCENT_GREEN);
				banner.add(lbl, BorderLayout.WEST);

				if (unsnoozedTriggered > 0)
				{
					JButton snoozeAll = createCompactButton("Snooze All", BTN_BG, TEXT_PRIMARY);
					snoozeAll.addActionListener(e ->
					{
						int n = plugin.snoozeAllTriggered();
						setStatusMessage("Snoozed " + n + " alert" + (n == 1 ? "" : "s"), false);
					});
					banner.add(snoozeAll, BorderLayout.EAST);
				}

				alertsListPanel.add(banner);
				alertsListPanel.add(Box.createVerticalStrut(6));
			}

			int rendered = 0;
			for (AlertEvaluation eval : evals)
			{
				if ("TRIGGERED".equals(alertFilter) && !eval.isTriggered())
				{
					continue;
				}
				alertsListPanel.add(buildAlertCard(eval));
				alertsListPanel.add(Box.createVerticalStrut(6));
				rendered++;
			}

			if (rendered == 0 && "TRIGGERED".equals(alertFilter))
			{
				alertsListPanel.add(buildEmptyStateCard(
					"No Triggered Alerts",
					"None of your " + evals.size() + " watchlist rules have hit their target yet.",
					"Show All Alerts",
					() -> plugin.setActiveAlertFilter("ALL")
				));
			}
		}

		alertsListPanel.add(Box.createVerticalGlue());
		alertsListPanel.revalidate();
		alertsListPanel.repaint();
		SwingUtilities.invokeLater(() -> alertsScroll.getVerticalScrollBar().setValue(scrollPos));
	}

	private JPanel buildAlertCard(AlertEvaluation eval)
	{
		PriceAlertRule rule = eval.getRule();
		AlertCondition cond = rule.getCondition();
		boolean isPositiveAccent = cond == AlertCondition.SELL_ABOVE || cond == AlertCondition.MOVE_UP_PCT;
		Color accent = isPositiveAccent ? ACCENT_GREEN : ACCENT_BLUE;
		Color border = eval.isTriggered() ? accent : CARD_BORDER;

		JPanel card = new JPanel(new BorderLayout(0, 5));
		card.setBackground(CARD_BG);
		card.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(border),
			new EmptyBorder(6, 7, 6, 7)
		));
		card.setAlignmentX(Component.LEFT_ALIGNMENT);

		JPanel top = new JPanel(new BorderLayout(7, 0));
		top.setBackground(CARD_BG);

		JLabel iconLbl = createItemIconLabel(rule.getItemId(), 26, 24);
		top.add(iconLbl, BorderLayout.WEST);

		JPanel info = new JPanel();
		info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
		info.setBackground(CARD_BG);

		JPanel nameRow = new JPanel(new BorderLayout(4, 0));
		nameRow.setBackground(CARD_BG);
		nameRow.setAlignmentX(Component.LEFT_ALIGNMENT);

		JLabel nameLbl = new JLabel(rule.getItemName());
		nameLbl.setFont(FontManager.getRunescapeBoldFont());
		nameLbl.setForeground(rule.isEnabled() ? TEXT_PRIMARY : TEXT_DIM);
		nameLbl.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		nameLbl.setToolTipText("Click to copy item name for bank search");
		nameLbl.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				copyToClipboard(rule.getItemName());
			}
		});

		JLabel statePill = new JLabel();
		statePill.setFont(FontManager.getRunescapeSmallFont());
		statePill.setOpaque(true);
		statePill.setBorder(new EmptyBorder(1, 5, 1, 5));
		if (!rule.isEnabled())
		{
			statePill.setText("PAUSED");
			statePill.setBackground(BTN_BG);
			statePill.setForeground(TEXT_DIM);
		}
		else if (eval.isTriggered())
		{
			String pillText;
			if (cond == AlertCondition.SELL_ABOVE)
			{
				pillText = "SELL";
			}
			else if (cond == AlertCondition.BUY_BELOW)
			{
				pillText = "BUY";
			}
			else
			{
				pillText = GpFormat.formatShortBadgePercent(eval.getCurrentChangePercent());
			}
			statePill.setText(pillText);
			statePill.setBackground(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 45));
			statePill.setForeground(accent);
		}
		else if (cond.isPercentCondition())
		{
			if (eval.isValid24h() && !eval.isStaleQuoteBlocked())
			{
				statePill.setText(GpFormat.formatSignedPercent(eval.getCurrentChangePercent()));
				statePill.setBackground(SURFACE_BG);
				statePill.setForeground(TEXT_MUTED);
			}
			else
			{
				statePill.setText("--");
				statePill.setBackground(SURFACE_BG);
				statePill.setForeground(TEXT_DIM);
			}
		}
		else if (eval.getCurrentPrice() > 0L)
		{
			statePill.setText(GpFormat.formatSignedPercent(eval.getDistancePercent()));
			statePill.setBackground(SURFACE_BG);
			statePill.setForeground(TEXT_MUTED);
		}
		else
		{
			statePill.setText("--");
			statePill.setBackground(SURFACE_BG);
			statePill.setForeground(TEXT_DIM);
		}

		nameRow.add(nameLbl, BorderLayout.CENTER);
		nameRow.add(statePill, BorderLayout.EAST);

		JLabel priceLbl = new JLabel();
		priceLbl.setFont(FontManager.getRunescapeSmallFont());
		priceLbl.setForeground(TEXT_MUTED);
		priceLbl.setAlignmentX(Component.LEFT_ALIGNMENT);

		if (cond.isPercentCondition())
		{
			boolean isUp = cond == AlertCondition.MOVE_UP_PCT;
			String op = isUp ? ">=" : "<=";
			double signedTarget = isUp ? rule.getTargetPercent() : -rule.getTargetPercent();
			String nowPct = eval.isValid24h() ? GpFormat.formatSignedPercent(eval.getCurrentChangePercent()) : "--";
			priceLbl.setText("24h " + nowPct + "  " + op + " " + GpFormat.formatSignedPercent(signedTarget));
			if (eval.getCurrentPrice() > 0L)
			{
				priceLbl.setToolTipText("Wiki Mid: " + GpFormat.formatGp(eval.getCurrentPrice()) + " gp");
			}
		}
		else
		{
			String op = cond == AlertCondition.SELL_ABOVE ? ">=" : "<=";
			String nowStr = eval.getCurrentPrice() > 0L ? GpFormat.formatGp(eval.getCurrentPrice()) : "--";
			priceLbl.setText("Now " + nowStr + "  " + op + " " + GpFormat.formatGp(rule.getTargetPrice()));
			if (eval.getLatestHigh() > 0L || eval.getLatestLow() > 0L)
			{
				String basisTxt = eval.getPriceBasis() != null ? eval.getPriceBasis().getDisplayName() : "Wiki Mid";
				priceLbl.setToolTipText("Basis: " + basisTxt
					+ " | Buy: " + GpFormat.formatGp(eval.getLatestHigh())
					+ " | Sell: " + GpFormat.formatGp(eval.getLatestLow()));
			}
		}

		StringBuilder meta = new StringBuilder();
		if (eval.getBankQuantity() > 0)
		{
			meta.append("Banked: ").append(String.format(Locale.US, "%,d", eval.getBankQuantity()));
		}
		else if (eval.isPlaceholderInBank())
		{
			meta.append("Placeholder (0)");
		}
		else
		{
			meta.append("Not banked");
		}
		if (cond == AlertCondition.SELL_ABOVE)
		{
			long netUnit = GeTaxCalculator.netSellPerItem(rule.getItemId(), rule.getTargetPrice());
			meta.append("  |  Net ").append(GpFormat.formatGp(netUnit));
		}
		if (rule.isOnlyWhenBanked())
		{
			meta.append("  |  Bank only");
		}
		if (rule.isOneShot())
		{
			meta.append("  |  1-shot");
		}
		if (eval.isStaleQuoteBlocked())
		{
			meta.append("  |  Stale quote");
		}
		if (eval.isInCooldown())
		{
			meta.append("  |  Snoozed");
		}
		JLabel metaLbl = new JLabel(meta.toString());
		metaLbl.setFont(FontManager.getRunescapeSmallFont());
		boolean warn = (rule.isOnlyWhenBanked() && eval.getBankQuantity() <= 0) || eval.isStaleQuoteBlocked();
		metaLbl.setForeground(warn ? ACCENT_AMBER : (eval.isPlaceholderInBank() ? TEXT_MUTED : TEXT_DIM));
		metaLbl.setAlignmentX(Component.LEFT_ALIGNMENT);

		info.add(nameRow);
		info.add(Box.createVerticalStrut(2));
		info.add(priceLbl);
		info.add(metaLbl);
		top.add(info, BorderLayout.CENTER);

		JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
		actions.setBackground(CARD_BG);

		if (eval.isTriggered() && !eval.isInCooldown())
		{
			JButton snoozeBtn = createCompactButton("Snooze", BTN_BG, ACCENT_AMBER);
			snoozeBtn.setToolTipText("Silence chat and desktop notifications for the cooldown window");
			snoozeBtn.addActionListener(e ->
			{
				plugin.snoozeAlert(rule.getId());
				setStatusMessage("Snoozed " + rule.getItemName(), false);
			});
			actions.add(snoozeBtn);
		}

		JButton toggleBtn = createCompactButton(rule.isEnabled() ? "Pause" : "Resume", BTN_BG, rule.isEnabled() ? TEXT_MUTED : ACCENT_GREEN);
		toggleBtn.addActionListener(e ->
		{
			boolean nowEnabled = plugin.toggleAlertEnabled(rule.getId());
			setStatusMessage((nowEnabled ? "Resumed " : "Paused ") + rule.getItemName(), false);
		});

		JButton editBtn = createCompactButton("Edit", BTN_BG, TEXT_PRIMARY);
		editBtn.addActionListener(e -> openWatchForEdit(rule));

		JButton delBtn = createCompactButton("Del", BTN_BG, ACCENT_CORAL);
		delBtn.addActionListener(e ->
		{
			plugin.deleteAlert(rule.getId());
			setStatusMessage("Removed alert for " + rule.getItemName(), false);
		});

		actions.add(toggleBtn);
		actions.add(editBtn);
		actions.add(delBtn);

		card.add(top, BorderLayout.CENTER);
		card.add(actions, BorderLayout.SOUTH);
		card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height + 8));
		return card;
	}

	private void renderMoversSummary(BankMarketReport report)
	{
		updatingSortCombo = true;
		sortCombo.setSelectedItem(plugin.getActiveSortMode());
		updatingSortCombo = false;

		String activeFilter = plugin.getActiveMoverFilter();
		styleFilterButton(filterAllBtn, "ALL".equals(activeFilter), TEXT_PRIMARY);
		styleFilterButton(filterGainersBtn, "GAINERS".equals(activeFilter), ACCENT_GREEN);
		styleFilterButton(filterLosersBtn, "LOSERS".equals(activeFilter), ACCENT_CORAL);

		if (!report.isBankLoaded())
		{
			bankTotalValueLabel.setText("--");
			bankDeltaLabel.setText("Open bank to scan");
			bankDeltaLabel.setForeground(TEXT_DIM);
			bankDeltaLabel.setToolTipText(null);
			moverCountsLabel.setText("0 up / 0 down");
			moverCountsLabel.setToolTipText(null);
		}
		else if (!report.isPricesLoaded())
		{
			bankTotalValueLabel.setText("Loading...");
			bankDeltaLabel.setText("--");
			bankDeltaLabel.setForeground(TEXT_DIM);
			bankDeltaLabel.setToolTipText(null);
			moverCountsLabel.setText(report.getBankedUniqueCount() + " items cached");
			moverCountsLabel.setToolTipText(null);
		}
		else
		{
			bankTotalValueLabel.setText(GpFormat.formatGp(report.getTotalBankGeValue()) + " gp");
			long delta = report.getTotalBank24hDeltaGp();
			double pct = report.getTotalBank24hDeltaPercent();
			String deltaTxt = GpFormat.formatSignedGp(delta) + " (" + GpFormat.formatSignedPercent(pct) + ")";
			if (report.getStaleOrLowVolDeltaCount() > 0)
			{
				deltaTxt += " *";
				bankDeltaLabel.setToolTipText("Includes " + report.getStaleOrLowVolDeltaCount()
					+ " stale or low-volume stack(s) contributing "
					+ GpFormat.formatSignedGp(report.getStaleOrLowVolDeltaGp())
					+ " (hidden from Movers list)");
			}
			else
			{
				bankDeltaLabel.setToolTipText(null);
			}
			bankDeltaLabel.setText(deltaTxt);
			bankDeltaLabel.setForeground(delta > 0L ? ACCENT_GREEN : (delta < 0L ? ACCENT_CORAL : TEXT_MUTED));

			String moverSummary = report.getQualifyingGainers() + " up / " + report.getQualifyingLosers() + " down";
			if (report.getStaleSkippedCount() > 0)
			{
				moverCountsLabel.setToolTipText(report.getStaleSkippedCount()
					+ " stale-quote item(s) excluded (older than " + plugin.getConfig().maxQuoteAgeHours() + "h)");
			}
			else
			{
				moverCountsLabel.setToolTipText(null);
			}
			moverCountsLabel.setText(moverSummary);
		}

		AccountMode mode = plugin.getAccountMode();
		if (mode != null && mode.isIronman())
		{
			ironmanNoticeLabel.setText(mode.getDisplayName() + ": GE reference + High Alch");
			ironmanNoticeLabel.setVisible(true);
		}
		else
		{
			ironmanNoticeLabel.setVisible(false);
		}
	}

	private void renderMoversList(BankMarketReport report)
	{
		int scrollPos = moversScroll.getVerticalScrollBar().getValue();
		moversListPanel.removeAll();
		moversListPanel.setLayout(new BoxLayout(moversListPanel, BoxLayout.Y_AXIS));
		moversListPanel.setBackground(ColorScheme.DARK_GRAY_COLOR);

		if (!report.isBankLoaded())
		{
			moversListPanel.add(buildEmptyStateCard(
				"Bank Snapshot Needed",
				"Open your bank once in-game to scan your tradeable items. Your bank snapshot is cached per account so movers stay visible after relogging.",
				null,
				null
			));
		}
		else if (!report.isPricesLoaded())
		{
			moversListPanel.add(buildEmptyStateCard(
				"Loading Wiki Prices",
				"Fetching live OSRS Wiki Grand Exchange prices and 24-hour averages...",
				"Refresh Now",
				() -> setStatusMessage(plugin.requestManualRefresh(), false)
			));
		}
		else
		{
			String filter = plugin.getActiveMoverFilter();
			String query = moverSearchField.getText().trim().toLowerCase(Locale.ROOT);
			boolean isIronman = plugin.getAccountMode().isIronman();

			int matched = 0;
			int shown = 0;
			for (BankMoverItem item : report.getMovers())
			{
				if ("GAINERS".equals(filter) && item.getChangePercent() <= 0.0)
				{
					continue;
				}
				if ("LOSERS".equals(filter) && item.getChangePercent() >= 0.0)
				{
					continue;
				}
				if (!query.isEmpty() && !item.getName().toLowerCase(Locale.ROOT).contains(query))
				{
					continue;
				}
				matched++;
				if (shown < MAX_VISIBLE_MOVERS)
				{
					moversListPanel.add(buildMoverCard(item, isIronman));
					moversListPanel.add(Box.createVerticalStrut(5));
					shown++;
				}
			}

			if (matched == 0)
			{
				BankGePriceAlertsConfig cfg = plugin.getConfig();
				moversListPanel.add(buildEmptyStateCard(
					"No Matching Bank Items",
					"No banked stacks match your current search/filter (min stack "
						+ GpFormat.formatGp(cfg.minStackValueGp()) + " gp, min 24h vol "
						+ cfg.minDailyVolume() + "). Adjust thresholds in plugin settings.",
					null,
					null
				));
			}
			else if (matched > shown)
			{
				JLabel moreLbl = new JLabel("Showing top " + shown + " of " + matched + " items - narrow with search");
				moreLbl.setFont(FontManager.getRunescapeSmallFont());
				moreLbl.setForeground(TEXT_DIM);
				moreLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
				moreLbl.setBorder(new EmptyBorder(4, 2, 4, 2));
				moversListPanel.add(moreLbl);
			}
		}

		moversListPanel.add(Box.createVerticalGlue());
		moversListPanel.revalidate();
		moversListPanel.repaint();
		SwingUtilities.invokeLater(() -> moversScroll.getVerticalScrollBar().setValue(scrollPos));
	}

	private JPanel buildMoverCard(BankMoverItem item, boolean isIronman)
	{
		double pct = item.getChangePercent();
		Color moveColor = pct > 0.0 ? ACCENT_GREEN : (pct < 0.0 ? ACCENT_CORAL : TEXT_MUTED);
		boolean qualifiesHighlight = Math.abs(pct) >= plugin.getConfig().minMoverPercent();

		JPanel card = new JPanel(new BorderLayout(7, 3));
		card.setBackground(CARD_BG);
		card.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(qualifiesHighlight ? new Color(moveColor.getRed(), moveColor.getGreen(), moveColor.getBlue(), 120) : CARD_BORDER),
			new EmptyBorder(6, 7, 6, 7)
		));
		card.setAlignmentX(Component.LEFT_ALIGNMENT);

		JLabel iconLbl = createItemIconLabel(item.getItemId(), 26, 24);
		card.add(iconLbl, BorderLayout.WEST);

		JPanel content = new JPanel();
		content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
		content.setBackground(CARD_BG);

		JPanel topRow = new JPanel(new BorderLayout(4, 0));
		topRow.setBackground(CARD_BG);
		topRow.setAlignmentX(Component.LEFT_ALIGNMENT);

		JLabel nameLbl = new JLabel(item.getName());
		nameLbl.setFont(FontManager.getRunescapeBoldFont());
		nameLbl.setForeground(TEXT_PRIMARY);
		nameLbl.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		nameLbl.setToolTipText("Click to copy item name for bank search");
		nameLbl.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				copyToClipboard(item.getName());
			}
		});

		JLabel pctLbl = new JLabel(GpFormat.formatSignedPercent(pct));
		pctLbl.setFont(FontManager.getRunescapeBoldFont());
		pctLbl.setForeground(moveColor);

		topRow.add(nameLbl, BorderLayout.CENTER);
		topRow.add(pctLbl, BorderLayout.EAST);

		JPanel midRow = new JPanel(new BorderLayout(4, 0));
		midRow.setBackground(CARD_BG);
		midRow.setAlignmentX(Component.LEFT_ALIGNMENT);

		String priceText = "x" + String.format(Locale.US, "%,d", item.getBankQuantity())
			+ " @ " + GpFormat.formatGp(item.getLatestPrice());
		if (isIronman && item.getHighAlchPrice() > 0)
		{
			priceText += " (HA " + GpFormat.formatGp(item.getHighAlchPrice()) + ")";
		}
		JLabel unitLbl = new JLabel(priceText);
		unitLbl.setFont(FontManager.getRunescapeSmallFont());
		unitLbl.setForeground(TEXT_MUTED);
		unitLbl.setToolTipText("24h avg: " + GpFormat.formatGp(item.getAvg24hPrice())
			+ " gp | Buy: " + GpFormat.formatGp(item.getLatestHigh())
			+ " gp | Sell: " + GpFormat.formatGp(item.getLatestLow()) + " gp");

		JLabel stackDeltaLbl = new JLabel(GpFormat.formatSignedGp(item.getTotalStackChangeGp()));
		stackDeltaLbl.setFont(FontManager.getRunescapeSmallFont());
		stackDeltaLbl.setForeground(moveColor);

		midRow.add(unitLbl, BorderLayout.CENTER);
		midRow.add(stackDeltaLbl, BorderLayout.EAST);

		JPanel bottomRow = new JPanel(new BorderLayout(4, 0));
		bottomRow.setBackground(CARD_BG);
		bottomRow.setAlignmentX(Component.LEFT_ALIGNMENT);

		JLabel stackLbl = new JLabel("Stack " + GpFormat.formatGp(item.getTotalStackValue())
			+ "  |  Vol " + GpFormat.formatGp(item.getVolume24h()));
		stackLbl.setFont(FontManager.getRunescapeSmallFont());
		stackLbl.setForeground(TEXT_DIM);

		JButton addAlertBtn = createCompactButton("+ Alert", BTN_BG, ACCENT_BLUE);
		addAlertBtn.setToolTipText("Create a custom Buy/Sell price alert for " + item.getName());
		addAlertBtn.addActionListener(e -> openWatchForNewItem(item.getItemId(), item.getName(), item.getLatestPrice()));

		bottomRow.add(stackLbl, BorderLayout.CENTER);
		bottomRow.add(addAlertBtn, BorderLayout.EAST);

		content.add(topRow);
		content.add(Box.createVerticalStrut(1));
		content.add(midRow);
		content.add(Box.createVerticalStrut(2));
		content.add(bottomRow);

		card.add(content, BorderLayout.CENTER);
		card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height + 6));
		return card;
	}

	private void renderGeOffersTab(GeOffersReport geReport)
	{
		geActiveCountLabel.setText(Integer.toString(geReport.getActiveCount()));
		geFlaggedCountLabel.setText(Integer.toString(geReport.getUndercutCount()));
		geFlaggedCountLabel.setForeground(geReport.getUndercutCount() > 0 ? ACCENT_AMBER : TEXT_MUTED);
		geCompletedCountLabel.setText(Integer.toString(geReport.getCompletedCount()));
		geCompletedCountLabel.setForeground(geReport.getCompletedCount() > 0 ? ACCENT_GREEN : TEXT_MUTED);

		AccountMode mode = plugin.getAccountMode();
		if (mode != null && mode.isIronman())
		{
			geIronmanNoticeLabel.setText(mode.getDisplayName() + ": Bonds only on GE");
			geIronmanNoticeLabel.setVisible(true);
		}
		else
		{
			geIronmanNoticeLabel.setVisible(false);
		}

		int scrollPos = geOffersScroll.getVerticalScrollBar().getValue();
		geOffersListPanel.removeAll();
		geOffersListPanel.setLayout(new BoxLayout(geOffersListPanel, BoxLayout.Y_AXIS));
		geOffersListPanel.setBackground(ColorScheme.DARK_GRAY_COLOR);

		List<GeOfferEvaluation> evals = geReport.getEvaluations();
		if (evals.isEmpty())
		{
			geOffersListPanel.add(buildEmptyStateCard(
				"No Active GE Offers",
				"Your live Grand Exchange buy and sell offers will appear here once loaded in-game, compared against Wiki instant buy/sell prices with 2% tax calculations.",
				null,
				null
			));
		}
		else
		{
			for (GeOfferEvaluation eval : evals)
			{
				geOffersListPanel.add(buildGeOfferCard(eval));
				geOffersListPanel.add(Box.createVerticalStrut(6));
			}
		}

		geOffersListPanel.add(Box.createVerticalGlue());
		geOffersListPanel.revalidate();
		geOffersListPanel.repaint();
		SwingUtilities.invokeLater(() -> geOffersScroll.getVerticalScrollBar().setValue(scrollPos));
	}

	private JPanel buildGeOfferCard(GeOfferEvaluation eval)
	{
		GeOfferSnapshot offer = eval.getOffer();
		OfferStatus status = eval.getStatus();
		boolean isSell = offer.getSide() == OfferSide.SELL;

		Color statusColor;
		String statusLabel;
		switch (status)
		{
			case UNDERCUT:
				statusColor = ACCENT_CORAL;
				statusLabel = "UNDERCUT";
				break;
			case OUTBID:
				statusColor = ACCENT_AMBER;
				statusLabel = "OUTBID";
				break;
			case COMPLETED:
				statusColor = ACCENT_GREEN;
				statusLabel = "DONE";
				break;
			case COMPETITIVE:
				statusColor = ACCENT_GREEN;
				statusLabel = "OK";
				break;
			case NO_PRICE:
			default:
				statusColor = TEXT_DIM;
				statusLabel = "--";
				break;
		}

		Color border = eval.isFlagged() ? statusColor : CARD_BORDER;

		JPanel card = new JPanel(new BorderLayout(0, 4));
		card.setBackground(CARD_BG);
		card.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(border),
			new EmptyBorder(6, 7, 6, 7)
		));
		card.setAlignmentX(Component.LEFT_ALIGNMENT);

		JPanel top = new JPanel(new BorderLayout(7, 0));
		top.setBackground(CARD_BG);
		top.add(createItemIconLabel(offer.getItemId(), 26, 24), BorderLayout.WEST);

		JPanel info = new JPanel();
		info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
		info.setBackground(CARD_BG);

		JPanel nameRow = new JPanel(new BorderLayout(4, 0));
		nameRow.setBackground(CARD_BG);
		nameRow.setAlignmentX(Component.LEFT_ALIGNMENT);

		JLabel nameLbl = new JLabel(offer.getItemName());
		nameLbl.setFont(FontManager.getRunescapeBoldFont());
		nameLbl.setForeground(TEXT_PRIMARY);
		nameLbl.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		nameLbl.setToolTipText("Click to copy item name");
		nameLbl.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				copyToClipboard(offer.getItemName());
			}
		});

		JLabel statePill = new JLabel(statusLabel);
		statePill.setFont(FontManager.getRunescapeSmallFont());
		statePill.setOpaque(true);
		statePill.setBorder(new EmptyBorder(1, 5, 1, 5));
		statePill.setBackground(new Color(statusColor.getRed(), statusColor.getGreen(), statusColor.getBlue(), 40));
		statePill.setForeground(statusColor);

		nameRow.add(nameLbl, BorderLayout.CENTER);
		nameRow.add(statePill, BorderLayout.EAST);

		String sideTxt = isSell ? "SELL" : "BUY";
		JLabel offerLine = new JLabel(sideTxt + " @ " + GpFormat.formatGp(offer.getOfferPrice())
			+ "  |  " + offer.getQuantitySold() + "/" + offer.getTotalQuantity());
		offerLine.setFont(FontManager.getRunescapeSmallFont());
		offerLine.setForeground(TEXT_MUTED);
		offerLine.setAlignmentX(Component.LEFT_ALIGNMENT);

		String wikiLineTxt;
		if (status == OfferStatus.UNDERCUT)
		{
			wikiLineTxt = "Wiki Buy " + GpFormat.formatGp(eval.getWikiHigh())
				+ " (+" + GpFormat.formatGp(eval.getGapGp()) + " above)";
		}
		else if (status == OfferStatus.OUTBID)
		{
			wikiLineTxt = "Wiki Sell " + GpFormat.formatGp(eval.getWikiLow())
				+ " (-" + GpFormat.formatGp(eval.getGapGp()) + " below)";
		}
		else if (status == OfferStatus.COMPLETED)
		{
			wikiLineTxt = "Ready to collect in Grand Exchange";
		}
		else if (status == OfferStatus.COMPETITIVE)
		{
			long ref = isSell ? eval.getWikiHigh() : eval.getWikiLow();
			String refLbl = isSell ? "Wiki Buy " : "Wiki Sell ";
			wikiLineTxt = refLbl + GpFormat.formatGp(ref) + " (competitive)";
		}
		else
		{
			wikiLineTxt = "Waiting for Wiki price quote";
		}
		JLabel wikiLbl = new JLabel(wikiLineTxt);
		wikiLbl.setFont(FontManager.getRunescapeSmallFont());
		wikiLbl.setForeground(eval.isFlagged() ? statusColor : TEXT_DIM);
		wikiLbl.setAlignmentX(Component.LEFT_ALIGNMENT);

		info.add(nameRow);
		info.add(Box.createVerticalStrut(2));
		info.add(offerLine);
		info.add(wikiLbl);

		if (isSell)
		{
			StringBuilder taxTxt = new StringBuilder("Net ");
			taxTxt.append(GpFormat.formatGp(eval.getNetSellPerItem())).append("/ea");
			if (offer.getRemainingQuantity() > 0)
			{
				taxTxt.append("  |  Rem ").append(GpFormat.formatGp(eval.getNetRemainingProceeds()));
			}
			JLabel taxLbl = new JLabel(taxTxt.toString());
			taxLbl.setFont(FontManager.getRunescapeSmallFont());
			taxLbl.setForeground(TEXT_DIM);
			taxLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
			info.add(taxLbl);
		}

		top.add(info, BorderLayout.CENTER);

		JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
		bottom.setBackground(CARD_BG);
		JButton alertBtn = createCompactButton("+ Alert", BTN_BG, ACCENT_BLUE);
		alertBtn.addActionListener(e -> openWatchForNewItem(offer.getItemId(), offer.getItemName(), offer.getOfferPrice()));
		bottom.add(alertBtn);

		card.add(top, BorderLayout.CENTER);
		card.add(bottom, BorderLayout.SOUTH);
		card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height + 8));
		return card;
	}

	private void runItemSearch()
	{
		if (disposed)
		{
			return;
		}
		String query = itemSearchField.getText().trim();
		searchResultsPanel.removeAll();
		if (query.length() < 2)
		{
			searchResultsPanel.revalidate();
			searchResultsPanel.repaint();
			return;
		}

		List<SearchResultItem> results = plugin.searchTradeableItems(query);
		if (results.isEmpty())
		{
			JLabel none = new JLabel("No tradeable GE items match \"" + query + "\"");
			none.setFont(FontManager.getRunescapeSmallFont());
			none.setForeground(TEXT_DIM);
			none.setBorder(new EmptyBorder(4, 2, 4, 2));
			none.setAlignmentX(Component.LEFT_ALIGNMENT);
			searchResultsPanel.add(none);
		}
		else
		{
			int limit = Math.min(results.size(), 10);
			for (int i = 0; i < limit; i++)
			{
				searchResultsPanel.add(buildSearchResultRow(results.get(i)));
				searchResultsPanel.add(Box.createVerticalStrut(3));
			}
		}
		searchResultsPanel.revalidate();
		searchResultsPanel.repaint();
	}

	private JPanel buildSearchResultRow(SearchResultItem item)
	{
		JPanel row = new JPanel(new BorderLayout(6, 0));
		row.setBackground(SURFACE_BG);
		row.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(CARD_BORDER),
			new EmptyBorder(4, 6, 4, 6)
		));
		row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		row.setAlignmentX(Component.LEFT_ALIGNMENT);
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));

		JLabel iconLbl = createItemIconLabel(item.getItemId(), 20, 18);
		JLabel nameLbl = new JLabel(item.getName());
		nameLbl.setFont(FontManager.getRunescapeSmallFont());
		nameLbl.setForeground(TEXT_PRIMARY);

		String rightText = item.getLivePrice() > 0L ? GpFormat.formatGp(item.getLivePrice()) : "--";
		if (item.getBankQuantity() > 0)
		{
			rightText = "x" + item.getBankQuantity() + " · " + rightText;
		}
		JLabel priceLbl = new JLabel(rightText);
		priceLbl.setFont(FontManager.getRunescapeSmallFont());
		priceLbl.setForeground(item.getBankQuantity() > 0 ? ACCENT_GREEN : TEXT_MUTED);

		row.add(iconLbl, BorderLayout.WEST);
		row.add(nameLbl, BorderLayout.CENTER);
		row.add(priceLbl, BorderLayout.EAST);

		MouseAdapter pick = new MouseAdapter()
		{
			@Override
			public void mouseEntered(MouseEvent e)
			{
				row.setBackground(BTN_BG);
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				row.setBackground(SURFACE_BG);
			}

			@Override
			public void mouseClicked(MouseEvent e)
			{
				selectItemForWatch(item.getItemId(), item.getName(), item.getLivePrice());
				searchResultsPanel.removeAll();
				searchResultsPanel.revalidate();
				searchResultsPanel.repaint();
			}
		};
		row.addMouseListener(pick);
		nameLbl.addMouseListener(pick);
		priceLbl.addMouseListener(pick);
		return row;
	}

	public void openWatchForNewItem(int itemId, String itemName, long livePrice)
	{
		editingRuleId = null;
		watchHeaderLabel.setText("Add Price Alert");
		cancelEditBtn.setVisible(false);
		saveAlertBtn.setText("Save Alert");
		itemSearchField.setText("");
		searchResultsPanel.removeAll();

		selectedOnlyWhenBanked = false;
		selectedOneShot = false;
		targetManuallyEdited = false;
		updateOnlyBankedToggleStyle();
		updateOneShotToggleStyle();

		boolean isEmptyPlaceholder = plugin.getBankQuantity(itemId) <= 0 && plugin.hasPlaceholderInBank(itemId);
		setConditionSelection(isEmptyPlaceholder ? AlertCondition.BUY_BELOW : AlertCondition.SELL_ABOVE);
		selectItemForWatch(itemId, itemName, livePrice);
		switchTab(TAB_WATCH, true);
	}

	private void openWatchForEdit(PriceAlertRule rule)
	{
		editingRuleId = rule.getId();
		watchHeaderLabel.setText("Edit Price Alert");
		cancelEditBtn.setVisible(true);
		saveAlertBtn.setText("Update Alert");
		itemSearchField.setText("");
		searchResultsPanel.removeAll();

		selectedItemId = rule.getItemId();
		selectedItemName = rule.getItemName();
		targetManuallyEdited = true;
		setConditionSelection(rule.getCondition());
		selectedOnlyWhenBanked = rule.isOnlyWhenBanked();
		selectedOneShot = rule.isOneShot();
		updateOnlyBankedToggleStyle();
		updateOneShotToggleStyle();

		if (rule.getCondition().isPercentCondition())
		{
			setTargetFieldProgrammatically(formatCleanPercentInput(rule.getTargetPercent()));
		}
		else
		{
			setTargetFieldProgrammatically(Long.toString(rule.getTargetPrice()));
		}
		updateSelectedItemPreview();
		loadSparklineForSelectedItem();
		renderExistingItemRules();
		switchTab(TAB_WATCH, true);
	}

	private void resetWatchEditor()
	{
		editingRuleId = null;
		selectedItemId = -1;
		selectedItemName = "";
		targetManuallyEdited = false;
		sparklineRequestToken++;
		watchHeaderLabel.setText("Add Price Alert");
		cancelEditBtn.setVisible(false);
		saveAlertBtn.setText("Save Alert");
		itemSearchField.setText("");
		searchResultsPanel.removeAll();
		selectedOnlyWhenBanked = false;
		selectedOneShot = false;
		setConditionSelection(AlertCondition.SELL_ABOVE);
		setTargetFieldProgrammatically("");
		updateOnlyBankedToggleStyle();
		updateOneShotToggleStyle();
		sparklineComponent.clear();
		sparklineComponent.setVisible(false);
		updateSelectedItemPreview();
		renderExistingItemRules();
	}

	private void selectItemForWatch(int itemId, String itemName, long fallbackPrice)
	{
		selectedItemId = itemId;
		selectedItemName = itemName;
		targetManuallyEdited = false;
		updateSelectedItemPreview();
		loadSparklineForSelectedItem();
		renderExistingItemRules();

		if (editingRuleId == null)
		{
			if (selectedCondition.isPercentCondition())
			{
				setTargetFieldProgrammatically("5");
			}
			else
			{
				long live = resolveLivePrice(itemId, selectedCondition);
				if (live <= 0L)
				{
					live = fallbackPrice;
				}
				if (live > 0L)
				{
					double mult = selectedCondition == AlertCondition.SELL_ABOVE ? 1.05 : 0.95;
					long suggested = Math.max(1L, Math.round(live * mult));
					setTargetFieldProgrammatically(Long.toString(suggested));
				}
				else
				{
					setTargetFieldProgrammatically("");
				}
			}
		}
	}

	private void loadSparklineForSelectedItem()
	{
		if (selectedItemId <= 0)
		{
			sparklineComponent.clear();
			sparklineComponent.setVisible(false);
			return;
		}
		sparklineComponent.setVisible(true);
		sparklineComponent.setLoading(true);
		updateSparklineTargetLine();

		final int token = ++sparklineRequestToken;
		final int itemId = selectedItemId;
		plugin.requestTimeseries(itemId, sparklineComponent.getActiveRange(), (points, error) ->
		{
			if (disposed || token != sparklineRequestToken || selectedItemId != itemId)
			{
				return;
			}
			sparklineComponent.setSeries(points, error);
		});
	}

	private void updateSparklineTargetLine()
	{
		if (selectedItemId <= 0 || selectedCondition.isPercentCondition())
		{
			sparklineComponent.setTargetPrice(0L);
			return;
		}
		long parsed = GpFormat.parseGp(targetGpField.getText());
		sparklineComponent.setTargetPrice(Math.max(0L, parsed));
	}

	private void renderExistingItemRules()
	{
		existingItemRulesPanel.removeAll();
		if (selectedItemId <= 0)
		{
			existingItemRulesPanel.setVisible(false);
			existingItemRulesPanel.revalidate();
			existingItemRulesPanel.repaint();
			return;
		}
		List<PriceAlertRule> rules = plugin.getRulesForItem(selectedItemId);
		if (rules.isEmpty())
		{
			existingItemRulesPanel.setVisible(false);
			existingItemRulesPanel.revalidate();
			existingItemRulesPanel.repaint();
			return;
		}

		existingItemRulesPanel.setVisible(true);
		JLabel hdr = new JLabel("Existing alerts (" + rules.size() + ")");
		hdr.setFont(FontManager.getRunescapeSmallFont());
		hdr.setForeground(TEXT_MUTED);
		hdr.setAlignmentX(Component.LEFT_ALIGNMENT);
		existingItemRulesPanel.add(hdr);
		existingItemRulesPanel.add(Box.createVerticalStrut(3));

		for (PriceAlertRule rule : rules)
		{
			existingItemRulesPanel.add(buildExistingRuleRow(rule));
			existingItemRulesPanel.add(Box.createVerticalStrut(3));
		}
		existingItemRulesPanel.revalidate();
		existingItemRulesPanel.repaint();
	}

	private JPanel buildExistingRuleRow(PriceAlertRule rule)
	{
		boolean isEditingThis = rule.getId() != null && rule.getId().equals(editingRuleId);
		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setBackground(SURFACE_BG);
		row.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(isEditingThis ? ACCENT_BLUE : CARD_BORDER),
			new EmptyBorder(3, 6, 3, 6)
		));
		row.setAlignmentX(Component.LEFT_ALIGNMENT);
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));

		AlertCondition cond = rule.getCondition();
		String summary;
		if (cond.isPercentCondition())
		{
			String op = cond == AlertCondition.MOVE_UP_PCT ? ">=" : "<=";
			double signed = cond == AlertCondition.MOVE_UP_PCT ? rule.getTargetPercent() : -rule.getTargetPercent();
			summary = "24h " + op + " " + GpFormat.formatSignedPercent(signed);
		}
		else
		{
			String lbl = cond == AlertCondition.SELL_ABOVE ? "Sell >=" : "Buy <=";
			summary = lbl + " " + GpFormat.formatGp(rule.getTargetPrice());
		}
		if (!rule.isEnabled())
		{
			summary += " (paused)";
		}
		else if (rule.isOneShot())
		{
			summary += " (1-shot)";
		}

		JLabel textLbl = new JLabel(summary);
		textLbl.setFont(FontManager.getRunescapeSmallFont());
		textLbl.setForeground(rule.isEnabled() ? TEXT_PRIMARY : TEXT_DIM);

		JButton editBtn = createCompactButton(isEditingThis ? "Editing" : "Edit", BTN_BG, isEditingThis ? ACCENT_BLUE : TEXT_MUTED);
		editBtn.setMargin(new Insets(1, 5, 1, 5));
		editBtn.setEnabled(!isEditingThis);
		editBtn.addActionListener(e -> openWatchForEdit(rule));

		row.add(textLbl, BorderLayout.CENTER);
		row.add(editBtn, BorderLayout.EAST);
		return row;
	}

	private void updateSelectedItemPreview()
	{
		if (selectedItemId <= 0)
		{
			selectedIconLabel.putClientProperty("bankge.iconToken", ++iconRequestToken);
			selectedIconLabel.setIcon(null);
			selectedNameLabel.setText("No item selected");
			selectedPriceLabel.setText("Search above or click + Alert on a bank mover");
			selectedSpreadLabel.setText(" ");
			selectedMarginLabel.setText(" ");
			return;
		}

		bindScaledIcon(selectedIconLabel, selectedItemId, 28, 26);
		selectedNameLabel.setText(selectedItemName);

		WikiPriceEntry entry = plugin.getWikiPrice(selectedItemId);
		int bankQty = plugin.getBankQuantity(selectedItemId);
		boolean hasPlaceholder = bankQty <= 0 && plugin.hasPlaceholderInBank(selectedItemId);
		String bankTxt;
		if (bankQty > 0)
		{
			bankTxt = "  |  Banked: " + String.format(Locale.US, "%,d", bankQty);
		}
		else if (hasPlaceholder)
		{
			bankTxt = "  |  Placeholder (0)";
		}
		else
		{
			bankTxt = "  |  Not banked";
		}

		if (entry != null && entry.hasValidLatest())
		{
			selectedPriceLabel.setText("Live: " + GpFormat.formatGp(entry.getLatestMid()) + " gp" + bankTxt);
			selectedSpreadLabel.setText("Buy " + GpFormat.formatGp(entry.getLatestHigh())
				+ "  |  Sell " + GpFormat.formatGp(entry.getLatestLow())
				+ "  |  24h " + GpFormat.formatSignedPercent(entry.getChangePercent()));
			if (entry.getLatestHigh() > 0L && entry.getLatestLow() > 0L)
			{
				long margin = GeTaxCalculator.postTaxFlipMargin(selectedItemId, entry.getLatestHigh(), entry.getLatestLow());
				selectedMarginLabel.setText("Flip margin: " + GpFormat.formatSignedGp(margin) + " (after 2% tax)");
				selectedMarginLabel.setForeground(margin > 0L ? ACCENT_GREEN : (margin < 0L ? ACCENT_CORAL : TEXT_DIM));
			}
			else
			{
				selectedMarginLabel.setText(" ");
			}
		}
		else
		{
			selectedPriceLabel.setText("Live: unavailable" + bankTxt);
			selectedSpreadLabel.setText("Waiting for OSRS Wiki price feed");
			selectedMarginLabel.setText(" ");
		}
	}

	private void setConditionSelection(AlertCondition condition)
	{
		selectedCondition = condition;
		styleConditionButton(sellAboveBtn, condition == AlertCondition.SELL_ABOVE, new Color(36, 78, 52), ACCENT_GREEN);
		styleConditionButton(buyBelowBtn, condition == AlertCondition.BUY_BELOW, new Color(36, 62, 94), ACCENT_BLUE);
		styleConditionButton(moveUpPctBtn, condition == AlertCondition.MOVE_UP_PCT, new Color(36, 78, 52), ACCENT_GREEN);
		styleConditionButton(moveDownPctBtn, condition == AlertCondition.MOVE_DOWN_PCT, new Color(36, 62, 94), ACCENT_BLUE);

		boolean isPct = condition.isPercentCondition();
		targetFieldLabel.setText(isPct ? "Target 24h Move (%)" : "Target Price (GP)");
		targetGpField.setPlaceholder(isPct ? "Percent move (e.g. 5 or 12.5)" : "Target GP (e.g. 680k, 1.5m)");

		rebuildPresetButtons();
		updateParsedTargetHint();
		updateSparklineTargetLine();
	}

	private static void styleConditionButton(JButton btn, boolean active, Color activeBg, Color activeFg)
	{
		btn.setBackground(active ? activeBg : BTN_BG);
		btn.setForeground(active ? activeFg : TEXT_MUTED);
	}

	private void updateOnlyBankedToggleStyle()
	{
		onlyBankedToggle.setText(selectedOnlyWhenBanked ? "Only when banked: ON" : "Only when banked: OFF");
		onlyBankedToggle.setBackground(selectedOnlyWhenBanked ? TAB_ACTIVE_BG : BTN_BG);
		onlyBankedToggle.setForeground(selectedOnlyWhenBanked ? TEXT_PRIMARY : TEXT_MUTED);
	}

	private void updateOneShotToggleStyle()
	{
		oneShotToggle.setText(selectedOneShot ? "One-shot (auto-pause): ON" : "One-shot (auto-pause): OFF");
		oneShotToggle.setBackground(selectedOneShot ? TAB_ACTIVE_BG : BTN_BG);
		oneShotToggle.setForeground(selectedOneShot ? TEXT_PRIMARY : TEXT_MUTED);
	}

	private void updateParsedTargetHint()
	{
		String raw = targetGpField.getText();
		if (selectedCondition.isPercentCondition())
		{
			if (raw == null || raw.trim().isEmpty())
			{
				parsedTargetHint.setText("Enter percentage threshold (e.g. 5 or 12.5)");
				parsedTargetHint.setForeground(TEXT_DIM);
				taxHintLabel.setVisible(false);
				return;
			}
			double parsedPct = parsePositivePercent(raw);
			if (parsedPct <= 0.0)
			{
				parsedTargetHint.setText("Enter a positive % (0.1 to 1000)");
				parsedTargetHint.setForeground(ACCENT_CORAL);
				taxHintLabel.setVisible(false);
				return;
			}
			boolean isUp = selectedCondition == AlertCondition.MOVE_UP_PCT;
			String op = isUp ? ">=" : "<=";
			double signedTarget = isUp ? parsedPct : -parsedPct;
			parsedTargetHint.setText("Alert when 24h " + op + " " + GpFormat.formatSignedPercent(signedTarget) + " (fresh quotes)");
			parsedTargetHint.setForeground(TEXT_MUTED);
			taxHintLabel.setVisible(false);
			return;
		}

		if (raw == null || raw.trim().isEmpty())
		{
			parsedTargetHint.setText("Accepts shorthand: 680k, 1.5m, 2.2b");
			parsedTargetHint.setForeground(TEXT_DIM);
			taxHintLabel.setVisible(false);
			return;
		}
		long parsed = GpFormat.parseGp(raw);
		if (parsed <= 0L)
		{
			parsedTargetHint.setText("Enter a positive GP amount (e.g. 680k, 1.5m)");
			parsedTargetHint.setForeground(ACCENT_CORAL);
			taxHintLabel.setVisible(false);
			return;
		}
		String op = selectedCondition == AlertCondition.SELL_ABOVE ? ">=" : "<=";
		PriceBasis basis = plugin.getConfig().priceBasis();
		String basisName = basis != null ? basis.getDisplayName() : "Wiki Mid";
		String summary = "Alert " + op + " " + String.format(Locale.US, "%,d gp", parsed) + " (" + basisName + ")";
		long live = resolveLivePrice(selectedItemId, selectedCondition);
		if (live > 0L)
		{
			double diffPct = ((double) (parsed - live) * 100.0) / (double) live;
			summary += " [" + GpFormat.formatSignedPercent(diffPct) + "]";
		}
		parsedTargetHint.setText(summary);
		parsedTargetHint.setForeground(TEXT_MUTED);

		if (selectedCondition == AlertCondition.SELL_ABOVE)
		{
			long tax = GeTaxCalculator.taxPerItem(selectedItemId, parsed);
			long net = GeTaxCalculator.netSellPerItem(selectedItemId, parsed);
			taxHintLabel.setText("Net after 2% tax: " + GpFormat.formatGp(net) + " gp (-" + GpFormat.formatGp(tax) + ")");
			taxHintLabel.setVisible(true);
		}
		else
		{
			taxHintLabel.setVisible(false);
		}
	}

	private void commitAlertFromForm()
	{
		if (selectedItemId <= 0 || selectedItemName.isEmpty())
		{
			setStatusMessage("Search and select an item first", true);
			return;
		}

		long targetPrice = 1L;
		double targetPercent = 0.0;
		String summaryTarget;

		if (selectedCondition.isPercentCondition())
		{
			targetPercent = parsePositivePercent(targetGpField.getText());
			if (targetPercent <= 0.0)
			{
				setStatusMessage("Enter a valid % move (e.g. 5 or 12.5)", true);
				return;
			}
			boolean isUp = selectedCondition == AlertCondition.MOVE_UP_PCT;
			String op = isUp ? ">=" : "<=";
			summaryTarget = "24h " + op + " " + GpFormat.formatSignedPercent(isUp ? targetPercent : -targetPercent);
		}
		else
		{
			targetPrice = GpFormat.parseGp(targetGpField.getText());
			if (targetPrice <= 0L)
			{
				setStatusMessage("Enter a valid target GP (e.g. 680k or 1.5m)", true);
				return;
			}
			String op = selectedCondition == AlertCondition.SELL_ABOVE ? ">=" : "<=";
			summaryTarget = op + " " + GpFormat.formatGp(targetPrice);
		}

		boolean wasEdit = editingRuleId != null;
		String itemName = selectedItemName;
		plugin.saveAlert(
			editingRuleId,
			selectedItemId,
			itemName,
			selectedCondition,
			targetPrice,
			targetPercent,
			selectedOnlyWhenBanked,
			selectedOneShot
		);

		setStatusMessage((wasEdit ? "Updated: " : "Added: ") + itemName + " " + summaryTarget, false);
		resetWatchEditor();
		switchTab(TAB_ALERTS, true);
	}

	private long resolveLivePrice(int itemId, AlertCondition condition)
	{
		if (itemId <= 0)
		{
			return 0L;
		}
		WikiPriceEntry entry = plugin.getWikiPrice(itemId);
		if (entry == null)
		{
			return 0L;
		}
		if (condition == null || condition.isPercentCondition())
		{
			return entry.getLatestMid();
		}
		PriceBasis basis = plugin.getConfig().priceBasis();
		return entry.getPriceForAlert(condition, basis);
	}

	private static double parsePositivePercent(@Nullable String raw)
	{
		if (raw == null)
		{
			return -1.0;
		}
		String cleaned = raw.trim().replace("%", "").replace("+", "").trim();
		if (cleaned.isEmpty())
		{
			return -1.0;
		}
		try
		{
			double val = Math.abs(Double.parseDouble(cleaned));
			if (!Double.isFinite(val) || val < 0.1 || val > 1000.0)
			{
				return -1.0;
			}
			return val;
		}
		catch (NumberFormatException ex)
		{
			return -1.0;
		}
	}

	private static String formatCleanPercentInput(double pct)
	{
		if (Math.abs(pct - Math.rint(pct)) < 0.001)
		{
			return Long.toString(Math.round(pct));
		}
		return String.format(Locale.US, "%.1f", pct);
	}

	private void copyToClipboard(String text)
	{
		try
		{
			Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
			setStatusMessage("Copied \"" + text + "\" for bank search", false);
		}
		catch (RuntimeException ex)
		{
			setStatusMessage("Could not access clipboard", true);
		}
	}

	private JLabel createItemIconLabel(int itemId, int width, int height)
	{
		JLabel lbl = new JLabel();
		lbl.setPreferredSize(new Dimension(width, height));
		lbl.setMinimumSize(new Dimension(width, height));
		lbl.setHorizontalAlignment(SwingConstants.CENTER);
		lbl.setVerticalAlignment(SwingConstants.CENTER);
		bindScaledIcon(lbl, itemId, width, height);
		return lbl;
	}

	private void bindScaledIcon(JLabel label, int itemId, int maxW, int maxH)
	{
		final int token = ++iconRequestToken;
		label.putClientProperty("bankge.iconToken", token);

		String cacheKey = itemId + ":" + maxW + "x" + maxH;
		ImageIcon cached = scaledIconCache.get(cacheKey);
		if (cached != null)
		{
			label.setIcon(cached);
			return;
		}

		label.setIcon(null);
		AsyncBufferedImage img = itemManager.getImage(itemId);
		if (img == null)
		{
			return;
		}
		img.onLoaded(() -> SwingUtilities.invokeLater(() ->
		{
			if (disposed || !Integer.valueOf(token).equals(label.getClientProperty("bankge.iconToken")))
			{
				return;
			}
			ImageIcon hit = scaledIconCache.get(cacheKey);
			if (hit != null)
			{
				label.setIcon(hit);
				return;
			}
			int w = img.getWidth();
			int h = img.getHeight();
			if (w <= 0 || h <= 0)
			{
				return;
			}
			double scale = Math.min((double) maxW / w, (double) maxH / h);
			int scaledW = Math.max(1, (int) Math.round(w * scale));
			int scaledH = Math.max(1, (int) Math.round(h * scale));
			Image scaled = img.getScaledInstance(scaledW, scaledH, Image.SCALE_SMOOTH);
			ImageIcon icon = new ImageIcon(scaled);
			scaledIconCache.put(cacheKey, icon);
			label.setIcon(icon);
		}));
	}

	private JPanel buildEmptyStateCard(
		String heading,
		String body,
		@Nullable String ctaLabel,
		@Nullable Runnable ctaAction)
	{
		JPanel card = new JPanel();
		card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
		card.setBackground(CARD_BG);
		card.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(CARD_BORDER),
			new EmptyBorder(10, 10, 10, 10)
		));
		card.setAlignmentX(Component.LEFT_ALIGNMENT);

		JLabel title = new JLabel(heading);
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(TEXT_PRIMARY);
		title.setAlignmentX(Component.LEFT_ALIGNMENT);

		JTextArea desc = createWrappingText(body, TEXT_MUTED);
		desc.setAlignmentX(Component.LEFT_ALIGNMENT);

		card.add(title);
		card.add(Box.createVerticalStrut(4));
		card.add(desc);

		if (ctaLabel != null && ctaAction != null)
		{
			card.add(Box.createVerticalStrut(8));
			JButton btn = createCompactButton(ctaLabel, TAB_ACTIVE_BG, TEXT_PRIMARY);
			btn.setAlignmentX(Component.LEFT_ALIGNMENT);
			btn.addActionListener(e -> ctaAction.run());
			card.add(btn);
		}
		card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 180));
		return card;
	}

	private static JTextArea createWrappingText(String text, Color fg)
	{
		JTextArea area = new JTextArea(text);
		area.setWrapStyleWord(true);
		area.setLineWrap(true);
		area.setEditable(false);
		area.setFocusable(false);
		area.setOpaque(false);
		area.setFont(FontManager.getRunescapeSmallFont());
		area.setForeground(fg);
		area.setBorder(null);
		return area;
	}

	private static JScrollPane createCleanScrollPane(Component view)
	{
		JScrollPane pane = new JScrollPane(
			view,
			ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
			ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
		);
		pane.setBorder(null);
		pane.getViewport().setBackground(ColorScheme.DARK_GRAY_COLOR);
		pane.setBackground(ColorScheme.DARK_GRAY_COLOR);
		pane.getVerticalScrollBar().setUnitIncrement(16);
		return pane;
	}

	private static JButton createTabButton(String label)
	{
		JButton btn = createCompactButton(label, BTN_BG, TEXT_MUTED);
		btn.setFont(FontManager.getRunescapeSmallFont());
		return btn;
	}

	private static void styleTabButton(JButton btn, boolean active)
	{
		btn.setBackground(active ? TAB_ACTIVE_BG : BTN_BG);
		btn.setForeground(active ? TEXT_PRIMARY : TEXT_MUTED);
	}

	private static void styleFilterButton(JButton btn, boolean active, Color activeFg)
	{
		btn.setBackground(active ? TAB_ACTIVE_BG : BTN_BG);
		btn.setForeground(active ? activeFg : TEXT_MUTED);
	}

	private static JButton createCompactButton(String text, Color bg, Color fg)
	{
		JButton btn = new JButton(text);
		btn.setFont(FontManager.getRunescapeSmallFont());
		btn.setBackground(bg);
		btn.setForeground(fg);
		btn.setFocusPainted(false);
		btn.setBorderPainted(false);
		btn.setOpaque(true);
		btn.setMargin(new Insets(3, 6, 3, 6));
		btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		btn.addMouseListener(new MouseAdapter()
		{
			private Color original;

			@Override
			public void mouseEntered(MouseEvent e)
			{
				original = btn.getBackground();
				if (BTN_BG.equals(original))
				{
					btn.setBackground(BTN_HOVER);
				}
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				if (original != null && BTN_HOVER.equals(btn.getBackground()))
				{
					btn.setBackground(original);
				}
			}
		});
		return btn;
	}

	private static DocumentListener simpleDocumentListener(Runnable onChange)
	{
		return new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				onChange.run();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				onChange.run();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				onChange.run();
			}
		};
	}

	private static final class ViewportWidthPanel extends JPanel implements Scrollable
	{
		@Override
		public Dimension getPreferredScrollableViewportSize()
		{
			return getPreferredSize();
		}

		@Override
		public int getScrollableUnitIncrement(java.awt.Rectangle visibleRect, int orientation, int direction)
		{
			return 16;
		}

		@Override
		public int getScrollableBlockIncrement(java.awt.Rectangle visibleRect, int orientation, int direction)
		{
			return 64;
		}

		@Override
		public boolean getScrollableTracksViewportWidth()
		{
			return true;
		}

		@Override
		public boolean getScrollableTracksViewportHeight()
		{
			return false;
		}
	}

	private static final class PlaceholderTextField extends JTextField
	{
		private String placeholder;

		PlaceholderTextField(String placeholder)
		{
			this.placeholder = placeholder;
			setFont(FontManager.getRunescapeSmallFont());
			setBackground(INPUT_BG);
			setForeground(TEXT_PRIMARY);
			setCaretColor(TEXT_PRIMARY);
			setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(CARD_BORDER),
				new EmptyBorder(4, 6, 4, 6)
			));
		}

		void setPlaceholder(String placeholder)
		{
			this.placeholder = placeholder;
			repaint();
		}

		@Override
		protected void paintComponent(Graphics g)
		{
			super.paintComponent(g);
			if (getText().isEmpty() && placeholder != null && !placeholder.isEmpty())
			{
				Graphics2D g2 = (Graphics2D) g.create();
				g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
				g2.setColor(TEXT_DIM);
				g2.setFont(getFont().deriveFont(Font.PLAIN));
				FontMetrics fm = g2.getFontMetrics();
				int y = (getHeight() + fm.getAscent() - fm.getDescent()) / 2;
				g2.drawString(placeholder, getInsets().left, y);
				g2.dispose();
			}
		}
	}
}

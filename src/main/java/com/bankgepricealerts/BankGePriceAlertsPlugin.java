package com.bankgepricealerts;

import com.bankgepricealerts.logic.AlertStorage;
import com.bankgepricealerts.logic.BankMoverAnalyzer;
import com.bankgepricealerts.logic.BankMoverAnalyzer.AlertEvaluation;
import com.bankgepricealerts.logic.BankMoverAnalyzer.AnalysisParams;
import com.bankgepricealerts.logic.BankMoverAnalyzer.BankMarketReport;
import com.bankgepricealerts.logic.BankMoverAnalyzer.ItemMetadataLookup;
import com.bankgepricealerts.logic.BankMoverAnalyzer.MoverSortMode;
import com.bankgepricealerts.logic.GpFormat;
import com.bankgepricealerts.logic.WikiPriceClient;
import com.bankgepricealerts.model.AccountMode;
import com.bankgepricealerts.model.PriceAlertRule;
import com.bankgepricealerts.model.PriceAlertRule.AlertCondition;
import com.bankgepricealerts.model.PriceBasis;
import com.bankgepricealerts.model.WikiPriceEntry;
import com.bankgepricealerts.overlay.BankPriceOverlay;
import com.bankgepricealerts.ui.BankGePriceAlertsPanel;
import com.google.inject.Provides;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.Notifier;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatColorType;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ImageUtil;
import net.runelite.http.api.item.ItemPrice;

@Slf4j
@PluginDescriptor(
	name = "Bank GE Price Alerts",
	description = "Tracks live OSRS Wiki Grand Exchange prices and 24h movers across your bank, highlights triggered targets inside your open bank, and sends optional chat and desktop alerts",
	tags = {"bank", "ge", "grand exchange", "price", "alerts", "wiki", "movers", "profit", "flipping", "watchlist", "overlay"}
)
public class BankGePriceAlertsPlugin extends Plugin
{
	private static final long MANUAL_REFRESH_COOLDOWN_MS = 60_000L;
	private static final Color CHAT_SELL_COLOR = new Color(74, 214, 124);
	private static final Color CHAT_BUY_COLOR = new Color(77, 168, 255);

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ConfigManager configManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ItemManager itemManager;

	@Inject
	private ChatMessageManager chatMessageManager;

	@Inject
	private Notifier notifier;

	@Inject
	private BankGePriceAlertsConfig config;

	@Inject
	private WikiPriceClient wikiPriceClient;

	@Inject
	private AlertStorage storage;

	@Inject
	private BankPriceOverlay bankPriceOverlay;

	private final Object stateLock = new Object();
	private final Map<Integer, String> itemNameCache = new ConcurrentHashMap<>();
	private final Map<Integer, Integer> highAlchCache = new ConcurrentHashMap<>();
	private final Map<Integer, Integer> rawToCanonicalCache = new ConcurrentHashMap<>();
	private final Set<Integer> rawPlaceholderIds = ConcurrentHashMap.newKeySet();
	private final AtomicBoolean fetchInProgress = new AtomicBoolean(false);

	private final List<PriceAlertRule> alertRules = new ArrayList<>();
	private Map<Integer, Integer> bankCounts = Collections.emptyMap();
	private Set<Integer> placeholderIds = Collections.emptySet();
	private Map<Integer, WikiPriceEntry> wikiPrices = Collections.emptyMap();

	private volatile BankMarketReport latestReport = BankMarketReport.empty();
	private volatile AccountMode accountMode = AccountMode.STANDARD;
	private volatile long activeAccountHash = -1L;
	private volatile long lastPriceUpdateEpochMs = 0L;
	private volatile long lastManualRefreshEpochMs = 0L;
	private volatile String lastErrorMessage = null;
	private volatile MoverSortMode activeSortMode = MoverSortMode.STACK_GP_DELTA;
	private volatile String activeMoverFilter = "ALL";
	private volatile String activeAlertFilter = "ALL";
	private volatile int savedSelectedTab = 0;

	private ScheduledExecutorService scheduler;
	private ScheduledFuture<?> scheduledPoll;
	private BankGePriceAlertsPanel panel;
	private NavigationButton navButton;

	@Value
	public static class SearchResultItem
	{
		int itemId;
		String name;
		long livePrice;
		long volume24h;
		int bankQuantity;
	}

	@Provides
	BankGePriceAlertsConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(BankGePriceAlertsConfig.class);
	}

	@Override
	protected void startUp()
	{
		synchronized (stateLock)
		{
			alertRules.clear();
			alertRules.addAll(storage.loadAlerts());
			bankCounts = Collections.emptyMap();
			placeholderIds = Collections.emptySet();
			wikiPrices = Collections.emptyMap();
		}
		rawPlaceholderIds.clear();

		activeSortMode = storage.loadSortMode();
		activeMoverFilter = storage.loadMoverFilter();
		activeAlertFilter = storage.loadAlertFilter();
		savedSelectedTab = storage.loadSelectedTab();
		activeAccountHash = -1L;
		accountMode = AccountMode.STANDARD;
		lastPriceUpdateEpochMs = 0L;
		lastManualRefreshEpochMs = 0L;
		lastErrorMessage = null;
		latestReport = BankMarketReport.empty();

		bankPriceOverlay.refreshCachedColors();
		overlayManager.add(bankPriceOverlay);

		panel = new BankGePriceAlertsPanel(this, itemManager);
		BufferedImage icon = ImageUtil.loadImageResource(getClass(), "icon.png");
		navButton = NavigationButton.builder()
			.tooltip("Bank GE Price Alerts")
			.icon(icon)
			.priority(6)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);

		scheduler = Executors.newSingleThreadScheduledExecutor(r ->
		{
			Thread t = new Thread(r, "bank-ge-price-alerts-poller");
			t.setDaemon(true);
			return t;
		});
		reschedulePricePolling(0L);

		clientThread.invokeLater(() ->
		{
			if (client.getGameState() == GameState.LOGGED_IN)
			{
				refreshAccountStateOnClientThread();
				ItemContainer bank = client.getItemContainer(InventoryID.BANK);
				if (bank != null)
				{
					captureBankContainerOnClientThread(bank);
				}
				else
				{
					resolveMetadataAndRecomputeOnClientThread();
				}
			}
			else
			{
				resolveMetadataAndRecomputeOnClientThread();
			}
		});
	}

	@Override
	protected void shutDown()
	{
		if (scheduledPoll != null)
		{
			scheduledPoll.cancel(true);
			scheduledPoll = null;
		}
		if (scheduler != null)
		{
			scheduler.shutdownNow();
			scheduler = null;
		}

		overlayManager.remove(bankPriceOverlay);
		if (navButton != null)
		{
			clientToolbar.removeNavigation(navButton);
			navButton = null;
		}
		if (panel != null)
		{
			panel.dispose();
			panel = null;
		}

		synchronized (stateLock)
		{
			alertRules.clear();
			bankCounts = Collections.emptyMap();
			placeholderIds = Collections.emptySet();
			wikiPrices = Collections.emptyMap();
		}
		itemNameCache.clear();
		highAlchCache.clear();
		rawToCanonicalCache.clear();
		rawPlaceholderIds.clear();
		latestReport = BankMarketReport.empty();
		activeAccountHash = -1L;
		accountMode = AccountMode.STANDARD;
		lastErrorMessage = null;
		fetchInProgress.set(false);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		GameState state = event.getGameState();
		if (state == GameState.LOGIN_SCREEN)
		{
			boolean hadState = activeAccountHash != -1L;
			activeAccountHash = -1L;
			accountMode = AccountMode.STANDARD;
			if (hadState)
			{
				synchronized (stateLock)
				{
					bankCounts = Collections.emptyMap();
					placeholderIds = Collections.emptySet();
				}
				rawPlaceholderIds.clear();
				recomputeReportAndNotify(false);
			}
		}
		else if (state == GameState.LOGGED_IN)
		{
			refreshAccountStateOnClientThread();
		}
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		long hash = client.getAccountHash();
		if (hash != -1L && hash != activeAccountHash)
		{
			refreshAccountStateOnClientThread();
		}
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged event)
	{
		if (event.getVarbitId() == VarbitID.IRONMAN)
		{
			AccountMode next = AccountMode.fromVarbit(event.getValue());
			if (next != accountMode)
			{
				accountMode = next;
				notifyPanelRefresh();
			}
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		if (event.getContainerId() != InventoryID.BANK)
		{
			return;
		}
		ItemContainer container = event.getItemContainer();
		if (container != null)
		{
			captureBankContainerOnClientThread(container);
		}
	}

	@Subscribe
	public void onMenuOpened(MenuOpened event)
	{
		MenuEntry[] entries = event.getMenuEntries();
		if (entries == null || entries.length == 0)
		{
			return;
		}

		MenuEntry bankSlotEntry = null;
		for (MenuEntry entry : entries)
		{
			if (entry == null)
			{
				continue;
			}
			if ("Set GE alert".equals(entry.getOption()))
			{
				return;
			}
			if (entry.getParam1() == InterfaceID.Bankmain.ITEMS && entry.getParam0() >= 0)
			{
				bankSlotEntry = entry;
			}
		}

		if (bankSlotEntry == null)
		{
			return;
		}

		Widget bankItems = client.getWidget(InterfaceID.Bankmain.ITEMS);
		if (bankItems == null)
		{
			return;
		}
		Widget slotWidget = bankItems.getChild(bankSlotEntry.getParam0());
		if (slotWidget == null)
		{
			return;
		}
		int rawId = slotWidget.getItemId();
		if (rawId <= 0)
		{
			return;
		}

		ItemComposition rawComp = itemManager.getItemComposition(rawId);
		if (rawComp != null && rawComp.getPlaceholderTemplateId() != -1)
		{
			rawPlaceholderIds.add(rawId);
		}

		int canonicalId = itemManager.canonicalize(rawId);
		if (canonicalId <= 0)
		{
			return;
		}
		rawToCanonicalCache.put(rawId, canonicalId);

		ItemComposition canonicalComp = itemManager.getItemComposition(canonicalId);
		if (canonicalComp == null)
		{
			return;
		}

		boolean hasWikiPrice;
		synchronized (stateLock)
		{
			hasWikiPrice = wikiPrices.containsKey(canonicalId);
		}
		if (!canonicalComp.isTradeable() && !hasWikiPrice)
		{
			return;
		}

		String itemName = canonicalComp.getName();
		if (itemName == null || itemName.trim().isEmpty() || "null".equalsIgnoreCase(itemName))
		{
			return;
		}
		itemNameCache.put(canonicalId, itemName);

		final int targetItemId = canonicalId;
		final String targetItemName = itemName;
		client.getMenu().createMenuEntry(-1)
			.setOption("Set GE alert")
			.setTarget(bankSlotEntry.getTarget())
			.setType(MenuAction.RUNELITE)
			.setParam0(bankSlotEntry.getParam0())
			.setParam1(bankSlotEntry.getParam1())
			.onClick(e -> openWatchForItemFromBank(targetItemId, targetItemName));
	}

	private void openWatchForItemFromBank(int itemId, String itemName)
	{
		WikiPriceEntry entry = getWikiPrice(itemId);
		long livePrice = entry != null ? entry.getLatestMid() : 0L;
		SwingUtilities.invokeLater(() ->
		{
			if (navButton != null)
			{
				clientToolbar.openPanel(navButton);
			}
			if (panel != null)
			{
				panel.openWatchForNewItem(itemId, itemName, livePrice);
				panel.setStatusMessage("Set target for " + itemName, false);
			}
		});
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!AlertStorage.CONFIG_GROUP.equals(event.getGroup()))
		{
			return;
		}
		String key = event.getKey();
		if ("refreshIntervalMinutes".equals(key))
		{
			reschedulePricePolling(Math.max(5, config.refreshIntervalMinutes()) * 60L);
			return;
		}
		if ("alertSellColor".equals(key) || "alertBuyColor".equals(key)
			|| "moverGainColor".equals(key) || "moverLossColor".equals(key))
		{
			bankPriceOverlay.refreshCachedColors();
			return;
		}
		if ("minMoverPercent".equals(key) || "minStackValueGp".equals(key)
			|| "minDailyVolume".equals(key) || "maxQuoteAgeHours".equals(key)
			|| "alertCooldownMinutes".equals(key) || "priceBasis".equals(key)
			|| "highlightAlertsInBank".equals(key) || "highlightMoversInBank".equals(key)
			|| "highlightBuyOnPlaceholders".equals(key) || "showBankHoverTooltip".equals(key))
		{
			recomputeReportAndNotify(false);
		}
	}

	private void refreshAccountStateOnClientThread()
	{
		accountMode = AccountMode.fromVarbit(client.getVarbitValue(VarbitID.IRONMAN));
		long hash = client.getAccountHash();
		if (hash != -1L && hash != activeAccountHash)
		{
			activeAccountHash = hash;
			Map<Integer, Integer> cachedBank = storage.loadBankCache(hash);
			Set<Integer> cachedPlaceholders = storage.loadPlaceholderCache(hash);
			cachedPlaceholders.removeAll(cachedBank.keySet());
			synchronized (stateLock)
			{
				bankCounts = cachedBank.isEmpty()
					? Collections.emptyMap()
					: Collections.unmodifiableMap(new LinkedHashMap<>(cachedBank));
				placeholderIds = cachedPlaceholders.isEmpty()
					? Collections.emptySet()
					: Collections.unmodifiableSet(new HashSet<>(cachedPlaceholders));
			}
			rawPlaceholderIds.clear();
			resolveMetadataAndRecomputeOnClientThread();
		}
		else
		{
			notifyPanelRefresh();
		}
	}

	private void captureBankContainerOnClientThread(ItemContainer bankContainer)
	{
		long hash = client.getAccountHash();
		if (hash != -1L)
		{
			activeAccountHash = hash;
		}
		accountMode = AccountMode.fromVarbit(client.getVarbitValue(VarbitID.IRONMAN));

		Item[] items = bankContainer.getItems();
		Map<Integer, Integer> counts = new LinkedHashMap<>();
		Set<Integer> placeholders = new HashSet<>();
		Set<Integer> seenRawPlaceholders = new HashSet<>();

		if (items != null)
		{
			for (Item item : items)
			{
				if (item == null || item.getId() <= 0)
				{
					continue;
				}
				int rawId = item.getId();
				ItemComposition rawComp = itemManager.getItemComposition(rawId);
				boolean isPlaceholder = (rawComp != null && rawComp.getPlaceholderTemplateId() != -1)
					|| item.getQuantity() <= 0;

				int canonicalId = itemManager.canonicalize(rawId);
				if (canonicalId <= 0)
				{
					continue;
				}
				rawToCanonicalCache.put(rawId, canonicalId);
				cacheItemMetadataOnClientThread(canonicalId);

				if (isPlaceholder)
				{
					seenRawPlaceholders.add(rawId);
					placeholders.add(canonicalId);
				}
				else
				{
					counts.merge(canonicalId, item.getQuantity(), (a, b) -> (int) Math.min(Integer.MAX_VALUE, (long) a + b));
				}
			}
		}

		// Real stacks take precedence if another slot shares the same canonical item ID
		placeholders.removeAll(counts.keySet());

		rawPlaceholderIds.clear();
		rawPlaceholderIds.addAll(seenRawPlaceholders);

		Map<Integer, Integer> snapshot = Collections.unmodifiableMap(counts);
		Set<Integer> placeholderSnapshot = placeholders.isEmpty()
			? Collections.emptySet()
			: Collections.unmodifiableSet(placeholders);
		synchronized (stateLock)
		{
			bankCounts = snapshot;
			placeholderIds = placeholderSnapshot;
		}
		if (activeAccountHash != -1L)
		{
			storage.saveBankCache(activeAccountHash, snapshot);
			storage.savePlaceholderCache(activeAccountHash, placeholderSnapshot);
		}
		recomputeReportAndNotify(true);
	}

	private void resolveMetadataAndRecomputeOnClientThread()
	{
		Set<Integer> neededIds = new HashSet<>();
		synchronized (stateLock)
		{
			neededIds.addAll(bankCounts.keySet());
			for (PriceAlertRule rule : alertRules)
			{
				neededIds.add(rule.getItemId());
			}
		}
		for (int id : neededIds)
		{
			if (!itemNameCache.containsKey(id) || !highAlchCache.containsKey(id))
			{
				cacheItemMetadataOnClientThread(id);
			}
		}
		recomputeReportAndNotify(false);
	}

	private void cacheItemMetadataOnClientThread(int itemId)
	{
		if (itemId <= 0)
		{
			return;
		}
		try
		{
			ItemComposition comp = itemManager.getItemComposition(itemId);
			if (comp != null)
			{
				String name = comp.getName();
				if (name != null && !name.isEmpty() && !"null".equalsIgnoreCase(name))
				{
					itemNameCache.put(itemId, name);
				}
				highAlchCache.put(itemId, Math.max(0, comp.getHaPrice()));
			}
		}
		catch (RuntimeException ex)
		{
			log.debug("Could not resolve metadata for item {}", itemId, ex);
		}
	}

	private void reschedulePricePolling(long initialDelaySeconds)
	{
		if (scheduler == null || scheduler.isShutdown())
		{
			return;
		}
		if (scheduledPoll != null)
		{
			scheduledPoll.cancel(false);
		}
		long periodSeconds = Math.max(5, config.refreshIntervalMinutes()) * 60L;
		scheduledPoll = scheduler.scheduleAtFixedRate(
			() -> fetchWikiPricesBackground(false),
			Math.max(0L, initialDelaySeconds),
			periodSeconds,
			TimeUnit.SECONDS
		);
	}

	public String requestManualRefresh()
	{
		long now = System.currentTimeMillis();
		long elapsed = now - lastManualRefreshEpochMs;
		if (lastManualRefreshEpochMs > 0L && elapsed < MANUAL_REFRESH_COOLDOWN_MS)
		{
			long waitSec = Math.max(1L, (MANUAL_REFRESH_COOLDOWN_MS - elapsed + 999L) / 1000L);
			return "Wait " + waitSec + "s before refreshing again";
		}
		if (fetchInProgress.get())
		{
			return "Refresh already in progress...";
		}
		if (scheduler == null || scheduler.isShutdown())
		{
			return "Poller is not active";
		}
		lastManualRefreshEpochMs = now;
		scheduler.execute(() -> fetchWikiPricesBackground(true));
		return "Refreshing OSRS Wiki prices...";
	}

	private void fetchWikiPricesBackground(boolean manual)
	{
		if (!fetchInProgress.compareAndSet(false, true))
		{
			return;
		}
		notifyPanelRefresh();
		try
		{
			Map<Integer, WikiPriceEntry> fetched = wikiPriceClient.fetchAllPrices();
			if (fetched.isEmpty())
			{
				lastErrorMessage = "OSRS Wiki returned empty price data";
				return;
			}
			synchronized (stateLock)
			{
				wikiPrices = fetched;
			}
			lastPriceUpdateEpochMs = System.currentTimeMillis();
			lastErrorMessage = null;
			recomputeReportAndNotify(true);
			if (manual && panel != null)
			{
				final int count = fetched.size();
				SwingUtilities.invokeLater(() ->
				{
					if (panel != null)
					{
						panel.setStatusMessage("Updated " + String.format(Locale.US, "%,d", count) + " Wiki GE prices", false);
					}
				});
			}
		}
		catch (IOException ex)
		{
			log.warn("Failed to fetch OSRS Wiki prices", ex);
			lastErrorMessage = "Wiki fetch failed (will retry)";
			if (manual && panel != null)
			{
				SwingUtilities.invokeLater(() ->
				{
					if (panel != null)
					{
						panel.setStatusMessage("Wiki price refresh failed — check connection", true);
					}
				});
			}
		}
		finally
		{
			fetchInProgress.set(false);
			notifyPanelRefresh();
		}
	}

	private void recomputeReportAndNotify(boolean allowNotifications)
	{
		Map<Integer, Integer> bankSnapshot;
		Set<Integer> placeholderSnapshot;
		Map<Integer, WikiPriceEntry> priceSnapshot;
		List<PriceAlertRule> ruleSnapshot;

		synchronized (stateLock)
		{
			bankSnapshot = bankCounts;
			placeholderSnapshot = placeholderIds;
			priceSnapshot = wikiPrices;
			ruleSnapshot = new ArrayList<>(alertRules);
		}

		long now = System.currentTimeMillis();
		PriceBasis basis = config.priceBasis() != null ? config.priceBasis() : PriceBasis.WIKI_MID;
		AnalysisParams params = new AnalysisParams(
			Math.max(1, config.minMoverPercent()),
			Math.max(0, config.minStackValueGp()),
			Math.max(0, config.minDailyVolume()),
			Math.max(0, config.maxQuoteAgeHours()) * 3600L,
			Math.max(5, config.alertCooldownMinutes()) * 60_000L,
			now,
			activeSortMode,
			basis
		);

		ItemMetadataLookup lookup = new ItemMetadataLookup()
		{
			@Override
			public String getName(int itemId)
			{
				String cached = itemNameCache.get(itemId);
				if (cached != null)
				{
					return cached;
				}
				return "Item #" + itemId;
			}

			@Override
			public int getHighAlchPrice(int itemId)
			{
				return highAlchCache.getOrDefault(itemId, 0);
			}
		};

		BankMarketReport report = BankMoverAnalyzer.analyze(
			bankSnapshot,
			placeholderSnapshot,
			priceSnapshot,
			ruleSnapshot,
			lookup,
			params
		);
		latestReport = report;

		if (allowNotifications && report.isPricesLoaded())
		{
			List<AlertEvaluation> toFire = new ArrayList<>();
			boolean rulesModified = false;

			synchronized (stateLock)
			{
				for (AlertEvaluation eval : report.getAlertEvaluations())
				{
					if (eval.shouldNotifyNow())
					{
						eval.getRule().setLastTriggeredEpochMs(now);
						toFire.add(eval);
						rulesModified = true;
					}
				}
				if (rulesModified)
				{
					storage.saveAlerts(alertRules);
				}
			}

			if (!toFire.isEmpty())
			{
				dispatchNotifications(toFire);
				// Re-analyze once so inCooldown reflects freshly stamped notifications in the UI
				latestReport = BankMoverAnalyzer.analyze(
					bankSnapshot,
					placeholderSnapshot,
					priceSnapshot,
					ruleSnapshot,
					lookup,
					params
				);
			}
		}

		notifyPanelRefresh();
	}

	private void dispatchNotifications(List<AlertEvaluation> triggered)
	{
		boolean sendChat = config.notifyChat();
		for (AlertEvaluation eval : triggered)
		{
			PriceAlertRule rule = eval.getRule();
			boolean isSell = rule.getCondition() == AlertCondition.SELL_ABOVE;
			String comparator = isSell ? ">=" : "<=";
			String tag = isSell ? "SELL" : "BUY";
			String bankPart = eval.getBankQuantity() > 0
				? " (" + String.format(Locale.US, "%,d", eval.getBankQuantity()) + " banked)"
				: "";

			String plainMsg = String.format(
				Locale.US,
				"GE %s alert: %s is %s gp (target %s %s gp)%s",
				tag,
				rule.getItemName(),
				GpFormat.formatGp(eval.getCurrentPrice()),
				comparator,
				GpFormat.formatGp(rule.getTargetPrice()),
				bankPart
			);

			notifier.notify(config.desktopNotification(), plainMsg);

			if (sendChat && client.getGameState() == GameState.LOGGED_IN)
			{
				String formatted = new ChatMessageBuilder()
					.append(isSell ? CHAT_SELL_COLOR : CHAT_BUY_COLOR, "[GE " + tag + "] ")
					.append(ChatColorType.HIGHLIGHT)
					.append(rule.getItemName())
					.append(ChatColorType.NORMAL)
					.append(" is ")
					.append(ChatColorType.HIGHLIGHT)
					.append(GpFormat.formatGp(eval.getCurrentPrice()) + " gp")
					.append(ChatColorType.NORMAL)
					.append(" (target " + comparator + " " + GpFormat.formatGp(rule.getTargetPrice()) + " gp)" + bankPart)
					.build();

				chatMessageManager.queue(QueuedMessage.builder()
					.type(ChatMessageType.CONSOLE)
					.runeLiteFormattedMessage(formatted)
					.build());
			}
		}
	}

	public PriceAlertRule saveAlert(
		@Nullable String existingId,
		int itemId,
		String itemName,
		AlertCondition condition,
		long targetPrice,
		boolean onlyWhenBanked)
	{
		PriceAlertRule saved;
		synchronized (stateLock)
		{
			PriceAlertRule existing = findRuleLocked(existingId);
			if (existing != null)
			{
				boolean resetCooldown = existing.getCondition() != condition
					|| existing.getTargetPrice() != targetPrice
					|| existing.getItemId() != itemId;
				alertRules.remove(existing);
				saved = new PriceAlertRule(
					existing.getId(),
					itemId,
					itemName,
					condition,
					targetPrice,
					existing.isEnabled(),
					onlyWhenBanked,
					resetCooldown ? 0L : existing.getLastTriggeredEpochMs()
				);
				alertRules.add(saved);
			}
			else
			{
				saved = new PriceAlertRule(
					UUID.randomUUID().toString(),
					itemId,
					itemName,
					condition,
					targetPrice,
					true,
					onlyWhenBanked,
					0L
				);
				alertRules.add(saved);
			}
			storage.saveAlerts(alertRules);
		}

		if (itemName != null && !itemName.trim().isEmpty())
		{
			itemNameCache.putIfAbsent(itemId, itemName.trim());
		}

		clientThread.invokeLater(() ->
		{
			cacheItemMetadataOnClientThread(itemId);
			recomputeReportAndNotify(false);
		});
		return saved;
	}

	public void toggleAlertEnabled(String ruleId)
	{
		synchronized (stateLock)
		{
			PriceAlertRule rule = findRuleLocked(ruleId);
			if (rule == null)
			{
				return;
			}
			rule.setEnabled(!rule.isEnabled());
			storage.saveAlerts(alertRules);
		}
		recomputeReportAndNotify(false);
	}

	public void snoozeAlert(String ruleId)
	{
		synchronized (stateLock)
		{
			PriceAlertRule rule = findRuleLocked(ruleId);
			if (rule == null)
			{
				return;
			}
			rule.setLastTriggeredEpochMs(System.currentTimeMillis());
			storage.saveAlerts(alertRules);
		}
		recomputeReportAndNotify(false);
	}

	public int snoozeAllTriggered()
	{
		BankMarketReport current = latestReport;
		if (current == null || current.getActiveTriggeredAlerts() <= 0)
		{
			return 0;
		}
		long now = System.currentTimeMillis();
		Set<String> triggeredIds = new HashSet<>();
		for (AlertEvaluation eval : current.getAlertEvaluations())
		{
			if (eval.isTriggered() && !eval.isInCooldown())
			{
				triggeredIds.add(eval.getRule().getId());
			}
		}
		if (triggeredIds.isEmpty())
		{
			return 0;
		}
		int count = 0;
		synchronized (stateLock)
		{
			for (PriceAlertRule rule : alertRules)
			{
				if (triggeredIds.contains(rule.getId()))
				{
					rule.setLastTriggeredEpochMs(now);
					count++;
				}
			}
			if (count > 0)
			{
				storage.saveAlerts(alertRules);
			}
		}
		recomputeReportAndNotify(false);
		return count;
	}

	public void deleteAlert(String ruleId)
	{
		synchronized (stateLock)
		{
			PriceAlertRule rule = findRuleLocked(ruleId);
			if (rule == null)
			{
				return;
			}
			alertRules.remove(rule);
			storage.saveAlerts(alertRules);
		}
		recomputeReportAndNotify(false);
	}

	public int clearAllAlerts()
	{
		int removed;
		synchronized (stateLock)
		{
			removed = alertRules.size();
			if (removed == 0)
			{
				return 0;
			}
			alertRules.clear();
			storage.saveAlerts(alertRules);
		}
		recomputeReportAndNotify(false);
		return removed;
	}

	public List<SearchResultItem> searchTradeableItems(String rawQuery)
	{
		if (rawQuery == null)
		{
			return Collections.emptyList();
		}
		String query = rawQuery.trim().toLowerCase(Locale.ROOT);
		if (query.length() < 2)
		{
			return Collections.emptyList();
		}

		List<ItemPrice> matches = itemManager.search(query);
		if (matches == null || matches.isEmpty())
		{
			return Collections.emptyList();
		}

		Map<Integer, WikiPriceEntry> priceSnapshot;
		Map<Integer, Integer> bankSnapshot;
		synchronized (stateLock)
		{
			priceSnapshot = wikiPrices;
			bankSnapshot = bankCounts;
		}

		Map<Integer, SearchResultItem> deduped = new HashMap<>();
		for (ItemPrice ip : matches)
		{
			if (ip == null || ip.getId() <= 0 || ip.getName() == null)
			{
				continue;
			}
			WikiPriceEntry wiki = priceSnapshot.get(ip.getId());
			long livePrice = (wiki != null && wiki.hasValidLatest())
				? wiki.getLatestMid()
				: Math.max(0L, ip.getPrice());
			long vol = wiki != null ? wiki.getVolume24h() : 0L;
			int bankQty = bankSnapshot.getOrDefault(ip.getId(), 0);
			deduped.putIfAbsent(ip.getId(), new SearchResultItem(
				ip.getId(),
				ip.getName(),
				livePrice,
				vol,
				bankQty
			));
		}

		List<SearchResultItem> results = new ArrayList<>(deduped.values());
		results.sort(Comparator
			.comparingInt((SearchResultItem item) -> searchMatchRank(item.getName(), query))
			.thenComparing((SearchResultItem item) -> item.getBankQuantity() > 0, Comparator.reverseOrder())
			.thenComparing(Comparator.comparingLong(SearchResultItem::getVolume24h).reversed())
			.thenComparing(SearchResultItem::getName, String.CASE_INSENSITIVE_ORDER));

		if (results.size() > 15)
		{
			return new ArrayList<>(results.subList(0, 15));
		}
		return results;
	}

	private static int searchMatchRank(String name, String lowerQuery)
	{
		String lowerName = name.toLowerCase(Locale.ROOT);
		if (lowerName.equals(lowerQuery))
		{
			return 0;
		}
		if (lowerName.startsWith(lowerQuery))
		{
			return 1;
		}
		if (lowerName.contains(" " + lowerQuery))
		{
			return 2;
		}
		return 3;
	}

	@Nullable
	private PriceAlertRule findRuleLocked(@Nullable String id)
	{
		if (id == null)
		{
			return null;
		}
		for (PriceAlertRule r : alertRules)
		{
			if (id.equals(r.getId()))
			{
				return r;
			}
		}
		return null;
	}

	private void notifyPanelRefresh()
	{
		BankGePriceAlertsPanel currentPanel = panel;
		if (currentPanel != null)
		{
			SwingUtilities.invokeLater(currentPanel::refreshView);
		}
	}

	public int resolveCanonicalId(int rawItemId)
	{
		return rawToCanonicalCache.getOrDefault(rawItemId, rawItemId);
	}

	public boolean isPlaceholderRawItem(int rawItemId)
	{
		return rawPlaceholderIds.contains(rawItemId);
	}

	public boolean hasPlaceholderInBank(int canonicalItemId)
	{
		synchronized (stateLock)
		{
			return placeholderIds.contains(canonicalItemId);
		}
	}

	@Nullable
	public WikiPriceEntry getWikiPrice(int itemId)
	{
		synchronized (stateLock)
		{
			return wikiPrices.get(itemId);
		}
	}

	public int getBankQuantity(int itemId)
	{
		synchronized (stateLock)
		{
			return bankCounts.getOrDefault(itemId, 0);
		}
	}

	public BankMarketReport getLatestReport()
	{
		return latestReport;
	}

	public AccountMode getAccountMode()
	{
		return accountMode;
	}

	public long getLastPriceUpdateEpochMs()
	{
		return lastPriceUpdateEpochMs;
	}

	@Nullable
	public String getLastErrorMessage()
	{
		return lastErrorMessage;
	}

	public boolean isFetchingPrices()
	{
		return fetchInProgress.get();
	}

	public MoverSortMode getActiveSortMode()
	{
		return activeSortMode;
	}

	public void setActiveSortMode(MoverSortMode mode)
	{
		if (mode == null || mode == activeSortMode)
		{
			return;
		}
		activeSortMode = mode;
		storage.saveSortMode(mode);
		recomputeReportAndNotify(false);
	}

	public String getActiveMoverFilter()
	{
		return activeMoverFilter;
	}

	public void setActiveMoverFilter(String filter)
	{
		if (filter == null || filter.equals(activeMoverFilter))
		{
			return;
		}
		activeMoverFilter = filter;
		storage.saveMoverFilter(filter);
		notifyPanelRefresh();
	}

	public String getActiveAlertFilter()
	{
		return activeAlertFilter;
	}

	public void setActiveAlertFilter(String filter)
	{
		if (filter == null || filter.equals(activeAlertFilter))
		{
			return;
		}
		activeAlertFilter = filter;
		storage.saveAlertFilter(filter);
		notifyPanelRefresh();
	}

	public int getSavedSelectedTab()
	{
		return savedSelectedTab;
	}

	public void setSavedSelectedTab(int tabIndex)
	{
		int clamped = Math.max(0, Math.min(2, tabIndex));
		savedSelectedTab = clamped;
		storage.saveSelectedTab(clamped);
	}

	public BankGePriceAlertsConfig getConfig()
	{
		return config;
	}
}

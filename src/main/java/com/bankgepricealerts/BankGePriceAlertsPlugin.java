package com.bankgepricealerts;

import com.bankgepricealerts.logic.AlertStorage;
import com.bankgepricealerts.logic.BankMoverAnalyzer;
import com.bankgepricealerts.logic.BankMoverAnalyzer.AlertEvaluation;
import com.bankgepricealerts.logic.BankMoverAnalyzer.AnalysisParams;
import com.bankgepricealerts.logic.BankMoverAnalyzer.BankMarketReport;
import com.bankgepricealerts.logic.BankMoverAnalyzer.ItemMetadataLookup;
import com.bankgepricealerts.logic.BankMoverAnalyzer.MoverSortMode;
import com.bankgepricealerts.logic.GeOfferAnalyzer;
import com.bankgepricealerts.logic.GeOfferAnalyzer.GeOfferEvaluation;
import com.bankgepricealerts.logic.GeOfferAnalyzer.GeOffersReport;
import com.bankgepricealerts.logic.GeTaxCalculator;
import com.bankgepricealerts.logic.GpFormat;
import com.bankgepricealerts.logic.WikiPriceClient;
import com.bankgepricealerts.model.AccountMode;
import com.bankgepricealerts.model.GeOfferSnapshot;
import com.bankgepricealerts.model.GeOfferSnapshot.OfferProgress;
import com.bankgepricealerts.model.GeOfferSnapshot.OfferSide;
import com.bankgepricealerts.model.PriceAlertRule;
import com.bankgepricealerts.model.PriceAlertRule.AlertCondition;
import com.bankgepricealerts.model.PriceBasis;
import com.bankgepricealerts.model.PriceTimeseriesPoint;
import com.bankgepricealerts.model.SparklineRange;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.GrandExchangeOfferChanged;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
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
	description = "Tracks live OSRS Wiki Grand Exchange prices and 24h movers across your bank, monitors active GE offers, highlights targets inside your open bank, and sends optional chat and desktop alerts",
	tags = {"bank", "ge", "grand exchange", "price", "alerts", "wiki", "movers", "profit", "flipping", "watchlist", "overlay"}
)
public class BankGePriceAlertsPlugin extends Plugin
{
	private static final long MANUAL_REFRESH_COOLDOWN_MS = 60_000L;
	private static final long TIMESERIES_TTL_MS = 5L * 60_000L;
	private static final long RELOG_GE_BURST_SUPPRESS_MS = 3_000L;
	private static final int MAX_TIMESERIES_CACHE = 60;
	private static final Color CHAT_SELL_COLOR = new Color(74, 214, 124);
	private static final Color CHAT_BUY_COLOR = new Color(77, 168, 255);
	private static final Color CHAT_WARN_COLOR = new Color(238, 185, 68);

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
	private final Object timeseriesLock = new Object();
	private final Map<Integer, String> itemNameCache = new ConcurrentHashMap<>();
	private final Map<Integer, Integer> highAlchCache = new ConcurrentHashMap<>();
	private final Map<Integer, Integer> rawToCanonicalCache = new ConcurrentHashMap<>();
	private final Set<Integer> rawPlaceholderIds = ConcurrentHashMap.newKeySet();
	private final AtomicBoolean fetchInProgress = new AtomicBoolean(false);

	private final List<PriceAlertRule> alertRules = new ArrayList<>();
	private final Map<Integer, GeOfferSnapshot> geOfferSlots = new LinkedHashMap<>();
	private final Map<String, Long> geUndercutNotifiedMs = new HashMap<>();
	private Map<Integer, Integer> bankCounts = Collections.emptyMap();
	private Set<Integer> placeholderIds = Collections.emptySet();
	private Map<Integer, WikiPriceEntry> wikiPrices = Collections.emptyMap();

	private final Map<String, CachedTimeseries> timeseriesCache = new LinkedHashMap<String, CachedTimeseries>(16, 0.75f, true)
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, CachedTimeseries> eldest)
		{
			return size() > MAX_TIMESERIES_CACHE;
		}
	};
	private final Map<String, List<BiConsumer<List<PriceTimeseriesPoint>, String>>> inFlightTimeseries = new HashMap<>();

	private volatile BankMarketReport latestReport = BankMarketReport.empty();
	private volatile GeOffersReport latestGeReport = GeOffersReport.empty();
	private volatile AccountMode accountMode = AccountMode.STANDARD;
	private volatile long activeAccountHash = -1L;
	private volatile long lastPriceUpdateEpochMs = 0L;
	private volatile long lastManualRefreshEpochMs = 0L;
	private volatile String lastErrorMessage = null;
	private volatile MoverSortMode activeSortMode = MoverSortMode.STACK_GP_DELTA;
	private volatile String activeMoverFilter = "ALL";
	private volatile String activeAlertFilter = "ALL";
	private volatile int savedSelectedTab = 0;
	private volatile boolean running = false;
	private volatile long loggedInAtMs = 0L;
	private final AtomicLong sessionGen = new AtomicLong(0L);

	private volatile ScheduledExecutorService scheduler;
	private volatile ScheduledFuture<?> scheduledPoll;
	private volatile BankGePriceAlertsPanel panel;
	private volatile NavigationButton navButton;

	@Value
	public static class SearchResultItem
	{
		int itemId;
		String name;
		long livePrice;
		long volume24h;
		int bankQuantity;
	}

	@Value
	private static class CachedTimeseries
	{
		long fetchedAtMs;
		List<PriceTimeseriesPoint> points;
	}

	@Provides
	BankGePriceAlertsConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(BankGePriceAlertsConfig.class);
	}

	@Override
	protected void startUp()
	{
		final long startGen = sessionGen.incrementAndGet();
		running = true;
		loggedInAtMs = client.getGameState() == GameState.LOGGED_IN ? System.currentTimeMillis() : 0L;

		synchronized (stateLock)
		{
			alertRules.clear();
			alertRules.addAll(storage.loadAlerts());
			geOfferSlots.clear();
			geUndercutNotifiedMs.clear();
			bankCounts = Collections.emptyMap();
			placeholderIds = Collections.emptySet();
			wikiPrices = Collections.emptyMap();
		}
		synchronized (timeseriesLock)
		{
			timeseriesCache.clear();
			inFlightTimeseries.clear();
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
		latestGeReport = GeOffersReport.empty();

		bankPriceOverlay.refreshCachedColors();
		overlayManager.add(bankPriceOverlay);

		BankGePriceAlertsPanel createdPanel = createPanelOnEdt();
		panel = createdPanel;
		BufferedImage icon = ImageUtil.loadImageResource(getClass(), "icon.png");
		navButton = NavigationButton.builder()
			.tooltip("Bank GE Price Alerts")
			.icon(icon)
			.priority(6)
			.panel(createdPanel)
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
			if (!running || sessionGen.get() != startGen)
			{
				return;
			}
			if (client.getGameState() == GameState.LOGGED_IN)
			{
				refreshGeOffersOnClientThread(false);
				ItemContainer bank = client.getItemContainer(InventoryID.BANK);
				if (bank != null)
				{
					captureBankContainerOnClientThread(bank);
				}
				else
				{
					boolean recomputed = refreshAccountStateOnClientThread();
					if (!recomputed)
					{
						resolveMetadataAndRecomputeOnClientThread();
					}
				}
			}
			else
			{
				resolveMetadataAndRecomputeOnClientThread();
			}
		});
	}

	private BankGePriceAlertsPanel createPanelOnEdt()
	{
		if (SwingUtilities.isEventDispatchThread())
		{
			return new BankGePriceAlertsPanel(this, itemManager);
		}
		CompletableFuture<BankGePriceAlertsPanel> future = new CompletableFuture<>();
		SwingUtilities.invokeLater(() ->
		{
			try
			{
				future.complete(new BankGePriceAlertsPanel(this, itemManager));
			}
			catch (Throwable ex)
			{
				future.completeExceptionally(ex);
			}
		});
		try
		{
			return future.get();
		}
		catch (InterruptedException ex)
		{
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Interrupted while initializing Bank GE Price Alerts panel", ex);
		}
		catch (ExecutionException ex)
		{
			Throwable cause = ex.getCause();
			if (cause instanceof RuntimeException)
			{
				throw (RuntimeException) cause;
			}
			throw new IllegalStateException("Failed to initialize Bank GE Price Alerts panel", cause);
		}
	}

	@Override
	protected void shutDown()
	{
		running = false;
		sessionGen.incrementAndGet();
		wikiPriceClient.cancelActiveRequests();

		ScheduledFuture<?> poll = scheduledPoll;
		scheduledPoll = null;
		if (poll != null)
		{
			poll.cancel(true);
		}
		ScheduledExecutorService exec = scheduler;
		scheduler = null;
		if (exec != null)
		{
			exec.shutdownNow();
		}

		overlayManager.remove(bankPriceOverlay);
		NavigationButton nav = navButton;
		navButton = null;
		if (nav != null)
		{
			clientToolbar.removeNavigation(nav);
		}
		BankGePriceAlertsPanel p = panel;
		panel = null;
		if (p != null)
		{
			if (SwingUtilities.isEventDispatchThread())
			{
				p.dispose();
			}
			else
			{
				SwingUtilities.invokeLater(p::dispose);
			}
		}

		synchronized (stateLock)
		{
			alertRules.clear();
			geOfferSlots.clear();
			geUndercutNotifiedMs.clear();
			bankCounts = Collections.emptyMap();
			placeholderIds = Collections.emptySet();
			wikiPrices = Collections.emptyMap();
		}
		synchronized (timeseriesLock)
		{
			timeseriesCache.clear();
			inFlightTimeseries.clear();
		}
		itemNameCache.clear();
		highAlchCache.clear();
		rawToCanonicalCache.clear();
		rawPlaceholderIds.clear();
		latestReport = BankMarketReport.empty();
		latestGeReport = GeOffersReport.empty();
		activeAccountHash = -1L;
		accountMode = AccountMode.STANDARD;
		loggedInAtMs = 0L;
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
			loggedInAtMs = 0L;
			accountMode = AccountMode.STANDARD;
			synchronized (stateLock)
			{
				geOfferSlots.clear();
				geUndercutNotifiedMs.clear();
				if (hadState)
				{
					bankCounts = Collections.emptyMap();
					placeholderIds = Collections.emptySet();
				}
			}
			latestGeReport = GeOffersReport.empty();
			if (hadState)
			{
				rawPlaceholderIds.clear();
				recomputeReportAndNotify(false);
			}
			else
			{
				notifyPanelRefresh();
			}
		}
		else if (state == GameState.LOGGED_IN)
		{
			loggedInAtMs = System.currentTimeMillis();
			refreshAccountStateOnClientThread();
			refreshGeOffersOnClientThread(false);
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
			refreshGeOffersOnClientThread(false);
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
	public void onGrandExchangeOfferChanged(GrandExchangeOfferChanged event)
	{
		int slot = event.getSlot();
		GrandExchangeOffer offer = event.getOffer();
		GeOfferSnapshot snapshot = toOfferSnapshotOnClientThread(slot, offer);
		synchronized (stateLock)
		{
			if (snapshot == null)
			{
				geOfferSlots.remove(slot);
			}
			else
			{
				geOfferSlots.put(slot, snapshot);
			}
			pruneGeNotifiedLocked();
		}
		boolean allowNotify = loggedInAtMs > 0L
			&& (System.currentTimeMillis() - loggedInAtMs) >= RELOG_GE_BURST_SUPPRESS_MS;
		recomputeGeOffersAndNotify(allowNotify);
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
		int insertIndex = Math.min(1, entries.length);
		client.getMenu().createMenuEntry(insertIndex)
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
		if ("alertCooldownMinutes".equals(key) || "notifyGeUndercuts".equals(key))
		{
			recomputeGeOffersAndNotify(false);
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

	private boolean refreshAccountStateOnClientThread()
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
			return true;
		}
		notifyPanelRefresh();
		return false;
	}

	private void refreshGeOffersOnClientThread(boolean allowNotifications)
	{
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		GrandExchangeOffer[] offers = client.getGrandExchangeOffers();
		Map<Integer, GeOfferSnapshot> rebuilt = new LinkedHashMap<>();
		if (offers != null)
		{
			for (int slot = 0; slot < offers.length; slot++)
			{
				GeOfferSnapshot snapshot = toOfferSnapshotOnClientThread(slot, offers[slot]);
				if (snapshot != null)
				{
					rebuilt.put(slot, snapshot);
				}
			}
		}
		synchronized (stateLock)
		{
			geOfferSlots.clear();
			geOfferSlots.putAll(rebuilt);
			pruneGeNotifiedLocked();
		}
		recomputeGeOffersAndNotify(allowNotifications);
	}

	@Nullable
	private GeOfferSnapshot toOfferSnapshotOnClientThread(int slot, @Nullable GrandExchangeOffer offer)
	{
		if (offer == null || offer.getItemId() <= 0)
		{
			return null;
		}
		GrandExchangeOfferState state = offer.getState();
		if (state == null
			|| state == GrandExchangeOfferState.EMPTY
			|| state == GrandExchangeOfferState.CANCELLED_BUY
			|| state == GrandExchangeOfferState.CANCELLED_SELL)
		{
			return null;
		}

		OfferSide side;
		OfferProgress progress;
		switch (state)
		{
			case BUYING:
				side = OfferSide.BUY;
				progress = OfferProgress.ACTIVE;
				break;
			case BOUGHT:
				side = OfferSide.BUY;
				progress = OfferProgress.COMPLETED;
				break;
			case SELLING:
				side = OfferSide.SELL;
				progress = OfferProgress.ACTIVE;
				break;
			case SOLD:
				side = OfferSide.SELL;
				progress = OfferProgress.COMPLETED;
				break;
			default:
				return null;
		}

		int canonicalId = itemManager.canonicalize(offer.getItemId());
		if (canonicalId <= 0)
		{
			return null;
		}
		cacheItemMetadataOnClientThread(canonicalId);
		String itemName = itemNameCache.getOrDefault(canonicalId, "Item #" + canonicalId);

		return new GeOfferSnapshot(
			slot,
			canonicalId,
			itemName,
			side,
			progress,
			Math.max(0L, offer.getPrice()),
			Math.max(0, offer.getQuantitySold()),
			Math.max(0, offer.getTotalQuantity()),
			Math.max(0L, offer.getSpent())
		);
	}

	private void pruneGeNotifiedLocked()
	{
		if (geUndercutNotifiedMs.isEmpty())
		{
			return;
		}
		Set<String> activeKeys = new HashSet<>(geOfferSlots.size() * 2);
		for (GeOfferSnapshot snap : geOfferSlots.values())
		{
			activeKeys.add(snap.getOfferKey());
		}
		geUndercutNotifiedMs.keySet().retainAll(activeKeys);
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
				if (item == null || item.getId() <= 0 || item.getId() == ItemID.BANK_FILLER)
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
		boolean bankChanged;
		boolean placeholdersChanged;
		synchronized (stateLock)
		{
			bankChanged = !snapshot.equals(bankCounts);
			placeholdersChanged = !placeholderSnapshot.equals(placeholderIds);
			bankCounts = snapshot;
			placeholderIds = placeholderSnapshot;
		}
		if (activeAccountHash != -1L)
		{
			if (bankChanged)
			{
				storage.saveBankCache(activeAccountHash, snapshot);
			}
			if (placeholdersChanged)
			{
				storage.savePlaceholderCache(activeAccountHash, placeholderSnapshot);
			}
		}
		recomputeReportAndNotify(true);
	}

	private void resolveMetadataAndRecomputeOnClientThread()
	{
		Set<Integer> neededIds = new HashSet<>();
		synchronized (stateLock)
		{
			neededIds.addAll(bankCounts.keySet());
			neededIds.addAll(placeholderIds);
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
		ScheduledExecutorService exec = scheduler;
		if (!running || exec == null || exec.isShutdown())
		{
			return;
		}
		ScheduledFuture<?> prevPoll = scheduledPoll;
		if (prevPoll != null)
		{
			prevPoll.cancel(false);
		}
		final long pollGen = sessionGen.get();
		long periodSeconds = Math.max(5, config.refreshIntervalMinutes()) * 60L;
		try
		{
			scheduledPoll = exec.scheduleAtFixedRate(
				() -> fetchWikiPricesBackground(false, pollGen),
				Math.max(0L, initialDelaySeconds),
				periodSeconds,
				TimeUnit.SECONDS
			);
		}
		catch (RejectedExecutionException ignored)
		{
			// Shutdown raced with poll scheduling
		}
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
		ScheduledExecutorService exec = scheduler;
		if (!running || exec == null || exec.isShutdown())
		{
			return "Poller is not active";
		}
		final long reqGen = sessionGen.get();
		lastManualRefreshEpochMs = now;
		try
		{
			exec.execute(() -> fetchWikiPricesBackground(true, reqGen));
			return "Refreshing OSRS Wiki prices...";
		}
		catch (RejectedExecutionException ex)
		{
			return "Poller is not active";
		}
	}

	private void fetchWikiPricesBackground(boolean manual, long expectedGen)
	{
		if (!running || sessionGen.get() != expectedGen)
		{
			return;
		}
		if (!fetchInProgress.compareAndSet(false, true))
		{
			return;
		}
		notifyPanelRefresh();
		try
		{
			Map<Integer, WikiPriceEntry> fetched = wikiPriceClient.fetchAllPrices();
			if (!running || sessionGen.get() != expectedGen)
			{
				return;
			}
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
			recomputeGeOffersAndNotify(true);
			if (manual)
			{
				final int count = fetched.size();
				SwingUtilities.invokeLater(() ->
				{
					BankGePriceAlertsPanel p = panel;
					if (running && p != null)
					{
						p.setStatusMessage("Updated " + String.format(Locale.US, "%,d", count) + " Wiki GE prices", false);
					}
				});
			}
		}
		catch (IOException | RuntimeException ex)
		{
			if (!running || sessionGen.get() != expectedGen)
			{
				return;
			}
			log.warn("Failed to fetch OSRS Wiki prices", ex);
			lastErrorMessage = "Wiki fetch failed (will retry)";
			if (manual)
			{
				SwingUtilities.invokeLater(() ->
				{
					BankGePriceAlertsPanel p = panel;
					if (running && p != null)
					{
						p.setStatusMessage("Wiki price refresh failed - check connection", true);
					}
				});
			}
		}
		finally
		{
			fetchInProgress.set(false);
			if (running && sessionGen.get() == expectedGen)
			{
				notifyPanelRefresh();
			}
		}
	}

	public void requestTimeseries(
		int itemId,
		SparklineRange range,
		BiConsumer<List<PriceTimeseriesPoint>, String> callback)
	{
		if (itemId <= 0 || range == null || callback == null)
		{
			return;
		}
		String key = itemId + ":" + range.name();
		long now = System.currentTimeMillis();

		synchronized (timeseriesLock)
		{
			CachedTimeseries cached = timeseriesCache.get(key);
			if (cached != null && (now - cached.getFetchedAtMs()) < TIMESERIES_TTL_MS)
			{
				List<PriceTimeseriesPoint> points = cached.getPoints();
				SwingUtilities.invokeLater(() -> callback.accept(points, null));
				return;
			}
			List<BiConsumer<List<PriceTimeseriesPoint>, String>> waiters = inFlightTimeseries.get(key);
			if (waiters != null)
			{
				waiters.add(callback);
				return;
			}
			waiters = new ArrayList<>();
			waiters.add(callback);
			inFlightTimeseries.put(key, waiters);
		}

		ScheduledExecutorService exec = scheduler;
		if (!running || exec == null || exec.isShutdown())
		{
			deliverTimeseriesResult(key, Collections.emptyList(), "Poller inactive");
			return;
		}

		final long reqGen = sessionGen.get();
		try
		{
			exec.execute(() ->
			{
				try
				{
					List<PriceTimeseriesPoint> pts = wikiPriceClient.fetchTimeseries(
						itemId,
						range,
						System.currentTimeMillis() / 1000L
					);
					if (running && sessionGen.get() == reqGen)
					{
						synchronized (timeseriesLock)
						{
							timeseriesCache.put(key, new CachedTimeseries(System.currentTimeMillis(), pts));
						}
					}
					deliverTimeseriesResult(key, pts, null);
				}
				catch (IOException | RuntimeException ex)
				{
					log.debug("Failed to fetch Wiki timeseries for {} ({})", itemId, range, ex);
					deliverTimeseriesResult(key, Collections.emptyList(), "Trend unavailable");
				}
			});
		}
		catch (RejectedExecutionException ex)
		{
			deliverTimeseriesResult(key, Collections.emptyList(), "Poller inactive");
		}
	}

	private void deliverTimeseriesResult(
		String key,
		List<PriceTimeseriesPoint> points,
		@Nullable String error)
	{
		List<BiConsumer<List<PriceTimeseriesPoint>, String>> callbacks;
		synchronized (timeseriesLock)
		{
			callbacks = inFlightTimeseries.remove(key);
		}
		if (callbacks == null || callbacks.isEmpty())
		{
			return;
		}
		SwingUtilities.invokeLater(() ->
		{
			for (BiConsumer<List<PriceTimeseriesPoint>, String> cb : callbacks)
			{
				cb.accept(points, error);
			}
		});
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

		if (allowNotifications && report.isPricesLoaded() && client.getGameState() == GameState.LOGGED_IN)
		{
			List<AlertEvaluation> toFire = new ArrayList<>();
			long cooldownMs = params.getCooldownMs();

			synchronized (stateLock)
			{
				boolean rulesModified = false;
				for (AlertEvaluation eval : report.getAlertEvaluations())
				{
					if (!eval.shouldNotifyNow())
					{
						continue;
					}
					String ruleId = eval.getRule().getId();
					int idx = findRuleIndexLocked(ruleId);
					if (idx < 0)
					{
						continue;
					}
					PriceAlertRule liveRule = alertRules.get(idx);
					if (!liveRule.isEnabled())
					{
						continue;
					}
					boolean liveCooldown = liveRule.getLastTriggeredEpochMs() > 0L
						&& (now - liveRule.getLastTriggeredEpochMs()) < cooldownMs;
					if (liveCooldown)
					{
						continue;
					}
					int liveQty = bankCounts.getOrDefault(liveRule.getItemId(), 0);
					if (liveRule.isOnlyWhenBanked() && liveQty <= 0)
					{
						continue;
					}
					PriceAlertRule updatedRule = liveRule.withTriggered(now, true);
					alertRules.set(idx, updatedRule);
					toFire.add(new AlertEvaluation(
						updatedRule,
						eval.getCurrentPrice(),
						eval.getLatestHigh(),
						eval.getLatestLow(),
						liveQty,
						eval.isPlaceholderInBank(),
						eval.isConditionMet(),
						true,
						eval.isTriggered(),
						true,
						eval.getDistancePercent(),
						eval.getCurrentChangePercent(),
						eval.isValid24h(),
						eval.isStaleQuoteBlocked(),
						eval.getPriceBasis()
					));
					rulesModified = true;
				}
				if (rulesModified)
				{
					storage.saveAlerts(alertRules);
					ruleSnapshot = new ArrayList<>(alertRules);
					bankSnapshot = bankCounts;
					placeholderSnapshot = placeholderIds;
					priceSnapshot = wikiPrices;
				}
			}

			if (!toFire.isEmpty())
			{
				latestReport = BankMoverAnalyzer.analyze(
					bankSnapshot,
					placeholderSnapshot,
					priceSnapshot,
					ruleSnapshot,
					lookup,
					params
				);
				dispatchNotifications(toFire);
			}
		}

		notifyPanelRefresh();
	}

	private void recomputeGeOffersAndNotify(boolean allowNotifications)
	{
		List<GeOfferSnapshot> offerSnapshot;
		Map<Integer, WikiPriceEntry> priceSnapshot;
		Map<String, Long> notifiedSnapshot;

		synchronized (stateLock)
		{
			offerSnapshot = new ArrayList<>(geOfferSlots.values());
			priceSnapshot = wikiPrices;
			notifiedSnapshot = new HashMap<>(geUndercutNotifiedMs);
		}

		long now = System.currentTimeMillis();
		long cooldownMs = Math.max(5, config.alertCooldownMinutes()) * 60_000L;
		long maxQuoteAgeSec = Math.max(0, config.maxQuoteAgeHours()) * 3600L;
		GeOffersReport report = GeOfferAnalyzer.analyze(
			offerSnapshot,
			priceSnapshot,
			now,
			cooldownMs,
			notifiedSnapshot,
			maxQuoteAgeSec
		);
		latestGeReport = report;

		if (allowNotifications
			&& config.notifyGeUndercuts()
			&& !priceSnapshot.isEmpty()
			&& client.getGameState() == GameState.LOGGED_IN)
		{
			List<GeOfferEvaluation> toNotify = new ArrayList<>();
			synchronized (stateLock)
			{
				for (GeOfferEvaluation eval : report.getEvaluations())
				{
					if (!eval.isShouldNotifyNow())
					{
						continue;
					}
					String key = eval.getOffer().getOfferKey();
					Long prev = geUndercutNotifiedMs.get(key);
					if (prev != null && prev > 0L && (now - prev) < cooldownMs)
					{
						continue;
					}
					geUndercutNotifiedMs.put(key, now);
					toNotify.add(eval);
				}
				notifiedSnapshot = new HashMap<>(geUndercutNotifiedMs);
			}
			if (!toNotify.isEmpty())
			{
				latestGeReport = GeOfferAnalyzer.analyze(
					offerSnapshot,
					priceSnapshot,
					now,
					cooldownMs,
					notifiedSnapshot,
					maxQuoteAgeSec
				);
				dispatchGeUndercutNotifications(toNotify);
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
			AlertCondition cond = rule.getCondition();
			String oneShotSuffix = rule.isOneShot() ? " [one-shot paused]" : "";
			String bankPart = eval.getBankQuantity() > 0
				? " (" + String.format(Locale.US, "%,d", eval.getBankQuantity()) + " banked)"
				: "";

			String plainMsg;
			String chatMsg;

			if (cond.isPercentCondition())
			{
				boolean isUp = cond == AlertCondition.MOVE_UP_PCT;
				String tag = isUp ? "24H UP" : "24H DOWN";
				String comparator = isUp ? ">=" : "<=";
				double signedTarget = isUp ? rule.getTargetPercent() : -rule.getTargetPercent();
				String currentPctTxt = GpFormat.formatSignedPercent(eval.getCurrentChangePercent());
				String targetPctTxt = GpFormat.formatSignedPercent(signedTarget);
				String priceTxt = eval.getCurrentPrice() > 0L
					? " @ " + GpFormat.formatGp(eval.getCurrentPrice()) + " gp"
					: "";

				plainMsg = String.format(
					Locale.US,
					"GE %s alert: %s is %s (target %s %s)%s%s%s",
					tag,
					rule.getItemName(),
					currentPctTxt,
					comparator,
					targetPctTxt,
					priceTxt,
					bankPart,
					oneShotSuffix
				);

				chatMsg = new ChatMessageBuilder()
					.append(isUp ? CHAT_SELL_COLOR : CHAT_BUY_COLOR, "[GE " + tag + "] ")
					.append(ChatColorType.HIGHLIGHT)
					.append(rule.getItemName())
					.append(ChatColorType.NORMAL)
					.append(" is ")
					.append(ChatColorType.HIGHLIGHT)
					.append(currentPctTxt)
					.append(ChatColorType.NORMAL)
					.append(" (target " + comparator + " " + targetPctTxt + ")" + priceTxt + bankPart + oneShotSuffix)
					.build();
			}
			else
			{
				boolean isSell = cond == AlertCondition.SELL_ABOVE;
				String comparator = isSell ? ">=" : "<=";
				String tag = isSell ? "SELL" : "BUY";
				String taxNote = "";
				if (isSell)
				{
					long netUnit = GeTaxCalculator.netSellPerItem(rule.getItemId(), eval.getCurrentPrice());
					if (netUnit > 0L && netUnit < eval.getCurrentPrice())
					{
						taxNote = " [net " + GpFormat.formatGp(netUnit) + " gp]";
					}
				}

				plainMsg = String.format(
					Locale.US,
					"GE %s alert: %s is %s gp (target %s %s gp)%s%s%s",
					tag,
					rule.getItemName(),
					GpFormat.formatGp(eval.getCurrentPrice()),
					comparator,
					GpFormat.formatGp(rule.getTargetPrice()),
					taxNote,
					bankPart,
					oneShotSuffix
				);

				chatMsg = new ChatMessageBuilder()
					.append(isSell ? CHAT_SELL_COLOR : CHAT_BUY_COLOR, "[GE " + tag + "] ")
					.append(ChatColorType.HIGHLIGHT)
					.append(rule.getItemName())
					.append(ChatColorType.NORMAL)
					.append(" is ")
					.append(ChatColorType.HIGHLIGHT)
					.append(GpFormat.formatGp(eval.getCurrentPrice()) + " gp")
					.append(ChatColorType.NORMAL)
					.append(" (target " + comparator + " " + GpFormat.formatGp(rule.getTargetPrice()) + " gp)" + taxNote + bankPart + oneShotSuffix)
					.build();
			}

			notifier.notify(config.desktopNotification(), plainMsg);

			if (sendChat && client.getGameState() == GameState.LOGGED_IN)
			{
				chatMessageManager.queue(QueuedMessage.builder()
					.type(ChatMessageType.CONSOLE)
					.runeLiteFormattedMessage(chatMsg)
					.build());
			}
		}
	}

	private void dispatchGeUndercutNotifications(List<GeOfferEvaluation> flagged)
	{
		boolean sendChat = config.notifyChat();
		for (GeOfferEvaluation eval : flagged)
		{
			GeOfferSnapshot offer = eval.getOffer();
			boolean isSell = offer.getSide() == OfferSide.SELL;
			String statusWord = isSell ? "undercut" : "outbid";
			long refPrice = isSell ? eval.getWikiHigh() : eval.getWikiLow();

			String plainMsg = String.format(
				Locale.US,
				"GE offer %s: %s listed at %s gp (Wiki %s: %s gp, gap %s gp)",
				statusWord,
				offer.getItemName(),
				GpFormat.formatGp(offer.getOfferPrice()),
				isSell ? "instant buy" : "instant sell",
				GpFormat.formatGp(refPrice),
				GpFormat.formatGp(eval.getGapGp())
			);

			notifier.notify(config.desktopNotification(), plainMsg);

			if (sendChat && client.getGameState() == GameState.LOGGED_IN)
			{
				String formatted = new ChatMessageBuilder()
					.append(CHAT_WARN_COLOR, "[GE " + statusWord.toUpperCase(Locale.ROOT) + "] ")
					.append(ChatColorType.HIGHLIGHT)
					.append(offer.getItemName())
					.append(ChatColorType.NORMAL)
					.append(" at " + GpFormat.formatGp(offer.getOfferPrice()) + " gp (Wiki ")
					.append(ChatColorType.HIGHLIGHT)
					.append(GpFormat.formatGp(refPrice) + " gp")
					.append(ChatColorType.NORMAL)
					.append(", gap " + GpFormat.formatGp(eval.getGapGp()) + " gp)")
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
		@Nullable AlertCondition condition,
		long targetPrice,
		double targetPercent,
		boolean onlyWhenBanked,
		boolean oneShot)
	{
		AlertCondition safeCondition = condition != null ? condition : AlertCondition.SELL_ABOVE;
		PriceAlertRule saved;
		synchronized (stateLock)
		{
			PriceAlertRule existing = findRuleLocked(existingId);
			if (existing != null)
			{
				boolean resetCooldown = existing.getCondition() != safeCondition
					|| existing.getItemId() != itemId
					|| (!safeCondition.isPercentCondition() && existing.getTargetPrice() != targetPrice)
					|| (safeCondition.isPercentCondition() && Double.compare(existing.getTargetPercent(), targetPercent) != 0);
				alertRules.remove(existing);
				saved = new PriceAlertRule(
					existing.getId(),
					itemId,
					itemName,
					safeCondition,
					targetPrice,
					targetPercent,
					existing.isEnabled(),
					onlyWhenBanked,
					oneShot,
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
					safeCondition,
					targetPrice,
					targetPercent,
					true,
					onlyWhenBanked,
					oneShot,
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
			if (!running)
			{
				return;
			}
			cacheItemMetadataOnClientThread(itemId);
			recomputeReportAndNotify(false);
		});
		return saved;
	}

	public boolean toggleAlertEnabled(String ruleId)
	{
		boolean newState;
		synchronized (stateLock)
		{
			int idx = findRuleIndexLocked(ruleId);
			if (idx < 0)
			{
				return false;
			}
			PriceAlertRule rule = alertRules.get(idx);
			newState = !rule.isEnabled();
			alertRules.set(idx, rule.withEnabled(newState));
			storage.saveAlerts(alertRules);
		}
		recomputeReportAndNotify(false);
		return newState;
	}

	public void snoozeAlert(String ruleId)
	{
		synchronized (stateLock)
		{
			int idx = findRuleIndexLocked(ruleId);
			if (idx < 0)
			{
				return;
			}
			PriceAlertRule rule = alertRules.get(idx);
			alertRules.set(idx, rule.withTriggered(System.currentTimeMillis(), false));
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
			for (int i = 0; i < alertRules.size(); i++)
			{
				PriceAlertRule rule = alertRules.get(i);
				if (triggeredIds.contains(rule.getId()))
				{
					alertRules.set(i, rule.withTriggered(now, false));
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

	public List<PriceAlertRule> getRulesForItem(int itemId)
	{
		if (itemId <= 0)
		{
			return Collections.emptyList();
		}
		List<PriceAlertRule> matches = new ArrayList<>();
		synchronized (stateLock)
		{
			for (PriceAlertRule rule : alertRules)
			{
				if (rule.getItemId() == itemId)
				{
					matches.add(rule);
				}
			}
		}
		return Collections.unmodifiableList(matches);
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
		int idx = findRuleIndexLocked(id);
		return idx >= 0 ? alertRules.get(idx) : null;
	}

	private int findRuleIndexLocked(@Nullable String id)
	{
		if (id == null)
		{
			return -1;
		}
		for (int i = 0; i < alertRules.size(); i++)
		{
			if (id.equals(alertRules.get(i).getId()))
			{
				return i;
			}
		}
		return -1;
	}

	private void notifyPanelRefresh()
	{
		BankGePriceAlertsPanel currentPanel = panel;
		if (running && currentPanel != null)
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

	public GeOffersReport getLatestGeReport()
	{
		return latestGeReport;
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
		int clamped = Math.max(0, Math.min(3, tabIndex));
		savedSelectedTab = clamped;
		storage.saveSelectedTab(clamped);
	}

	public BankGePriceAlertsConfig getConfig()
	{
		return config;
	}
}

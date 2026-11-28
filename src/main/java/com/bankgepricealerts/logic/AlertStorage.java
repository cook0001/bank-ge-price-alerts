package com.bankgepricealerts.logic;

import com.bankgepricealerts.model.PriceAlertRule;
import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.config.ConfigManager;

@Slf4j
@Singleton
public class AlertStorage
{
	public static final String CONFIG_GROUP = "bankgepricealerts";
	private static final String KEY_ALERTS = "alerts_v1";
	private static final String KEY_BANK_PREFIX = "bank_cache_";
	private static final String KEY_PLACEHOLDERS_PREFIX = "bank_placeholders_";
	private static final String KEY_SELECTED_TAB = "ui_selected_tab";
	private static final String KEY_SORT_MODE = "ui_sort_mode";
	private static final String KEY_MOVER_FILTER = "ui_mover_filter";
	private static final String KEY_ALERT_FILTER = "ui_alert_filter";

	private final ConfigManager configManager;
	private final Gson gson;

	@Inject
	public AlertStorage(ConfigManager configManager, Gson gson)
	{
		this.configManager = configManager;
		this.gson = gson;
	}

	public List<PriceAlertRule> loadAlerts()
	{
		return deserializeAlerts(gson, configManager.getConfiguration(CONFIG_GROUP, KEY_ALERTS));
	}

	public void saveAlerts(List<PriceAlertRule> alerts)
	{
		if (alerts == null || alerts.isEmpty())
		{
			configManager.unsetConfiguration(CONFIG_GROUP, KEY_ALERTS);
			return;
		}
		configManager.setConfiguration(CONFIG_GROUP, KEY_ALERTS, serializeAlerts(gson, alerts));
	}

	public Map<Integer, Integer> loadBankCache(long accountHash)
	{
		if (accountHash == -1L)
		{
			return new LinkedHashMap<>();
		}
		String key = bankCacheKey(accountHash);
		return decodeBankCache(configManager.getConfiguration(CONFIG_GROUP, key));
	}

	public void saveBankCache(long accountHash, Map<Integer, Integer> bankCounts)
	{
		if (accountHash == -1L)
		{
			return;
		}
		String key = bankCacheKey(accountHash);
		if (bankCounts == null || bankCounts.isEmpty())
		{
			configManager.unsetConfiguration(CONFIG_GROUP, key);
			return;
		}
		configManager.setConfiguration(CONFIG_GROUP, key, encodeBankCache(bankCounts));
	}

	public Set<Integer> loadPlaceholderCache(long accountHash)
	{
		if (accountHash == -1L)
		{
			return new LinkedHashSet<>();
		}
		String key = placeholderCacheKey(accountHash);
		return decodeIdSet(configManager.getConfiguration(CONFIG_GROUP, key));
	}

	public void savePlaceholderCache(long accountHash, Set<Integer> placeholderIds)
	{
		if (accountHash == -1L)
		{
			return;
		}
		String key = placeholderCacheKey(accountHash);
		if (placeholderIds == null || placeholderIds.isEmpty())
		{
			configManager.unsetConfiguration(CONFIG_GROUP, key);
			return;
		}
		configManager.setConfiguration(CONFIG_GROUP, key, encodeIdSet(placeholderIds));
	}

	public int loadSelectedTab()
	{
		String raw = configManager.getConfiguration(CONFIG_GROUP, KEY_SELECTED_TAB);
		if (raw == null || raw.trim().isEmpty())
		{
			return 0;
		}
		try
		{
			int idx = Integer.parseInt(raw.trim());
			return idx >= 0 && idx <= 2 ? idx : 0;
		}
		catch (NumberFormatException ex)
		{
			return 0;
		}
	}

	public void saveSelectedTab(int tabIndex)
	{
		configManager.setConfiguration(CONFIG_GROUP, KEY_SELECTED_TAB, Integer.toString(tabIndex));
	}

	public BankMoverAnalyzer.MoverSortMode loadSortMode()
	{
		String raw = configManager.getConfiguration(CONFIG_GROUP, KEY_SORT_MODE);
		if (raw == null || raw.trim().isEmpty())
		{
			return BankMoverAnalyzer.MoverSortMode.STACK_GP_DELTA;
		}
		try
		{
			return BankMoverAnalyzer.MoverSortMode.valueOf(raw.trim());
		}
		catch (IllegalArgumentException ex)
		{
			return BankMoverAnalyzer.MoverSortMode.STACK_GP_DELTA;
		}
	}

	public void saveSortMode(BankMoverAnalyzer.MoverSortMode mode)
	{
		if (mode != null)
		{
			configManager.setConfiguration(CONFIG_GROUP, KEY_SORT_MODE, mode.name());
		}
	}

	public String loadMoverFilter()
	{
		String raw = configManager.getConfiguration(CONFIG_GROUP, KEY_MOVER_FILTER);
		if ("GAINERS".equals(raw) || "LOSERS".equals(raw))
		{
			return raw;
		}
		return "ALL";
	}

	public void saveMoverFilter(String filter)
	{
		if ("GAINERS".equals(filter) || "LOSERS".equals(filter) || "ALL".equals(filter))
		{
			configManager.setConfiguration(CONFIG_GROUP, KEY_MOVER_FILTER, filter);
		}
	}

	public String loadAlertFilter()
	{
		String raw = configManager.getConfiguration(CONFIG_GROUP, KEY_ALERT_FILTER);
		return "TRIGGERED".equals(raw) ? "TRIGGERED" : "ALL";
	}

	public void saveAlertFilter(String filter)
	{
		if ("TRIGGERED".equals(filter) || "ALL".equals(filter))
		{
			configManager.setConfiguration(CONFIG_GROUP, KEY_ALERT_FILTER, filter);
		}
	}

	public static String bankCacheKey(long accountHash)
	{
		return KEY_BANK_PREFIX + Long.toUnsignedString(accountHash);
	}

	public static String placeholderCacheKey(long accountHash)
	{
		return KEY_PLACEHOLDERS_PREFIX + Long.toUnsignedString(accountHash);
	}

	public static String serializeAlerts(Gson gson, List<PriceAlertRule> alerts)
	{
		if (alerts == null || alerts.isEmpty())
		{
			return "[]";
		}
		return gson.toJson(alerts.toArray(new PriceAlertRule[0]));
	}

	public static List<PriceAlertRule> deserializeAlerts(Gson gson, @Nullable String json)
	{
		List<PriceAlertRule> list = new ArrayList<>();
		if (json == null || json.trim().isEmpty())
		{
			return list;
		}
		try
		{
			PriceAlertRule[] arr = gson.fromJson(json, PriceAlertRule[].class);
			if (arr == null)
			{
				return list;
			}
			for (PriceAlertRule r : arr)
			{
				if (r != null && r.getId() != null && !r.getId().trim().isEmpty() && r.getItemId() > 0)
				{
					list.add(r);
				}
			}
		}
		catch (JsonSyntaxException ex)
		{
			log.warn("Ignoring malformed Bank GE Price Alerts JSON", ex);
		}
		return list;
	}

	public static String encodeBankCache(Map<Integer, Integer> bankCounts)
	{
		if (bankCounts == null || bankCounts.isEmpty())
		{
			return "";
		}
		StringBuilder sb = new StringBuilder(bankCounts.size() * 10);
		for (Map.Entry<Integer, Integer> e : bankCounts.entrySet())
		{
			int id = e.getKey() != null ? e.getKey() : 0;
			int qty = e.getValue() != null ? e.getValue() : 0;
			if (id <= 0 || qty <= 0)
			{
				continue;
			}
			if (sb.length() > 0)
			{
				sb.append(',');
			}
			sb.append(id).append(':').append(qty);
		}
		return sb.toString();
	}

	public static Map<Integer, Integer> decodeBankCache(@Nullable String encoded)
	{
		Map<Integer, Integer> map = new LinkedHashMap<>();
		if (encoded == null || encoded.trim().isEmpty())
		{
			return map;
		}
		for (String part : encoded.split(","))
		{
			int sep = part.indexOf(':');
			if (sep <= 0 || sep >= part.length() - 1)
			{
				continue;
			}
			try
			{
				int id = Integer.parseInt(part.substring(0, sep).trim());
				int qty = Integer.parseInt(part.substring(sep + 1).trim());
				if (id > 0 && qty > 0)
				{
					map.put(id, qty);
				}
			}
			catch (NumberFormatException ignored)
			{
				// Skip corrupted entry
			}
		}
		return map;
	}

	public static String encodeIdSet(Set<Integer> ids)
	{
		if (ids == null || ids.isEmpty())
		{
			return "";
		}
		StringBuilder sb = new StringBuilder(ids.size() * 6);
		for (Integer id : ids)
		{
			if (id == null || id <= 0)
			{
				continue;
			}
			if (sb.length() > 0)
			{
				sb.append(',');
			}
			sb.append(id);
		}
		return sb.toString();
	}

	public static Set<Integer> decodeIdSet(@Nullable String encoded)
	{
		Set<Integer> ids = new LinkedHashSet<>();
		if (encoded == null || encoded.trim().isEmpty())
		{
			return ids;
		}
		for (String part : encoded.split(","))
		{
			String trimmed = part.trim();
			if (trimmed.isEmpty())
			{
				continue;
			}
			try
			{
				int id = Integer.parseInt(trimmed);
				if (id > 0)
				{
					ids.add(id);
				}
			}
			catch (NumberFormatException ignored)
			{
				// Skip corrupted entry
			}
		}
		return ids;
	}
}

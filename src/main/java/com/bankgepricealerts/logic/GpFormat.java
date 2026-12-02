package com.bankgepricealerts.logic;

import java.util.Locale;
import javax.annotation.Nullable;

public final class GpFormat
{
	private GpFormat()
	{
	}

	/**
	 * Parses GP inputs including shorthand suffixes such as "680k", "1.5m", "2.2b", or "12,500".
	 * Returns -1L if the input is blank, malformed, or non-positive.
	 */
	public static long parseGp(@Nullable String raw)
	{
		if (raw == null)
		{
			return -1L;
		}
		String cleaned = raw.trim().toLowerCase(Locale.ROOT)
			.replace(",", "")
			.replace("_", "");
		if (cleaned.endsWith("gp"))
		{
			cleaned = cleaned.substring(0, cleaned.length() - 2).trim();
		}
		if (cleaned.isEmpty())
		{
			return -1L;
		}

		double multiplier = 1.0;
		char last = cleaned.charAt(cleaned.length() - 1);
		if (last == 'k')
		{
			multiplier = 1_000.0;
			cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
		}
		else if (last == 'm')
		{
			multiplier = 1_000_000.0;
			cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
		}
		else if (last == 'b')
		{
			multiplier = 1_000_000_000.0;
			cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
		}

		if (cleaned.isEmpty() || !cleaned.matches("^[+]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)$"))
		{
			return -1L;
		}

		try
		{
			double val = Double.parseDouble(cleaned);
			if (!Double.isFinite(val) || val <= 0.0)
			{
				return -1L;
			}
			double scaled = val * multiplier;
			if (!Double.isFinite(scaled) || scaled > 10_000_000_000_000.0)
			{
				return -1L;
			}
			long result = Math.round(scaled);
			return result > 0L ? result : -1L;
		}
		catch (NumberFormatException ex)
		{
			return -1L;
		}
	}

	public static String formatGp(long gp)
	{
		long abs = Math.abs(gp);
		String prefix = gp < 0L ? "-" : "";
		if (abs >= 999_950_000L)
		{
			return String.format(Locale.US, "%s%.2fB", prefix, abs / 1_000_000_000.0);
		}
		if (abs >= 10_000_000L)
		{
			return String.format(Locale.US, "%s%.1fM", prefix, abs / 1_000_000.0);
		}
		if (abs >= 999_950L)
		{
			return String.format(Locale.US, "%s%.2fM", prefix, abs / 1_000_000.0);
		}
		if (abs >= 10_000L)
		{
			return String.format(Locale.US, "%s%.1fk", prefix, abs / 1_000.0);
		}
		return String.format(Locale.US, "%s%,d", prefix, abs);
	}

	public static String formatSignedGp(long gp)
	{
		if (gp > 0L)
		{
			return "+" + formatGp(gp);
		}
		return formatGp(gp);
	}

	public static String formatSignedPercent(double pct)
	{
		if (!Double.isFinite(pct))
		{
			return "0.0%";
		}
		double rounded = Math.round(pct * 10.0) / 10.0;
		if (rounded == 0.0)
		{
			return "0.0%";
		}
		String sign = rounded > 0.0 ? "+" : "";
		return String.format(Locale.US, "%s%.1f%%", sign, rounded);
	}

	public static String formatShortBadgePercent(double pct)
	{
		long rounded = Math.round(pct);
		if (rounded > 0L)
		{
			return "+" + rounded + "%";
		}
		return rounded + "%";
	}
}

package com.bankgepricealerts.model;

import lombok.Value;

@Value
public class WikiPriceEntry
{
	int itemId;
	long latestHigh;
	long latestLow;
	long latestHighTime;
	long latestLowTime;
	long avg24hHigh;
	long avg24hLow;
	long highVolume24h;
	long lowVolume24h;

	public long getLatestMid()
	{
		if (latestHigh > 0L && latestLow > 0L)
		{
			return (latestHigh + latestLow) / 2L;
		}
		if (latestHigh > 0L)
		{
			return latestHigh;
		}
		return Math.max(0L, latestLow);
	}

	public long getAvg24hMid()
	{
		if (avg24hHigh > 0L && avg24hLow > 0L)
		{
			return (avg24hHigh + avg24hLow) / 2L;
		}
		if (avg24hHigh > 0L)
		{
			return avg24hHigh;
		}
		return Math.max(0L, avg24hLow);
	}

	public long getVolume24h()
	{
		return Math.max(0L, highVolume24h) + Math.max(0L, lowVolume24h);
	}

	public boolean hasValidLatest()
	{
		return getLatestMid() > 0L;
	}

	public boolean hasValid24h()
	{
		return getAvg24hMid() > 0L;
	}

	public long getUnitChangeGp()
	{
		long latest = getLatestMid();
		long avg24h = getAvg24hMid();
		if (latest <= 0L || avg24h <= 0L)
		{
			return 0L;
		}
		return latest - avg24h;
	}

	public double getChangePercent()
	{
		long avg24h = getAvg24hMid();
		if (!hasValidLatest() || avg24h <= 0L)
		{
			return 0.0;
		}
		return ((double) getUnitChangeGp() * 100.0) / (double) avg24h;
	}
}

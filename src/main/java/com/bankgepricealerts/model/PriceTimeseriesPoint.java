package com.bankgepricealerts.model;

import lombok.Value;

@Value
public class PriceTimeseriesPoint
{
	long timestampSec;
	long avgHigh;
	long avgLow;
	long highVolume;
	long lowVolume;

	public long getMid()
	{
		if (avgHigh > 0L && avgLow > 0L)
		{
			return (avgHigh + avgLow) / 2L;
		}
		if (avgHigh > 0L)
		{
			return avgHigh;
		}
		return Math.max(0L, avgLow);
	}
}

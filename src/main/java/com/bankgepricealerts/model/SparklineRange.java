package com.bankgepricealerts.model;

import lombok.Getter;

@Getter
public enum SparklineRange
{
	H24("24h", "5m", 24L * 3600L),
	D7("7d", "1h", 7L * 24L * 3600L),
	D30("30d", "6h", 30L * 24L * 3600L);

	private final String label;
	private final String timestep;
	private final long windowSeconds;

	SparklineRange(String label, String timestep, long windowSeconds)
	{
		this.label = label;
		this.timestep = timestep;
		this.windowSeconds = windowSeconds;
	}

	@Override
	public String toString()
	{
		return label;
	}
}

package com.bankgepricealerts.model;

import lombok.Getter;

@Getter
public enum AccountMode
{
	STANDARD("Standard", false),
	IRONMAN("Ironman", true),
	ULTIMATE_IRONMAN("Ultimate Ironman", true),
	HARDCORE_IRONMAN("Hardcore Ironman", true),
	GROUP_IRONMAN("Group Ironman", true),
	HARDCORE_GROUP_IRONMAN("Hardcore GIM", true),
	UNRANKED_GROUP_IRONMAN("Unranked GIM", true);

	private final String displayName;
	private final boolean ironman;

	AccountMode(String displayName, boolean ironman)
	{
		this.displayName = displayName;
		this.ironman = ironman;
	}

	public static AccountMode fromVarbit(int varbitValue)
	{
		switch (varbitValue)
		{
			case 1:
				return IRONMAN;
			case 2:
				return ULTIMATE_IRONMAN;
			case 3:
				return HARDCORE_IRONMAN;
			case 4:
				return GROUP_IRONMAN;
			case 5:
				return HARDCORE_GROUP_IRONMAN;
			case 6:
				return UNRANKED_GROUP_IRONMAN;
			case 0:
			default:
				return STANDARD;
		}
	}
}

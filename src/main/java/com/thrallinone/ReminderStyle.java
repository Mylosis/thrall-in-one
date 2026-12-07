package com.thrallinone;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** How the reminder boxes show: their words, or a row of icon tiles. */
@Getter
@RequiredArgsConstructor
public enum ReminderStyle
{
	WORDS("Words"),
	ICONS("Icons");

	private final String name;

	@Override
	public String toString()
	{
		return name;
	}
}

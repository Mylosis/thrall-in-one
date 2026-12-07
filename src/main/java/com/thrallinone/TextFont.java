package com.thrallinone;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * The font for the reminder boxes or the timer. Game and Game Plain are the
 * game's own pixel fonts, bold and not: sharp at whole multiples of their
 * size, blocky or smeared between. Arial is the system's sans-serif in bold
 * (Arial on Windows, Helvetica on a Mac), drawn smoothed, clean at any size.
 * All three have capitals the same height at the same size
 * ({@link MatchedFonts}).
 */
@Getter
@RequiredArgsConstructor
public enum TextFont
{
	GAME("Game"),
	GAME_PLAIN("Game Plain"),
	ARIAL("Arial");

	private final String name;

	@Override
	public String toString()
	{
		return name;
	}
}

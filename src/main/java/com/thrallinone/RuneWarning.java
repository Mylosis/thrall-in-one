package com.thrallinone;

/**
 * The one casts warning, shown the same way in game (the amber box) and in
 * the sidebar (the triangle, its words, and the dot on the button): fewer
 * casts than Warn Below, with the Book of the Dead on a book thralls can be
 * summoned from (Arceuus, or Lunar with 96 Magic through Spellbook Swap:
 * {@link Spellbooks}). Without those a player isn't using thralls right now, and would
 * be warned about runes they never meant to bring.
 */
enum RuneWarning
{
	NONE,
	LOW,
	OUT;

	/**
	 * @param casts the casts the runes on us pay for, counting a staff or tome in the inventory as worn
	 * ({@link CastsCounter#castsWithCarried}); -1 before it's counted
	 * @param warnBelow the Warn Below setting, or zero if warnings are disabled
	 * @param canSummon with the Book of the Dead, on a book thralls can be summoned from
	 */
	static RuneWarning of(int casts, int warnBelow, boolean canSummon)
	{
		if (!canSummon || casts < 0 || casts >= warnBelow)
		{
			return NONE;
		}
		return casts == 0 ? OUT : LOW;
	}
}

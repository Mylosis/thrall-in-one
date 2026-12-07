package com.thrallinone;

import net.runelite.api.gameval.VarbitID;

/**
 * Which spellbooks a thrall can be summoned from. Pure, so it can be unit-tested.
 *
 * <p>Arceuus, and Lunar through Spellbook Swap (96 Magic): a swap to Arceuus
 * lasts until one spell is cast, so a swapper is back on Lunar whenever the
 * thrall runs out, and is still able to recast. The level is the unboosted
 * one, so a brew's drain mid-fight doesn't bring the warnings back.
 * Ancients and Standard have no swap. The Book of the Dead is checked
 * separately, by the callers.
 */
final class Spellbooks
{
	/** {@link VarbitID#SPELLBOOK} values (no gameval names them). */
	static final int STANDARD = 0;
	static final int ANCIENT = 1;
	static final int LUNAR = 2;
	static final int ARCEUUS = 3;

	/** Spellbook Swap's Magic level (OSRS wiki). */
	static final int SPELLBOOK_SWAP_LEVEL = 96;

	private Spellbooks()
	{
	}

	/**
	 * @param spellbook the {@link VarbitID#SPELLBOOK} value; it reads Arceuus while a swap to it is active
	 * @param realMagic the unboosted Magic level
	 * @return a thrall can be summoned from this book, directly or through Spellbook Swap
	 */
	static boolean canSummonFrom(int spellbook, int realMagic)
	{
		return spellbook == ARCEUUS || spellbook == LUNAR && realMagic >= SPELLBOOK_SWAP_LEVEL;
	}
}

package com.thrallinone;

import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * How many Resurrect spells of a tier the runes you carry pay for. Pure, so
 * it can be unit-tested; {@link ThrallCasts} gathers the items from the client.
 *
 * <p>A combination rune counts towards each of its two runes. That is exact
 * here because no rune item counts as two of the runes one thrall spell needs
 * (each tier needs a single elemental rune, and the aether rune's soul half
 * is never needed).
 */
public final class CastsCounter
{
	private final Set<Rune> free = EnumSet.noneOf(Rune.class);
	private final Map<Rune, Long> have = new EnumMap<>(Rune.class);

	/**
	 * @param carried item ID to quantity, from the inventory and, if a rune pouch is in the inventory, its contents
	 * @param worn the item IDs of worn equipment, for staves and tomes that supply runes
	 */
	CastsCounter(Map<Integer, Integer> carried, Collection<Integer> worn)
	{
		includeEquipment(worn);
		for (Map.Entry<Integer, Integer> item : carried.entrySet())
		{
			Set<Rune> runes = Rune.ITEMS.get(item.getKey());
			if (runes != null && item.getValue() > 0)
			{
				for (Rune rune : runes)
				{
					have.merge(rune, (long) item.getValue(), Long::sum);
				}
			}
		}
	}

	/** Include carried staves and tomes only after counting casts with the current gear. */
	void includeEquipment(Collection<Integer> items)
	{
		for (int itemId : items)
		{
			Set<Rune> runes = Rune.INFINITE.get(itemId);
			if (runes != null)
			{
				free.addAll(runes);
			}
		}
	}

	/** Keep even one cast of the preferred tier. At zero, try the highest usable upgrade. */
	ThrallTier tierToCount(ThrallTier preferred, int realMagic)
	{
		if (preferred == ThrallTier.GREATER || castsLeft(preferred) > 0)
		{
			return preferred;
		}
		if (realMagic >= ThrallTier.GREATER.getMagicLevel() && castsLeft(ThrallTier.GREATER) > 0)
		{
			return ThrallTier.GREATER;
		}
		if (preferred == ThrallTier.LESSER && realMagic >= ThrallTier.SUPERIOR.getMagicLevel()
			&& castsLeft(ThrallTier.SUPERIOR) > 0)
		{
			return ThrallTier.SUPERIOR;
		}
		return preferred;
	}

	public static int castsLeft(ThrallTier tier, Map<Integer, Integer> carried, Collection<Integer> worn)
	{
		return new CastsCounter(carried, worn).castsLeft(tier);
	}

	int castsLeft(ThrallTier tier)
	{
		long casts = Integer.MAX_VALUE;
		for (Map.Entry<Rune, Integer> cost : tier.getRunes().entrySet())
		{
			if (!free.contains(cost.getKey()))
			{
				casts = Math.min(casts, have.getOrDefault(cost.getKey(), 0L) / cost.getValue());
			}
		}
		return (int) casts;
	}

	/**
	 * The casts possible after putting on any staff or tome from the
	 * inventory. The warnings go by this, not by {@link #castsLeft}: with the
	 * fire staff in the inventory the count is 0, but that is "put it on",
	 * not "low on runes".
	 */
	public static int castsWithCarried(ThrallTier tier, Map<Integer, Integer> carried, Collection<Integer> worn)
	{
		CastsCounter counter = new CastsCounter(carried, worn);
		counter.includeEquipment(carried.keySet());
		return counter.castsLeft(tier);
	}
}

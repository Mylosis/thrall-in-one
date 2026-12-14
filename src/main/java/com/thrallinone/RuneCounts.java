package com.thrallinone;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.gameval.InventoryID;

/**
 * Rune counts in the inventory plus the rune pouch, and the runes a thrall
 * cast took. Staves, tomes and combination runes change what actually leaves
 * the inventory, so the cost is measured rather than taken from the spell:
 * whatever the cast's runes (or runes that stand in for them, from
 * {@link Rune#ITEMS}) dropped by.
 */
final class RuneCounts
{
	private RuneCounts()
	{
	}

	/**
	 * Every item in the inventory plus the runes in the rune pouch, by item
	 * id. The pouch counts even while it's in the bank: only the drop across
	 * a cast matters here, and a banked pouch doesn't change.
	 */
	static Map<Integer, Integer> read(Client client)
	{
		Map<Integer, Integer> counts = new HashMap<>();
		ItemContainer inventory = client.getItemContainer(InventoryID.INV);
		if (inventory != null)
		{
			for (Item item : inventory.getItems())
			{
				if (item.getId() >= 0 && item.getQuantity() > 0)
				{
					counts.merge(item.getId(), item.getQuantity(), Integer::sum);
				}
			}
		}
		RunePouch.addContents(client, counts);
		return counts;
	}

	/** Runes a worn staff or tome can supply, so a cast may take none of them. */
	private static final Set<Rune> STAFF_RUNES = EnumSet.of(Rune.AIR, Rune.WATER, Rune.EARTH, Rune.FIRE);

	/**
	 * The tier a cast of ours was, from the runes that left: each tier's
	 * runes, its elemental rune aside (a staff or tome may pay for that),
	 * dropped by at least what the spell needs. That leaves mind for lesser,
	 * death for superior and blood for greater, with a cosmic for each. Null
	 * when no tier or more than one fits, as when another spell in the same
	 * ticks used death and blood runes too, or the runes went to the bank.
	 */
	@Nullable
	static ThrallTier tierCast(Map<Integer, Integer> before, Map<Integer, Integer> after)
	{
		return tierCast(before, after, null);
	}

	/** Check the spell first. Only a clear payment for a different tier can override it. */
	@Nullable
	static ThrallTier tierCast(Map<Integer, Integer> before, Map<Integer, Integer> after, @Nullable ThrallTier spell)
	{
		if (spell != null && paidFor(spell, before, after))
		{
			return spell;
		}
		ThrallTier found = null;
		for (ThrallTier tier : ThrallTier.values())
		{
			if (tier != spell && paidFor(tier, before, after))
			{
				if (found != null)
				{
					return spell;
				}
				found = tier;
			}
		}
		return found != null ? found : spell;
	}

	private static boolean paidFor(ThrallTier tier, Map<Integer, Integer> before, Map<Integer, Integer> after)
	{
		for (Map.Entry<Rune, Integer> rune : tier.getRunes().entrySet())
		{
			if (STAFF_RUNES.contains(rune.getKey()))
			{
				continue;
			}
			int drop = 0;
			for (int item : Rune.itemsFor(rune.getKey()))
			{
				drop += Math.max(0, before.getOrDefault(item, 0) - after.getOrDefault(item, 0));
			}
			if (drop < rune.getValue())
			{
				return false;
			}
		}
		return true;
	}

	/**
	 * The runes a cast of this tier took: the drop in each rune the spell
	 * uses (or one that stands in for it), never more than the spell needs,
	 * so another spell cast around the same tick isn't counted.
	 */
	static Map<Integer, Integer> usedByCast(ThrallTier tier, Map<Integer, Integer> before, Map<Integer, Integer> after)
	{
		Map<Integer, Integer> used = new HashMap<>();
		for (Map.Entry<Rune, Integer> rune : tier.getRunes().entrySet())
		{
			int left = rune.getValue();
			for (int item : Rune.itemsFor(rune.getKey()))
			{
				// Less whatever an earlier rune of this cast already took from it.
				int drop = before.getOrDefault(item, 0) - after.getOrDefault(item, 0) - used.getOrDefault(item, 0);
				int taken = Math.min(drop, left);
				if (taken > 0)
				{
					used.merge(item, taken, Integer::sum);
					left -= taken;
				}
			}
		}
		return used;
	}
}

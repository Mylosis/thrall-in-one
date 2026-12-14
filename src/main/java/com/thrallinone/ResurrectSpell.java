package com.thrallinone;

import com.google.common.collect.ImmutableMap;
import java.util.Map;
import javax.annotation.Nullable;
import lombok.Getter;
import net.runelite.api.gameval.InterfaceID.MagicSpellbook;

/** The local spell, independent of which NPC was claimed. */
enum ResurrectSpell
{
	LESSER_GHOST(0, MagicSpellbook.RESURRECT_LESSER_GHOST, ThrallType.MAGIC, ThrallTier.LESSER),
	LESSER_SKELETON(1, MagicSpellbook.RESURRECT_LESSER_SKELETON, ThrallType.RANGED, ThrallTier.LESSER),
	LESSER_ZOMBIE(2, MagicSpellbook.RESURRECT_LESSER_ZOMBIE, ThrallType.MELEE, ThrallTier.LESSER),
	SUPERIOR_GHOST(3, MagicSpellbook.RESURRECT_SUPERIOR_GHOST, ThrallType.MAGIC, ThrallTier.SUPERIOR),
	SUPERIOR_SKELETON(4, MagicSpellbook.RESURRECT_SUPERIOR_SKELETON, ThrallType.RANGED, ThrallTier.SUPERIOR),
	SUPERIOR_ZOMBIE(5, MagicSpellbook.RESURRECT_SUPERIOR_ZOMBIE, ThrallType.MELEE, ThrallTier.SUPERIOR),
	GREATER_GHOST(6, MagicSpellbook.RESURRECT_GREATER_GHOST, ThrallType.MAGIC, ThrallTier.GREATER),
	GREATER_SKELETON(7, MagicSpellbook.RESURRECT_GREATER_SKELETON, ThrallType.RANGED, ThrallTier.GREATER),
	GREATER_ZOMBIE(8, MagicSpellbook.RESURRECT_GREATER_ZOMBIE, ThrallType.MELEE, ThrallTier.GREATER);

	private static final Map<Integer, ResurrectSpell> WIDGETS;
	private static final Map<Integer, ResurrectSpell> USED;

	static
	{
		ImmutableMap.Builder<Integer, ResurrectSpell> widgets = ImmutableMap.builder();
		ImmutableMap.Builder<Integer, ResurrectSpell> used = ImmutableMap.builder();
		for (ResurrectSpell spell : values())
		{
			widgets.put(spell.widget, spell);
			used.put(spell.value, spell);
		}
		WIDGETS = widgets.build();
		USED = used.build();
	}

	private final int value;
	private final int widget;
	@Getter
	private final ThrallType type;
	@Getter
	private final ThrallTier tier;

	ResurrectSpell(int value, int widget, ThrallType type, ThrallTier tier)
	{
		this.value = value;
		this.widget = widget;
		this.type = type;
		this.tier = tier;
	}

	@Nullable
	static ResurrectSpell clicked(int widget)
	{
		return WIDGETS.get(widget);
	}

	/** A recorded click must agree. Zero needs a Lesser Ghost click because it is also the login default. */
	@Nullable
	static ResurrectSpell used(int value, @Nullable ResurrectSpell click)
	{
		ResurrectSpell spell = USED.get(value);
		if (click != null)
		{
			return click == spell ? spell : null;
		}
		return value == 0 ? null : spell;
	}
}

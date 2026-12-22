package com.thrallinone;

import javax.annotation.Nullable;
import lombok.Getter;

/**
 * Our latest Resurrect cast, from the signs our player shows. The cast
 * graphic is the main one, as it also gives the thrall's type. Another
 * graphic on us can hide it, though: the teleport graphic on arriving in a
 * room of The Fractured Archive, or a boss's hit landing as we cast. The
 * Resurrect animation can still identify a cast. A Venator bow shot in the
 * same tick hides both, leaving the cooldown ({@link #cooldown}). Read the
 * spell used at spawn, when it can fill in a missing type without creating
 * another cast.
 */
final class OwnCast
{
	/** The resurrect cooldown is longer than this, so a sign seen again sooner is the same cast. */
	static final int SAME_CAST_TICKS = 10;
	/** A Resurrect spell clicked this many ticks before the cast animation is the spell it cast. */
	static final int CLICK_TO_CAST_TICKS = 5;

	/** Tick of our latest cast, or -1. */
	@Getter
	private int tick = -1;
	/** Type from the graphic, the spell used at spawn or a recent click. */
	@Getter
	@Nullable
	private ThrallType type;
	/** The latest cast was seen without its graphic, so far. */
	private boolean fromAnimation;

	private int clickTick = -1;
	@Nullable
	private ResurrectSpell click;
	/** Snapshot at cast time. A second click during cooldown belongs to a different attempt. */
	@Nullable
	private ResurrectSpell castClick;
	@Getter
	private boolean sampled;
	@Getter
	@Nullable
	private ThrallTier tier;

	void clicked(int tick, ResurrectSpell spell)
	{
		clickTick = tick;
		click = spell;
	}

	private void start(int tick)
	{
		this.tick = tick;
		castClick = clickTick >= 0 && tick >= clickTick && tick - clickTick <= CLICK_TO_CAST_TICKS ? click : null;
		sampled = false;
		tier = null;
	}

	/** A stale spell must not override the graphic or a recent spell choice. */
	@Nullable
	ResurrectSpell spellUsed(int value)
	{
		ResurrectSpell spell = ResurrectSpell.used(value, castClick);
		// With only an animation, the first sample may still describe the previous cast.
		// ResurrectSpell.used already requires an exact match to any recorded click.
		return spell != null && (fromAnimation || type == spell.getType()) ? spell : null;
	}

	void sampleSpawn(int value)
	{
		sampled = true;
		ResurrectSpell spell = spellUsed(value);
		if (spell != null)
		{
			type = spell.getType();
			tier = spell.getTier();
		}
	}

	void settle(@Nullable ResurrectSpell spell, @Nullable ThrallTier tier)
	{
		if (spell != null)
		{
			type = spell.getType();
		}
		this.tier = tier;
	}

	/**
	 * Our player shows the cast graphic for this type. True if it is a new
	 * cast, or gives the type of one seen only by its animation (the tick
	 * stays the animation's, so the cast isn't counted twice).
	 */
	boolean graphic(int tick, ThrallType type)
	{
		if (this.tick >= 0 && tick - this.tick >= 0 && tick - this.tick < SAME_CAST_TICKS)
		{
			if (fromAnimation)
			{
				fromAnimation = false;
				boolean typeLearned = this.type != type;
				if (typeLearned)
				{
					tier = null;
				}
				this.type = type;
				return typeLearned;
			}
			if (type == this.type)
			{
				// The same cast's graphic, seen again as another graphic changed
				// on us; moving the cast tick would widen the claim window.
				return false;
			}
		}
		start(tick);
		this.type = type;
		fromAnimation = false;
		return true;
	}

	/**
	 * Our player starts the Resurrect cast animation. True if it is a cast not
	 * already seen by its graphic: its type is the spell clicked just before,
	 * or unknown.
	 */
	boolean animation(int tick)
	{
		if (this.tick >= 0 && tick - this.tick >= 0 && tick - this.tick < SAME_CAST_TICKS)
		{
			return false;
		}
		start(tick);
		type = castClick == null ? null : castClick.getType();
		fromAnimation = true;
		return true;
	}

	/**
	 * Our resurrect cooldown started as this type of thrall spawned. True if
	 * it is a cast that showed neither sign: only for the spell clicked just
	 * before, so a teammate's thrall can't stand in for ours.
	 */
	boolean cooldown(int tick, ThrallType spawned)
	{
		if (click == null || click.getType() != spawned || clickTick < 0
			|| tick < clickTick || tick - clickTick > CLICK_TO_CAST_TICKS)
		{
			return false;
		}
		return animation(tick);
	}

	/** The latest cast was seen without its graphic. */
	boolean isFromAnimation()
	{
		return fromAnimation;
	}

	void reset()
	{
		tick = -1;
		type = null;
		fromAnimation = false;
		clickTick = -1;
		click = null;
		castClick = null;
		sampled = false;
		tier = null;
	}
}

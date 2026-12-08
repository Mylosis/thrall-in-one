package com.thrallinone;

import javax.annotation.Nullable;
import lombok.Getter;

/**
 * Our latest Resurrect cast, from the signs our player shows. The cast
 * graphic is the main one, as it also gives the thrall's type. Another
 * graphic on us can hide it, though: the teleport graphic on arriving in a
 * room of The Fractured Archive, or a boss's hit landing as we cast. The
 * Resurrect cast animation still plays then, so it counts as the cast, with
 * its type taken from the Resurrect spell just clicked. Ticks are passed in,
 * so the rules can be unit tested without the client.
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
	/** The type our latest cast raised, or null when it isn't known. */
	@Getter
	@Nullable
	private ThrallType type;
	/** The latest cast was seen by its animation alone, so far. */
	private boolean fromAnimation;

	private int clickTick = -1;
	@Nullable
	private ThrallType clickType;

	/** We clicked the Resurrect spell for this type. */
	void clicked(int tick, ThrallType type)
	{
		clickTick = tick;
		clickType = type;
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
		this.tick = tick;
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
		boolean clickedJustBefore = clickTick >= 0 && tick - clickTick >= 0 && tick - clickTick <= CLICK_TO_CAST_TICKS;
		this.tick = tick;
		type = clickedJustBefore ? clickType : null;
		fromAnimation = true;
		return true;
	}

	/** The latest cast was seen by its animation alone. */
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
		clickType = null;
	}
}

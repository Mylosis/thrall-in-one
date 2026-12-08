package com.thrallinone;

import javax.annotation.Nullable;
import lombok.Getter;

/**
 * Whether our thrall is stranded in another Ocellus quadrant. Landing in a
 * quadrant (the first one seen too) with ours in another strands it until we
 * cast or it turns up beside us. Client-free, for unit tests.
 */
final class QuadrantWatch
{
	/** Our quadrant as last seen, or null before we've been seen in one. */
	@Getter
	@Nullable
	private OcellusQuadrant ours;
	/** Tick we last landed away from our thrall, or -1 while it's with us. */
	@Getter
	private int strandedTick = -1;

	/**
	 * Once a tick in phases 3 and 4, with our quadrant (null near the lines,
	 * keeping the last one) and our thrall's (null if none is out). True on a
	 * landing that leaves our thrall behind.
	 */
	boolean tick(int tick, @Nullable OcellusQuadrant here, @Nullable OcellusQuadrant thrall)
	{
		if (here != null && here != ours)
		{
			ours = here;
			// With none out there's nothing to strand: the usual expiry reminder covers it.
			if (thrall == null || thrall == here)
			{
				strandedTick = -1;
				return false;
			}
			strandedTick = tick;
			return true;
		}
		// A thrall of ours beside us (a new one) isn't stranded.
		if (strandedTick >= 0 && thrall != null && thrall == ours)
		{
			strandedTick = -1;
		}
		return false;
	}

	/** A cast after landing ends it. */
	void cast(int castTick)
	{
		if (strandedTick >= 0 && castTick >= strandedTick)
		{
			strandedTick = -1;
		}
	}

	boolean isStranded()
	{
		return strandedTick >= 0;
	}

	void reset()
	{
		ours = null;
		strandedTick = -1;
	}
}

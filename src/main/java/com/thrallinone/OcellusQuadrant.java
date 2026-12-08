package com.thrallinone;

import javax.annotation.Nullable;

/**
 * The four corner quadrants of Ocellus's arena, by template coordinates. In
 * phases 3 and 4 the team jumps between them and a thrall can't follow.
 */
enum OcellusQuadrant
{
	NE,
	NW,
	SW,
	SE;

	/** Ocellus's arena: the template region of his room. */
	static final int REGION = 16472;
	/** Where the lines between the quadrants cross: x 31, y 41 within the region. */
	static final int CENTRE_X = 64 * 64 + 31;
	static final int CENTRE_Y = 88 * 64 + 41;
	/** Tiles from either line that count as no quadrant: the jump rocks sit on the lines. */
	static final int DEAD_ZONE = 2;

	/** Our quadrant, or null on or near the lines between quadrants. */
	@Nullable
	static OcellusQuadrant of(int x, int y)
	{
		int dx = x - CENTRE_X;
		int dy = y - CENTRE_Y;
		if (Math.abs(dx) < DEAD_ZONE || Math.abs(dy) < DEAD_ZONE)
		{
			return null;
		}
		return nearest(x, y);
	}

	/** The nearest quadrant, with no gap between them (for our thrall, which stays put). */
	static OcellusQuadrant nearest(int x, int y)
	{
		boolean east = x >= CENTRE_X;
		boolean north = y >= CENTRE_Y;
		if (north)
		{
			return east ? NE : NW;
		}
		return east ? SE : SW;
	}
}

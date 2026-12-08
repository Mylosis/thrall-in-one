package com.thrallinone;

import net.runelite.api.CollisionDataFlag;

/**
 * Whether one scene tile can walk to another over the collision map.
 * Cardinal steps only: a diagonal step needs both its cardinal steps free,
 * so diagonals reach no extra tile.
 */
final class Reach
{
	private static final int FULL = CollisionDataFlag.BLOCK_MOVEMENT_FULL;

	private Reach()
	{
	}

	/**
	 * @param flags one plane's collision flags, [x][y] in scene coordinates
	 * @return whether a 1-tile walker at (sx, sy) can reach (tx, ty); false if either is outside the map
	 */
	static boolean reachable(int[][] flags, int sx, int sy, int tx, int ty)
	{
		int w = flags.length;
		int h = w == 0 ? 0 : flags[0].length;
		if (!inside(sx, sy, w, h) || !inside(tx, ty, w, h))
		{
			return false;
		}
		boolean[] seen = new boolean[w * h];
		int[] queue = new int[w * h];
		int head = 0;
		int tail = 0;
		queue[tail++] = sx * h + sy;
		seen[sx * h + sy] = true;
		while (head < tail)
		{
			int cell = queue[head++];
			if (cell == tx * h + ty)
			{
				return true;
			}
			int x = cell / h;
			int y = cell % h;
			// The destination mustn't be blocked, nor walled on the side we enter from.
			tail = step(flags, seen, queue, tail, x + 1, y, CollisionDataFlag.BLOCK_MOVEMENT_WEST, w, h);
			tail = step(flags, seen, queue, tail, x - 1, y, CollisionDataFlag.BLOCK_MOVEMENT_EAST, w, h);
			tail = step(flags, seen, queue, tail, x, y + 1, CollisionDataFlag.BLOCK_MOVEMENT_SOUTH, w, h);
			tail = step(flags, seen, queue, tail, x, y - 1, CollisionDataFlag.BLOCK_MOVEMENT_NORTH, w, h);
		}
		return false;
	}

	private static int step(int[][] flags, boolean[] seen, int[] queue, int tail, int x, int y, int side, int w, int h)
	{
		if (!inside(x, y, w, h) || seen[x * h + y] || (flags[x][y] & (FULL | side)) != 0)
		{
			return tail;
		}
		seen[x * h + y] = true;
		queue[tail] = x * h + y;
		return tail + 1;
	}

	private static boolean inside(int x, int y, int w, int h)
	{
		return x >= 0 && y >= 0 && x < w && y < h;
	}
}

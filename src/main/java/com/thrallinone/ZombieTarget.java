package com.thrallinone;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.function.Predicate;
import javax.annotation.Nullable;

/**
 * Who a zombified thrall is attacking. It never reports a target, and it
 * doesn't follow our target straight away: it switches once our first hit
 * lands on the new one. That includes a first hit landing in the very tick
 * the zombie swings: it swings at the new target then. So its attack is
 * expected on the NPC our last hit landed on, up to and including the
 * attack's tick.
 *
 * <p>Recoil and Vengeance don't move it. They land on whatever hit us, a
 * tick later, as ordinary hitsplats of ours, so they're told apart by their
 * size ({@link #reflects}). Our own current target can't filter them: it
 * often reads as nobody while our hits are still landing.
 *
 * <p>Pure, so it can be unit-tested.
 *
 * @param <T> the NPC type ({@code Actor} in the plugin)
 */
final class ZombieTarget<T>
{
	/** Hits kept: a zombie hit is matched at most a couple of ticks after its attack. */
	private static final int KEPT = 16;

	/** Our recent hits, newest first. */
	private final Deque<Hit<T>> hits = new ArrayDeque<>();

	/**
	 * Whether a hit of ours a tick after we took {@code taken} is the size of
	 * the recoil (a tenth of it plus one) or Vengeance (three quarters of it)
	 * that hit sends back: 6 taken, then 4 (Vengeance) and 1 (recoil).
	 */
	static boolean reflects(int hit, int taken)
	{
		return taken > 0 && (hit == taken / 10 + 1 || hit == taken * 3 / 4);
	}

	/** One of our own hits (not the thrall's) landed on {@code target}. */
	void ownHit(T target, int tick)
	{
		hits.addFirst(new Hit<>(target, tick));
		if (hits.size() > KEPT)
		{
			hits.removeLast();
		}
	}

	/** The NPC our last hit up to and including {@code tick} landed on, or null. */
	@Nullable
	T lastHitUpTo(int tick)
	{
		for (Hit<T> hit : hits)
		{
			if (hit.tick <= tick)
			{
				return hit.target;
			}
		}
		return null;
	}

	/**
	 * The NPC a zombie attack made on {@code tick} is aimed at: the one our
	 * last hit up to that tick landed on, while it's still there to hit; else
	 * our current target; else the last NPC we attacked.
	 *
	 * @param usable false for an NPC that died
	 */
	@Nullable
	T pick(int tick, @Nullable T current, @Nullable T lastAttacked, Predicate<T> usable)
	{
		T hit = lastHitUpTo(tick);
		if (hit != null && usable.test(hit))
		{
			return hit;
		}
		return current != null ? current : lastAttacked;
	}

	/** The NPC left the scene: it can't be the zombie's target any more. */
	void forget(T npc)
	{
		for (Iterator<Hit<T>> it = hits.iterator(); it.hasNext(); )
		{
			if (it.next().target == npc)
			{
				it.remove();
			}
		}
	}

	void reset()
	{
		hits.clear();
	}

	private static final class Hit<T>
	{
		final T target;
		final int tick;

		Hit(T target, int tick)
		{
			this.target = target;
			this.tick = tick;
		}
	}
}

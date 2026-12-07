package com.thrallinone;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;

/**
 * Developer mode's Simulate Thrall: a pretend countdown for testing the timer's
 * look (Font, Text Size, Color, Warn At, Warning Color) without summoning.
 * The timer draws it above your own character while no real thrall of yours
 * is counting down. It is never a thrall to the rest of the plugin: tracking,
 * fights, records, reminders and Recast Guard don't see it, and it sends
 * nothing to the game. Players can't turn it on: it does nothing outside
 * developer mode, and only the sidebar's Dev Tools box (developer mode only)
 * calls it.
 *
 * <p>It runs on game ticks, one full cast at 99 Magic (59s down to 0s), then a
 * short gap as if the thrall went, then again, until turned off.
 */
@Singleton
class SimulatedThrall
{
	/** A full cast at 99 Magic: shown as 59s. */
	static final int LENGTH_TICKS = 99;
	/** Ticks with no timer between loops, as when a thrall goes. */
	static final int GAP_TICKS = 3;
	/** Skip to Warning puts the countdown this many seconds before Warn At. */
	static final int LEAD_SECONDS = 3;

	private final boolean developerMode;

	private volatile boolean on;
	/** The game tick the current loop started on. */
	private volatile int startTick;

	@Inject
	SimulatedThrall(@Named("developerMode") boolean developerMode)
	{
		this.developerMode = developerMode;
	}

	/** Start (or restart) the countdown at 59s. Any thread; ignored outside developer mode. */
	void start(int tick)
	{
		if (developerMode)
		{
			startTick = tick;
			on = true;
		}
	}

	void stop()
	{
		on = false;
	}

	boolean isOn()
	{
		return on;
	}

	/**
	 * Jump to a few seconds before the timer turns the warning color, starting
	 * the countdown if it's off.
	 */
	void skipToWarning(int tick, int warnSeconds)
	{
		start(tick - (LENGTH_TICKS - warningLeadTicks(warnSeconds)));
	}

	/** Ticks left of the pretend thrall at this tick, or -1 when off or between loops. */
	int remainingTicks(int tick)
	{
		if (!on)
		{
			return -1;
		}
		if (tick < startTick)
		{
			// The tick count went back (a new login): start over from now, rather than wait for it to catch up.
			startTick = tick;
		}
		return remaining(startTick, tick);
	}

	/** Ticks left at {@code tick} of a loop started at {@code startTick}: 99 down to 0, then -1 for the gap. */
	static int remaining(int startTick, int tick)
	{
		int elapsed = tick - startTick;
		if (elapsed < 0)
		{
			// The tick count went back (a new login): start over.
			return LENGTH_TICKS;
		}
		int phase = elapsed % (LENGTH_TICKS + 1 + GAP_TICKS);
		return phase <= LENGTH_TICKS ? LENGTH_TICKS - phase : -1;
	}

	/**
	 * Ticks left to start from so the timer shows {@link #LEAD_SECONDS} more than
	 * Warn At: the last tick before it would turn the warning color, plus the lead.
	 * Never more than a full loop.
	 */
	static int warningLeadTicks(int warnSeconds)
	{
		// The most ticks that still show warnSeconds + LEAD_SECONDS, as ThrallTimer.seconds
		// rounds them: (ticks * 6 + 5) / 10.
		int ticks = ((warnSeconds + LEAD_SECONDS) * 10 + 4) / 6;
		return Math.min(LENGTH_TICKS, ticks);
	}
}

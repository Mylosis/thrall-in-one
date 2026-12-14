package com.thrallinone;

import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Skill;
import net.runelite.api.WorldView;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;

/**
 * Time left on our thrall. A thrall lasts one tick per boosted Magic level,
 * twice that once the Master combat achievement rewards are claimed (OSRS
 * wiki, "Thrall"). Measured in game, the resurrection varbit turns on about
 * five ticks after the cast and clears one tick short of the level in ticks
 * later. Use the Magic level at spawn even if it changes before the varbit
 * turns on, or the varbit stays on through a replacement summon.
 * The varbit clearing ends it exactly, whatever the estimate said.
 *
 * <p>When the plugin starts with a thrall already out, the varbit change was
 * missed. So each countdown is saved to the RuneLite profile as its expiry on
 * the map clock (a server tick counter, varp 3079) plus the thrall's NPC
 * index, and resumes if a thrall with that index is still out. (The buff
 * bar's client vars for the thrall, varc 524 and 1147, looked like a source
 * but stayed 0 in game even with the buff bar and its thrall timer on.)
 */
@Slf4j
@Singleton
public class ThrallTimer
{
	private static final int CA_TIER_CLAIMED = 2;
	private static final String SAVED_END_KEY = "thrallEnd";
	/** Longer than any thrall can last: twice a boosted 99 Magic, with room to spare. */
	private static final int MAX_TICKS = 250;
	/** Measured in game: the varbit turns on this many ticks after our thrall spawns. */
	private static final int SPAWN_TO_VARBIT_TICKS = 5;

	private final Client client;
	private final ThrallTracker tracker;
	private final ConfigManager configManager;

	private boolean active;
	private int activeTick = -1;
	private int endTick = -1;
	private int restoredIndex = -1;
	/** Valid while the tracker holds a spawn tick, even if the old thrall expires on that tick. */
	private int spawnDuration;
	private boolean replacementPending;

	@Inject
	ThrallTimer(Client client, ThrallTracker tracker, ConfigManager configManager)
	{
		this.client = client;
		this.tracker = tracker;
		this.configManager = configManager;
	}

	void reset()
	{
		restoredIndex = -1;
		replacementPending = false;
		active = client.getVarbitValue(VarbitID.ARCEUUS_RESURRECTION_ACTIVE) != 0;
		activeTick = -1;
		endTick = -1;
		if (!active)
		{
			return;
		}

		// Started part way through a thrall.
		int remaining = remainingFromSaved();
		if (remaining >= 0)
		{
			endTick = client.getTickCount() + remaining;
		}
		log.debug("Thrall out at start-up: {} ticks left from the saved expiry (saved {}, map clock {})",
			remaining, savedEnd(), mapClock());
	}

	/** Ticks left from the saved expiry, or -1 unless the thrall it was saved for is still out. */
	private int remainingFromSaved()
	{
		String saved = savedEnd();
		if (saved == null)
		{
			return -1;
		}

		int endMapClock;
		int npcIndex;
		try
		{
			String[] parts = saved.split(":");
			endMapClock = Integer.parseInt(parts[0]);
			npcIndex = Integer.parseInt(parts[1]);
		}
		catch (RuntimeException e)
		{
			return -1;
		}

		WorldView wv = client.getTopLevelWorldView();
		NPC npc = wv == null ? null : wv.npcs().byIndex(npcIndex);
		if (npc == null || !ThrallType.isThrall(npc.getId()))
		{
			// A different thrall, cast while the plugin was off.
			return -1;
		}
		int remaining = remainingUntil(endMapClock, mapClock());
		if (remaining > 0)
		{
			restoredIndex = npcIndex;
		}
		return remaining;
	}

	/** Only the countdown resumed at startup can support the pre-toggle claim. */
	boolean resumedFor(NPC npc)
	{
		return active && activeTick < 0 && endTick > client.getTickCount() && restoredIndex == npc.getIndex();
	}

	/** Ticks from now to an expiry on the map clock, or -1 when it isn't a plausible thrall expiry. */
	static int remainingUntil(int endMapClock, int mapClock)
	{
		int remaining = endMapClock - mapClock;
		return remaining > 0 && remaining <= MAX_TICKS ? remaining : -1;
	}

	private String savedEnd()
	{
		return configManager.getRSProfileConfiguration(ThrallInOneConfig.GROUP, SAVED_END_KEY);
	}

	private int mapClock()
	{
		return client.getVarpValue(VarPlayerID.MAP_CLOCK);
	}

	/** Ticks until our thrall expires, or -1 when there is no thrall, it was left behind, or its start was missed. */
	public int getRemainingTicks()
	{
		if (tracker.isLeftBehind())
		{
			// The varbit may stay on long after (see ThrallLoss); nothing of ours is counting down.
			return -1;
		}
		int end = endTick;
		// Claimed from our cast on the spawn tick, before the varbit (or with
		// the varbit still on from the thrall it replaced): count from the spawn.
		int spawnTick = tracker.getOwnedSpawnTick();
		if (spawnTick >= 0 && spawnTick > activeTick)
		{
			end = spawnExpiry(spawnTick, spawnDuration);
		}
		if (end < 0)
		{
			return -1;
		}
		return Math.max(0, end - client.getTickCount());
	}

	void onSpawn(int spawnTick, int duration)
	{
		spawnDuration = duration;
		if (active && spawnTick > activeTick)
		{
			// A replacement may never get a new varbit event. Keep its expiry
			// even if we briefly lose sight of it and reclaim it without a cast.
			endTick = spawnExpiry(spawnTick, spawnDuration);
			replacementPending = true;
		}
	}

	// Wait for the tracker to settle same-tick claims and reject other players' thralls.
	@Subscribe(priority = -1)
	public void onGameTick(GameTick event)
	{
		if (!replacementPending)
		{
			return;
		}
		replacementPending = false;
		if (client.getLocalPlayer() != null && tracker.getOwnedSpawnTick() > activeTick)
		{
			// The map clock has advanced. RuneLite increments the client tick
			// after GameTick, before a queued plugin restart can read this save.
			saveExpiry(tracker.getOwned(), client.getTickCount() + 1);
		}
	}

	private void saveExpiry(NPC owned, int tickAtMapClock)
	{
		configManager.setRSProfileConfiguration(ThrallInOneConfig.GROUP, SAVED_END_KEY,
			(mapClock() + endTick - tickAtMapClock) + ":" + owned.getIndex());
	}

	static int spawnExpiry(int spawnTick, int duration)
	{
		return spawnTick + SPAWN_TO_VARBIT_TICKS + duration - 1;
	}

	/** How long a thrall cast now lasts, in ticks after the varbit turns on, plus one. */
	int durationTicks()
	{
		boolean doubled = client.getVarbitValue(VarbitID.CA_TIER_STATUS_MASTER) == CA_TIER_CLAIMED;
		return client.getBoostedSkillLevel(Skill.MAGIC) * (doubled ? 2 : 1);
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged event)
	{
		if (event.getVarbitId() != VarbitID.ARCEUUS_RESURRECTION_ACTIVE)
		{
			return;
		}

		boolean nowActive = event.getValue() != 0;
		if (nowActive == active)
		{
			return;
		}
		active = nowActive;
		replacementPending = false;

		int tick = client.getTickCount();
		if (active)
		{
			activeTick = tick;
			int spawnTick = tracker.getOwnedSpawnTick();
			endTick = tick + (spawnTick >= 0 ? spawnDuration : durationTicks()) - 1;

			NPC owned = tracker.getOwned();
			if (owned != null)
			{
				saveExpiry(owned, tick);
			}
			log.debug("Thrall timer started at tick {} ({} ticks after the spawn): expect expiry at tick {}; saved for index {}",
				tick, spawnTick < 0 ? "?" : tick - spawnTick, endTick,
				owned == null ? "-" : owned.getIndex());
		}
		else
		{
			if (activeTick >= 0)
			{
				log.debug("Thrall lasted {} ticks after the varbit, predicted {}", tick - activeTick, endTick - activeTick);
			}
			activeTick = -1;
			endTick = -1;
			configManager.unsetRSProfileConfiguration(ThrallInOneConfig.GROUP, SAVED_END_KEY);
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		switch (event.getGameState())
		{
			case LOGIN_SCREEN:
			case HOPPING:
				replacementPending = false;
				active = false;
				activeTick = -1;
				endTick = -1;
				break;
			default:
				break;
		}
	}
}

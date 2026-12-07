package com.thrallinone;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.Hitsplat;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.api.events.AnimationChanged;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.ProjectileMoved;
import net.runelite.client.eventbus.Subscribe;

/**
 * Picks out the damage our thrall deals and hands each hit to
 * {@link ThrallFights}, which splits it into fights.
 *
 * <p>The game shows our thrall's hitsplats as ours (the same "mine" type as
 * our own hits), so they can't be told apart by type. Instead every attack
 * our thrall makes is noted when it starts: the projectile it fires (ghostly
 * and skeletal thralls) or its attack animation (zombified thralls). Each
 * attack expects one hitsplat of 0 to 3 (thralls always hit, max 3) on its
 * target within a tick of when it should land, and the first such hitsplat
 * is counted as the thrall's. If one of our own hits of 3 or less lands on
 * the same target in the same tick, the count can be off by that hit: the
 * hitsplats can't tell them apart (a thrall's 0 and 1–3 have the same types
 * as ours). A zombified thrall reports no target; its hit is expected on the
 * NPC our last hit landed on ({@link ZombieTarget}).
 */
@Slf4j
@Singleton
public class ThrallDamage
{
	private static final int THRALL_MAX_HIT = 3;
	/** Client cycles per game tick. */
	private static final int CYCLES_PER_TICK = 30;

	private final Client client;
	private final ThrallTracker tracker;
	private final ThrallFights fights;

	private final List<ExpectedHit> expected = new ArrayList<>();
	/** Small hitsplats of ours this tick that no thrall attack has claimed (yet). */
	private final List<SeenHitsplat> unclaimed = new ArrayList<>();
	private final Set<Projectile> seenProjectiles = Collections.newSetFromMap(new IdentityHashMap<>());
	/** Damage we took this tick and last, to spot the recoil and Vengeance it sends back. */
	private final List<SeenHitsplat> taken = new ArrayList<>();

	/** The NPC our last own hit landed on, which a zombified thrall stays on. */
	private final ZombieTarget<Actor> zombieTarget = new ZombieTarget<>();
	/** The last NPC we attacked; our thrall keeps attacking it after we stop. */
	@Nullable
	private Actor lastPlayerTarget;
	/** The thrall whose animations we last saw, and the tick we first saw it. */
	private NPC lastThrall;
	private int lastThrallSince;

	@Inject
	ThrallDamage(Client client, ThrallTracker tracker, ThrallFights fights)
	{
		this.client = client;
		this.tracker = tracker;
		this.fights = fights;
	}

	void reset()
	{
		expected.clear();
		unclaimed.clear();
		taken.clear();
		seenProjectiles.clear();
		lastThrall = null;
		lastPlayerTarget = null;
		zombieTarget.reset();
	}

	@Subscribe
	public void onProjectileMoved(ProjectileMoved event)
	{
		Projectile projectile = event.getProjectile();
		NPC thrall = tracker.getOwned();
		// Thrall projectiles don't carry their source NPC, so a projectile is
		// tied to our thrall by starting on its tile.
		if (thrall == null || seenProjectiles.contains(projectile) || !ThrallProjectiles.startsAt(projectile, thrall))
		{
			return;
		}
		seenProjectiles.add(projectile);

		if (projectile.getSourceActor() != thrall && !ThrallProjectiles.isThrallProjectile(projectile.getId()))
		{
			// Something else fired from our thrall's tile (us standing on it,
			// or a cosmetic thrall projectile we don't know yet).
			log.debug("Projectile {} started at our thrall but isn't a known thrall projectile (source {})",
				projectile.getId(), projectile.getSourceActor() == null ? "none" : projectile.getSourceActor().getName());
			return;
		}

		// Measured in game: the hitsplat reaches the client in the tick the
		// bolt is fired (it is only drawn when the bolt lands), or a tick
		// later from further away.
		Actor target = targetOf(thrall, projectile.getTargetActor());
		int tick = client.getTickCount();
		int ticksToLand = (projectile.getRemainingCycles() + CYCLES_PER_TICK - 1) / CYCLES_PER_TICK;
		log.debug("Thrall projectile {} at {} from tick {}, lands about tick {}",
			projectile.getId(), nameOf(target), tick, tick + ticksToLand);
		expect(target, ThrallType.of(thrall.getId()), tick, tick + ticksToLand + 1);
	}

	/**
	 * Who our thrall is attacking. Thralls attack whatever we attack, and a
	 * zombified thrall never reports a target, so fall back to our own target,
	 * then the last NPC we attacked (the thrall keeps going after we stop).
	 * Null means unknown: the attack then matches a hitsplat on any NPC.
	 */
	@Nullable
	private Actor targetOf(NPC thrall, @Nullable Actor reported)
	{
		if (reported != null)
		{
			return reported;
		}
		if (thrall.getInteracting() != null)
		{
			return thrall.getInteracting();
		}
		Player me = client.getLocalPlayer();
		if (me != null && me.getInteracting() instanceof NPC)
		{
			return me.getInteracting();
		}
		return lastPlayerTarget;
	}

	private static String nameOf(@Nullable Actor actor)
	{
		return actor == null ? "an unknown NPC" : actor.getName();
	}

	/** For debug lines: the NPC's name and scene index, so two of a kind can be told apart. */
	private static String nameWithIndex(@Nullable Actor actor)
	{
		return actor instanceof NPC ? actor.getName() + "#" + ((NPC) actor).getIndex() : nameOf(actor);
	}

	/** An NPC still there to be hit (one gone from the scene is forgotten in {@link #onNpcDespawned}). */
	private static boolean stillThere(Actor actor)
	{
		return !(actor instanceof NPC) || !((NPC) actor).isDead();
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned event)
	{
		zombieTarget.forget(event.getNpc());
	}

	@Subscribe
	public void onAnimationChanged(AnimationChanged event)
	{
		NPC thrall = tracker.getOwned();
		if (thrall == null || event.getActor() != thrall || thrall.getAnimation() == -1)
		{
			return;
		}

		int tick = client.getTickCount();
		if (thrall != lastThrall)
		{
			lastThrall = thrall;
			lastThrallSince = tick;
		}
		// Its first animation is rising from the ground, not an attack.
		if (tick == lastThrallSince || ThrallType.of(thrall.getId()) != ThrallType.MELEE)
		{
			return;
		}

		// Measured in game: a zombified thrall attacks every 4 ticks without
		// reporting a target, and the hitsplat follows a tick later. It stays on
		// its target until our first hit lands on a new one, including a hit in
		// this same tick (ZombieTarget). That hit may reach us after this event,
		// so the target is worked out when a hitsplat could be the zombie's.
		// Never the same tick: a hitsplat arriving with the animation is our own
		// hit, so no unclaimed hitsplat can be this attack's.
		Player me = client.getLocalPlayer();
		Actor current = me != null && me.getInteracting() instanceof NPC ? me.getInteracting() : null;
		log.debug("Thrall attack animation {} on tick {} (our last hit so far on {}, our target {})",
			thrall.getAnimation(), tick, nameWithIndex(zombieTarget.lastHitUpTo(tick)), nameWithIndex(current));
		expected.add(new ExpectedHit(null, ThrallType.MELEE, tick + 1, tick + 2, tick, current, lastPlayerTarget));
	}

	/** Who an expected hit should land on; for a zombie's attack, decided now from our hits up to its tick. */
	@Nullable
	private Actor targetOf(ExpectedHit hit)
	{
		return hit.zombieTick < 0 ? hit.target
			: zombieTarget.pick(hit.zombieTick, hit.current, hit.lastAttacked, ThrallDamage::stillThere);
	}

	@Subscribe
	public void onHitsplatApplied(HitsplatApplied event)
	{
		Hitsplat hitsplat = event.getHitsplat();
		Actor target = event.getActor();
		int tick = client.getTickCount();
		if (log.isDebugEnabled() && !expected.isEmpty())
		{
			log.debug("Hitsplat {} (type {}, mine {}) on {} at tick {}",
				hitsplat.getAmount(), hitsplat.getHitsplatType(), hitsplat.isMine(), nameWithIndex(target), tick);
		}
		// Unnamed NPCs are hidden helpers (ThrallFights.isNamed): their hitsplats are bookkeeping, and
		// matching one would use up the expected hit that belongs on the real target.
		if (target == client.getLocalPlayer())
		{
			if (hitsplat.getAmount() > 0)
			{
				taken.add(new SeenHitsplat(target, hitsplat.getAmount(), tick));
			}
			return;
		}
		if (!hitsplat.isMine() || !(target instanceof NPC)
			|| !ThrallFights.isNamed(target.getName()))
		{
			return;
		}
		if (hitsplat.getAmount() > THRALL_MAX_HIT)
		{
			// Too big for a thrall: ours.
			ownHit(target, hitsplat.getAmount(), tick);
			return;
		}

		for (Iterator<ExpectedHit> it = expected.iterator(); it.hasNext(); )
		{
			ExpectedHit hit = it.next();
			if (tick < hit.fromTick || tick > hit.toTick)
			{
				continue;
			}
			Actor expectedOn = targetOf(hit);
			if (expectedOn == null || expectedOn == target)
			{
				it.remove();
				record(hitsplat.getAmount(), target, tick, hit.type);
				return;
			}
		}

		// No thrall attack claims it: ours, as far as a zombie's target goes. A
		// bolt fired later this tick may still claim it below, but a zombie's hit
		// never lands in its attack's own tick, so it can't be one of those.
		ownHit(target, hitsplat.getAmount(), tick);

		// The thrall's attack may show up later in this same tick; keep the
		// hitsplat until the tick ends so that attack can still claim it.
		if (tracker.getOwned() != null)
		{
			unclaimed.add(new SeenHitsplat(target, hitsplat.getAmount(), tick));
		}
	}

	/**
	 * One of our hits landed: it moves a zombie onto that NPC, unless it's the
	 * size of the recoil or Vengeance from a hit we took the tick before
	 * (those land on whatever hit us and don't move the zombie).
	 */
	private void ownHit(Actor target, int amount, int tick)
	{
		for (SeenHitsplat hit : taken)
		{
			if (hit.tick == tick - 1 && ZombieTarget.reflects(amount, hit.amount))
			{
				log.debug("Hit {} on {} at tick {} looks like recoil or Vengeance; the zombie stays put",
					amount, nameWithIndex(target), tick);
				return;
			}
		}
		zombieTarget.ownHit(target, tick);
	}

	/**
	 * Note an attack by our thrall, or count it straight away if its hitsplat already arrived this tick.
	 * The thrall's type is taken now: it may run out before the hit lands.
	 */
	private void expect(@Nullable Actor target, @Nullable ThrallType type, int fromTick, int toTick)
	{
		for (Iterator<SeenHitsplat> it = unclaimed.iterator(); it.hasNext(); )
		{
			SeenHitsplat seen = it.next();
			if ((target == null || seen.target == target) && seen.tick >= fromTick)
			{
				it.remove();
				record(seen.amount, seen.target, seen.tick, type);
				return;
			}
		}
		expected.add(new ExpectedHit(target, type, fromTick, toTick));
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		Player me = client.getLocalPlayer();
		if (me != null && me.getInteracting() instanceof NPC)
		{
			lastPlayerTarget = me.getInteracting();
		}
		else if (lastPlayerTarget instanceof NPC && ((NPC) lastPlayerTarget).isDead())
		{
			lastPlayerTarget = null;
		}

		int tick = client.getTickCount();
		expected.removeIf(hit -> hit.toTick < tick);
		unclaimed.removeIf(seen -> seen.tick < tick);
		taken.removeIf(seen -> seen.tick < tick - 1);
		seenProjectiles.removeIf(projectile -> projectile.getRemainingCycles() <= 0);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		switch (event.getGameState())
		{
			case LOGIN_SCREEN:
				reset();
				break;
			case HOPPING:
				expected.clear();
				unclaimed.clear();
				lastPlayerTarget = null;
				zombieTarget.reset();
				seenProjectiles.clear();
				break;
			case LOADING:
				// Mid-fight region loads keep the NPCs (one gone is forgotten as it despawns).
				expected.clear();
				unclaimed.clear();
				lastPlayerTarget = null;
				seenProjectiles.clear();
				break;
			default:
				break;
		}
	}

	private void record(int damage, Actor target, int tick, @Nullable ThrallType type)
	{
		log.debug("Thrall hit {} on {} at tick {}", damage, target.getName(), tick);
		fights.onThrallHit(damage, tick, type);
	}

	private static final class ExpectedHit
	{
		final Actor target;
		@Nullable
		final ThrallType type;
		final int fromTick;
		final int toTick;
		/** For a zombie's attack: its tick, and our target and last target then; -1 otherwise. */
		final int zombieTick;
		@Nullable
		final Actor current;
		@Nullable
		final Actor lastAttacked;

		ExpectedHit(@Nullable Actor target, @Nullable ThrallType type, int fromTick, int toTick)
		{
			this(target, type, fromTick, toTick, -1, null, null);
		}

		ExpectedHit(@Nullable Actor target, @Nullable ThrallType type, int fromTick, int toTick,
			int zombieTick, @Nullable Actor current, @Nullable Actor lastAttacked)
		{
			this.target = target;
			this.type = type;
			this.fromTick = fromTick;
			this.toTick = toTick;
			this.zombieTick = zombieTick;
			this.current = current;
			this.lastAttacked = lastAttacked;
		}
	}

	private static final class SeenHitsplat
	{
		final Actor target;
		final int amount;
		final int tick;

		SeenHitsplat(Actor target, int amount, int tick)
		{
			this.target = target;
			this.amount = amount;
			this.tick = tick;
		}
	}
}

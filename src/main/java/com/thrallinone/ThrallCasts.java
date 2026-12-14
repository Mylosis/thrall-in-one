package com.thrallinone;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.Skill;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.StatChanged;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;

/**
 * Thrall casts left from the runes in the inventory and rune pouch, with
 * worn staves and tomes supplying their runes. Prefer the tier we last cast
 * ({@link #castTier}), or greater before the first cast. If we run out,
 * count a usable higher tier without changing the saved preference. Counted
 * on the game tick after the inventory, equipment, rune pouch or setting
 * changes, and sent to the sidebar panel. Below Warn Below, with the Book of
 * the Dead on the Arceuus spellbook (or on Lunar with 96 Magic, through
 * Spellbook Swap: {@link Spellbooks}), there is one warning
 * ({@link RuneWarning}): the sidebar shows it, and {@link ThrallReminders}
 * shows it in game. It comes on about 3.6 seconds late and never while the bank is
 * open ({@link RuneWarningGate}), so gearing up doesn't set it off.
 */
@Slf4j
@Singleton
public class ThrallCasts
{
	private static final String LAST_TIER_KEY = "lastThrallTier";

	private final Client client;
	private final ThrallReminders reminders;
	private final ThrallInOneConfig config;
	private final ConfigManager configManager;

	private int castsLeft = -1;
	private ThrallTier countedTier = ThrallTier.GREATER;
	/** The warning as the runes stand at the last count. */
	private RuneWarning due = RuneWarning.NONE;
	/** The warning shown: {@link #due}, once the gate lets it through. */
	private RuneWarning warning = RuneWarning.NONE;
	private final RuneWarningGate gate = new RuneWarningGate();
	/** Where the count goes; null while the sidebar panel is off. */
	@Nullable
	private volatile ThrallPanel panel;
	/**
	 * We carry the Book of the Dead and are on a book a thrall can be summoned
	 * from ({@link Spellbooks}: Arceuus, or Lunar with 96 Magic): the warning applies.
	 */
	private boolean canSummon;
	/** The unboosted Magic level at the last count, or -1. */
	private int magicSeen = -1;
	@Nullable
	private ThrallTier lastTier;
	private boolean lastTierLoaded;
	private boolean dirty;
	/** Worn item ids by slot at the last worn change, or null before one. */
	@Nullable
	private int[] wornSeen;
	/** What the panel was last sent, so a recount that changes nothing isn't sent again. */
	@Nullable
	private String pushed;

	@Inject
	ThrallCasts(Client client, ThrallReminders reminders, ThrallInOneConfig config, ConfigManager configManager)
	{
		this.client = client;
		this.reminders = reminders;
		this.config = config;
		this.configManager = configManager;
	}

	void reset()
	{
		castsLeft = -1;
		countedTier = ThrallTier.GREATER;
		due = RuneWarning.NONE;
		warning = RuneWarning.NONE;
		gate.reset();
		reminders.setRuneWarning(warning);
		canSummon = false;
		magicSeen = -1;
		lastTier = null;
		lastTierLoaded = false;
		// Forget the worn ids too: the next worn change always recounts, whatever happened while we weren't listening.
		wornSeen = null;
		dirty = true;
		pushed = null;
		pushToPanel();
	}

	/**
	 * Our local spell and rune payment determine this tier ({@link ThrallSummons}).
	 * A claim can pick up someone else's thrall of the same type. Client thread.
	 */
	void castTier(ThrallTier tier)
	{
		// A cast seen before the first tick's load wins over the saved tier.
		lastTierLoaded = true;
		if (tier != lastTier)
		{
			lastTier = tier;
			configManager.setRSProfileConfiguration(ThrallInOneConfig.GROUP, LAST_TIER_KEY, tier.name());
			log.debug("Last thrall tier now {}", tier);
			dirty = true;
		}
	}

	/** The tier shown alongside the current rune count. */
	public ThrallTier getNextTier()
	{
		return countedTier;
	}

	public boolean isLow()
	{
		return castsLeft >= 0 && castsLeft < warnBelow();
	}

	private int warnBelow()
	{
		return config.castsWarning() ? config.castsWarnBelow() : 0;
	}

	void setPanel(@Nullable ThrallPanel panel)
	{
		this.panel = panel;
	}

	/** Push the count to a freshly shown panel. Client thread. */
	void refreshPanel()
	{
		pushed = null;
		pushToPanel();
	}

	/**
	 * Send the count to the panel if it changed since the last push. The
	 * inventory changes with nearly every attack or spell, and rebuilding the
	 * box each time would drop its tooltip mid-fight.
	 */
	private void pushToPanel()
	{
		ThrallPanel target = panel;
		if (target == null)
		{
			return;
		}
		int left = castsLeft;
		ThrallTier tier = getNextTier();
		boolean low = isLow();
		RuneWarning warn = warning;
		boolean summon = canSummon;
		String shown = left + "/" + tier + "/" + low + "/" + warn + "/" + summon;
		if (shown.equals(pushed))
		{
			return;
		}
		pushed = shown;
		SwingUtilities.invokeLater(() -> target.showCasts(left, tier, low, warn, summon));
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		if (event.getContainerId() == InventoryID.INV)
		{
			dirty = true;
		}
		// The count only reads which items are worn, not how many: ammo used by every ranged attack
		// changes the worn quantities alone, and needs no recount.
		else if (event.getContainerId() == InventoryID.WORN && wornIdsChanged(event.getItemContainer()))
		{
			dirty = true;
		}
	}

	/** Whether the worn item ids differ from the last worn change seen; remembers these. */
	private boolean wornIdsChanged(@Nullable ItemContainer equipment)
	{
		Item[] items = equipment != null ? equipment.getItems() : new Item[0];
		int[] seen = wornSeen;
		boolean changed = seen == null || seen.length != items.length;
		if (changed)
		{
			seen = new int[items.length];
			wornSeen = seen;
		}
		for (int i = 0; i < items.length; i++)
		{
			int id = items[i].getId();
			if (seen[i] != id)
			{
				seen[i] = id;
				changed = true;
			}
		}
		return changed;
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged event)
	{
		int id = event.getVarbitId();
		if (id == VarbitID.SPELLBOOK || RunePouch.isPouchVarbit(id))
		{
			dirty = true;
		}
	}

	/**
	 * A level can unlock a higher tier or Spellbook Swap. Use the unboosted
	 * level so a brew or boost doesn't change the count.
	 */
	@Subscribe
	public void onStatChanged(StatChanged event)
	{
		if (event.getSkill() == Skill.MAGIC && event.getLevel() != magicSeen)
		{
			dirty = true;
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (ThrallInOneConfig.GROUP.equals(event.getGroup())
			&& ("castsWarning".equals(event.getKey()) || "castsWarnBelow".equals(event.getKey())))
		{
			dirty = true;
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		GameState state = event.getGameState();
		if (state == GameState.LOGIN_SCREEN || state == GameState.HOPPING)
		{
			reset();
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (!lastTierLoaded)
		{
			// The RuneLite profile is the logged-in account's by the first tick.
			lastTierLoaded = true;
			lastTier = loadLastTier();
			dirty = true;
		}

		boolean updatePanel = dirty;
		if (dirty)
		{
			dirty = false;
			count();
		}

		// The bank only matters while a warning is waiting to come on.
		boolean waiting = due != RuneWarning.NONE && warning == RuneWarning.NONE;
		RuneWarning shown = gate.tick(due, waiting && isBankOpen());
		if (shown != warning)
		{
			warning = shown;
			reminders.setRuneWarning(shown);
			updatePanel = true;
		}
		if (updatePanel)
		{
			pushToPanel();
		}
	}

	private boolean isBankOpen()
	{
		Widget bank = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		return bank != null && !bank.isHidden();
	}

	private void count()
	{
		Map<Integer, Integer> carried = new HashMap<>();
		boolean pouch = false;
		boolean book = false;

		ItemContainer inventory = client.getItemContainer(InventoryID.INV);
		if (inventory != null)
		{
			for (Item item : inventory.getItems())
			{
				int id = item.getId();
				if (id > 0)
				{
					carried.merge(id, item.getQuantity(), Integer::sum);
					pouch |= RunePouch.ITEMS.contains(id);
					book |= id == ItemID.BOOK_OF_THE_DEAD;
				}
			}
		}

		List<Integer> worn = new ArrayList<>();
		ItemContainer equipment = client.getItemContainer(InventoryID.WORN);
		if (equipment != null)
		{
			for (Item item : equipment.getItems())
			{
				if (item.getId() > 0)
				{
					worn.add(item.getId());
					book |= item.getId() == ItemID.BOOK_OF_THE_DEAD;
				}
			}
		}

		// The pouch keeps its contents in varbits, which stay set while the
		// pouch is in the bank, so they only count with a pouch on us.
		if (pouch)
		{
			RunePouch.addContents(client, carried);
		}

		int magicLevel = client.getRealSkillLevel(Skill.MAGIC);
		magicSeen = magicLevel;
		canSummon = book && Spellbooks.canSummonFrom(client.getVarbitValue(VarbitID.SPELLBOOK), magicLevel);
		ThrallTier preferred = lastTier != null ? lastTier : ThrallTier.GREATER;
		CastsCounter counter = new CastsCounter(carried, worn);
		countedTier = counter.tierToCount(preferred, magicLevel);
		castsLeft = counter.castsLeft(countedTier);
		int warnBelow = warnBelow();
		// A staff swap can prevent a warning, but the sidebar counts only worn gear.
		due = RuneWarning.of(castsLeft, warnBelow, canSummon);
		if (due != RuneWarning.NONE || (castsLeft == 0 && countedTier != ThrallTier.GREATER))
		{
			counter.includeEquipment(carried.keySet());
			// If every eligible tier has zero worn casts, a swap may still pay for an upgrade.
			if (castsLeft == 0)
			{
				countedTier = counter.tierToCount(countedTier, magicLevel);
			}
			due = RuneWarning.of(counter.castsLeft(countedTier), warnBelow, canSummon);
		}
	}

	@Nullable
	private ThrallTier loadLastTier()
	{
		String saved = configManager.getRSProfileConfiguration(ThrallInOneConfig.GROUP, LAST_TIER_KEY);
		if (saved == null)
		{
			return null;
		}
		try
		{
			return ThrallTier.valueOf(saved);
		}
		catch (IllegalArgumentException e)
		{
			return null;
		}
	}
}

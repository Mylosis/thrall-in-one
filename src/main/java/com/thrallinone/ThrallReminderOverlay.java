package com.thrallinone;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.font.FontRenderContext;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Point;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.SpriteID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;

/**
 * "Recast Thrall" and the can't-summon warnings, above the chatbox. Each line
 * is its own filled box, like All-in-One Reminders' banner: the recast
 * box in the configured color, steady or pulsing, and the warnings in amber.
 * A preview of the recast box follows the Steady/Pulsing choice even while
 * the box is off.
 *
 * <p>Show As Icons draws each box as a square tile in a row instead: the
 * plugin's own icon for the recast box, the Arceuus spellbook, the Book of
 * the Dead and a cosmic rune (every thrall spell needs one), with
 * the box's words as a tooltip on hover.
 *
 * <p>Size scales everything: text, tiles, padding and gaps. Alt-dragging an
 * edge or corner (RuneLite's overlay resize) sets it too: RuneLite hands over
 * the dragged rectangle, which is turned into a percentage against the
 * boxes' size when the mouse went down, and saved to the Size setting, so the
 * size holds however many boxes show. RuneLite's Reset puts it back to 100%.
 */
class ThrallReminderOverlay extends Overlay
{
	/** The Size setting's key, written by a resize drag. */
	static final String SCALE_KEY = "reminderScale";

	private static final String RECAST_TEXT = "Recast Thrall";
	private static final Color WARNING_FILL = new Color(168, 104, 18);

	private static final int PAD_X = 8;
	private static final int PAD_Y = 3;
	private static final int GAP = 3;
	/** One pulse every 1.4 s, dimming the fill to 72% at its lowest. */
	private static final long PULSE_MILLIS = 1400;
	private static final double PULSE_DEPTH = 0.28;

	private enum Kind
	{
		RECAST, SPELLBOOK, BOOK, RUNES
	}

	private final ThrallReminders reminders;
	private final ThrallInOneConfig config;
	private final ConfigManager configManager;
	private final SpriteManager spriteManager;
	private final ItemManager itemManager;
	private final Client client;
	private final TooltipManager tooltipManager;

	private final List<String> lines = new ArrayList<>(4);
	private final List<Kind> kinds = new ArrayList<>(4);
	/** Icons, fetched on the client thread when first drawn. */
	private BufferedImage spellbookIcon;
	private BufferedImage bookIcon;
	private BufferedImage runeIcon;
	/** Each kind's icon fitted to its tile, and the icon size it was fitted for. */
	private final BufferedImage[] fittedIcons = new BufferedImage[Kind.values().length];
	private final int[] fittedSizes = new int[Kind.values().length];
	private final Rectangle hoverTile = new Rectangle();

	/** The size in use, from the Size setting. */
	private volatile int percent = ReminderScale.DEFAULT;
	/** The boxes' size and percentage when the mouse went down, for a resize drag. */
	private volatile Dimension dragStart;
	private volatile int dragStartPercent;
	/** The last preferred size seen, so only a new rectangle from a drag (or Reset) counts. */
	private volatile Dimension seenPreferred;
	/** Set when a drag changed the size, so the mouse release saves it. */
	private volatile boolean resized;

	private final MatchedFonts fonts = new MatchedFonts();
	/** A capital H's drawn shape, relative to the baseline, in {@link #capitalFont}. */
	private Font capitalFont;
	private Rectangle2D capitalShape;

	/** Registered first with the mouse manager: RuneLite consumes resize clicks before later listeners. */
	final MouseAdapter resizeWatch = new MouseAdapter()
	{
		@Override
		public MouseEvent mousePressed(MouseEvent event)
		{
			Dimension size = getBounds().getSize();
			dragStart = size;
			dragStartPercent = percent;
			if (getPreferredSize() == null && size.width > 0 && size.height > 0)
			{
				// RuneLite's Reset only clears the rectangle, so with none yet (Size set in the settings,
				// never dragged) it would go unseen. Kept in memory only: RuneLite saves it on a drag or Reset.
				setPreferredSize(size);
				seenPreferred = new Dimension(size);
			}
			return event;
		}

		@Override
		public MouseEvent mouseReleased(MouseEvent event)
		{
			dragStart = null;
			if (resized)
			{
				resized = false;
				saveScale();
			}
			return event;
		}
	};

	@Inject
	ThrallReminderOverlay(ThrallReminders reminders, ThrallInOneConfig config, ConfigManager configManager,
		SpriteManager spriteManager, ItemManager itemManager, Client client,
		TooltipManager tooltipManager)
	{
		this.reminders = reminders;
		this.config = config;
		this.configManager = configManager;
		this.spriteManager = spriteManager;
		this.itemManager = itemManager;
		this.client = client;
		this.tooltipManager = tooltipManager;
		setPosition(OverlayPosition.ABOVE_CHATBOX_RIGHT);
		// Stack next to chat before default-priority overlays that reserve space even when hidden.
		setPriority(PRIORITY_MED);
		setResizable(true);
		// RuneLite holds a dragged rectangle to at least this; the default 32 would jump a one-box stack.
		setMinimumSize(4);
	}

	/** Reads the Size setting: at start-up, on a profile change, and when it's changed in the settings. */
	void loadScale()
	{
		percent = ReminderScale.clamp(config.reminderScale());
		Dimension preferred = getPreferredSize();
		seenPreferred = preferred == null ? null : new Dimension(preferred);
	}

	private void saveScale()
	{
		int value = percent;
		if (value == ReminderScale.DEFAULT)
		{
			configManager.unsetConfiguration(ThrallInOneConfig.GROUP, SCALE_KEY);
		}
		else
		{
			configManager.setConfiguration(ThrallInOneConfig.GROUP, SCALE_KEY, value);
		}
	}

	/** Follows a resize drag or a Reset, both of which arrive as a new preferred size. */
	private void followResize()
	{
		Dimension preferred = getPreferredSize();
		if (Objects.equals(preferred, seenPreferred))
		{
			return;
		}
		seenPreferred = preferred == null ? null : new Dimension(preferred);
		Dimension start = dragStart;
		if (start == null)
		{
			// Not from the mouse: RuneLite loading another profile's overlay sizes.
			return;
		}
		if (preferred == null)
		{
			// RuneLite's Reset (Alt + right-click) clears the rectangle on the mouse press.
			if (percent != ReminderScale.DEFAULT)
			{
				percent = ReminderScale.DEFAULT;
				resized = true;
			}
			return;
		}
		int next = ReminderScale.afterDrag(dragStartPercent, start, preferred);
		if (next != percent)
		{
			percent = next;
			resized = true;
		}
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		followResize();
		if (dragStart != null)
		{
			// A sidebar preview stays while the mouse is down, so it can be resized at leisure.
			reminders.holdPreview();
		}
		boolean recast = reminders.showExpired();

		lines.clear();
		kinds.clear();
		if (recast)
		{
			add(RECAST_TEXT, Kind.RECAST);
		}
		if (reminders.showWrongSpellbook())
		{
			add("Not on the Arceuus Spellbook", Kind.SPELLBOOK);
		}
		if (reminders.showMissingBook())
		{
			add("No Book of the Dead", Kind.BOOK);
		}
		String runes = reminders.runeWarningText();
		if (runes != null)
		{
			add(runes, Kind.RUNES);
		}
		if (lines.isEmpty())
		{
			return null;
		}

		int size = ReminderScale.fontSize(percent);
		Color recastFill = config.expiredBoxColor();
		boolean pulse = config.recastBox() == RecastBox.PULSING;
		return config.reminderStyle() == ReminderStyle.ICONS
			? renderIcons(graphics, size, recastFill, pulse)
			: renderWords(graphics, size, recastFill, pulse);
	}

	private void add(String line, Kind kind)
	{
		lines.add(line);
		kinds.add(kind);
	}

	private Dimension renderWords(Graphics2D graphics, int size, Color recastFill, boolean pulse)
	{
		int padX = ReminderScale.scaled(PAD_X, size);
		int padY = ReminderScale.scaled(PAD_Y, size);
		int gap = ReminderScale.scaled(GAP, size);
		int shadow = ReminderScale.scaled(1, size);

		// The boxes are laid out from the game font whichever font draws the text, so Size means
		// the same box height in each; Arial is scaled to the game font's capital height.
		FontMetrics gameMetrics = graphics.getFontMetrics(fonts.game(size));
		fonts.apply(graphics, config.reminderFont(), size);
		FontMetrics metrics = graphics.getFontMetrics();
		int width = 0;
		for (String line : lines)
		{
			width = Math.max(width, metrics.stringWidth(line));
		}
		width += 2 * padX;
		int height = gameMetrics.getHeight() + 2 * padY;
		// Capitals and their shadow centred in the box. Placing the text by the font's line
		// measurements left 1 to 3 px more below than above, growing with Size; letters like p
		// and g now dip into the bottom padding instead.
		int baseline = centredBaseline(graphics.getFont(), graphics.getFontRenderContext(), height, shadow);

		int y = 0;
		for (int i = 0; i < lines.size(); i++)
		{
			String line = lines.get(i);
			fillBox(graphics, 0, y, width, height, kinds.get(i), recastFill, pulse);

			int textX = (width - metrics.stringWidth(line)) / 2;
			int textY = y + baseline;
			graphics.setColor(Color.BLACK);
			graphics.drawString(line, textX + shadow, textY + shadow);
			graphics.setColor(Color.WHITE);
			graphics.drawString(line, textX, textY);

			y += height + gap;
		}
		return new Dimension(width, y - gap);
	}

	/** One row of square tiles, in the same order as the words would stack, top first. */
	private Dimension renderIcons(Graphics2D graphics, int size, Color recastFill, boolean pulse)
	{
		// The tile is built around a whole step of the icon art, so the icon fills it at every Size.
		int inner = ReminderScale.iconArea(size);
		int side = inner + 2 * ReminderScale.scaled(ReminderScale.TILE_PAD, size);
		int gap = ReminderScale.scaled(GAP, size);

		Point mouse = client.getMouseCanvasPosition();
		Rectangle bounds = getBounds();
		String hovered = null;
		int x = 0;
		for (int i = 0; i < lines.size(); i++)
		{
			Kind kind = kinds.get(i);
			fillBox(graphics, x, 0, side, side, kind, recastFill, pulse);
			BufferedImage icon = fitted(kind, inner);
			if (icon != null)
			{
				// Already its final size: drawn pixel for pixel.
				graphics.drawImage(icon, x + (side - icon.getWidth()) / 2, (side - icon.getHeight()) / 2, null);
			}
			hoverTile.setBounds(bounds.x + x, bounds.y, side, side);
			if (mouse != null && hoverTile.contains(mouse.getX(), mouse.getY()))
			{
				hovered = lines.get(i);
			}
			x += side + gap;
		}
		if (hovered != null)
		{
			tooltipManager.add(new Tooltip(hovered));
		}
		return new Dimension(x - gap, side);
	}

	private void fillBox(Graphics2D graphics, int x, int y, int width, int height, Kind kind, Color recastFill,
		boolean pulse)
	{
		boolean isRecast = kind == Kind.RECAST;
		Color fill = isRecast ? recastFill : WARNING_FILL;
		graphics.setColor(isRecast && pulse ? pulse(fill) : fill);
		graphics.fillRect(x, y, width, height);
		graphics.setColor(fill.darker());
		graphics.drawRect(x, y, width - 1, height - 1);
	}

	/**
	 * The tile's icon trimmed and scaled to fit {@code inner} pixels square
	 * ({@link IconFit}), made once per size; null until the game has it loaded.
	 * Client thread.
	 */
	private BufferedImage fitted(Kind kind, int inner)
	{
		int i = kind.ordinal();
		if (fittedIcons[i] == null || fittedSizes[i] != inner)
		{
			BufferedImage source = icon(kind);
			fittedIcons[i] = source == null ? null : IconFit.fit(source, inner);
			fittedSizes[i] = inner;
		}
		return fittedIcons[i];
	}

	/** The tile's icon at its own size, or null until the game has it loaded. Client thread. */
	private BufferedImage icon(Kind kind)
	{
		switch (kind)
		{
			case RECAST:
				// The plugin's icon as the sidebar button draws it: 16 px art that doubles and triples cleanly.
				return ThrallInOnePlugin.NAV_ICON;
			case SPELLBOOK:
				if (spellbookIcon == null)
				{
					spellbookIcon = spriteManager.getSprite(SpriteID.SideIcons.SPELLBOOK_ARCEUUS, 0);
				}
				return spellbookIcon;
			case BOOK:
				if (bookIcon == null)
				{
					bookIcon = itemManager.getImage(ItemID.BOOK_OF_THE_DEAD);
				}
				return bookIcon;
			case RUNES:
				if (runeIcon == null)
				{
					runeIcon = itemManager.getImage(ItemID.COSMICRUNE);
				}
				return runeIcon;
			default:
				return null;
		}
	}


	/**
	 * The baseline that centres a capital and its shadow in a box this tall.
	 * Measured from the letter's drawn shape, as the game fonts' capitals sit
	 * above the baseline rather than on it. The shape is measured once per font.
	 */
	private int centredBaseline(Font drawn, FontRenderContext context, int height, int shadow)
	{
		if (drawn != capitalFont)
		{
			capitalFont = drawn;
			capitalShape = drawn.createGlyphVector(context, "H").getVisualBounds();
		}
		double top = capitalShape.getY();
		double bottom = top + capitalShape.getHeight();
		return (int) Math.round((height - top - bottom - shadow) / 2);
	}

	private static Color pulse(Color color)
	{
		double phase = (System.currentTimeMillis() % PULSE_MILLIS) / (double) PULSE_MILLIS;
		double scale = 1 - PULSE_DEPTH * (1 - Math.cos(2 * Math.PI * phase)) / 2;
		return new Color(
			(int) (color.getRed() * scale),
			(int) (color.getGreen() * scale),
			(int) (color.getBlue() * scale),
			color.getAlpha());
	}
}

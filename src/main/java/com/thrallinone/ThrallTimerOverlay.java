package com.thrallinone;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import javax.inject.Inject;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.Point;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * Time left, drawn above our thrall in the chosen font (RuneScape Bold by default) with a black outline.
 * Developer mode's {@link SimulatedThrall} draws above your own character while no thrall of yours counts down.
 */
class ThrallTimerOverlay extends Overlay
{
	/** RuneScape Bold's own size: one font pixel per screen pixel. */
	static final int BASE_FONT_SIZE = 16;
	static final int MIN_FONT_SIZE = 8;
	static final int MAX_FONT_SIZE = 64;

	private final ThrallTracker tracker;
	private final ThrallTimer timer;
	private final ThrallInOneConfig config;
	private final Client client;
	private final SimulatedThrall simulated;

	private final MatchedFonts fonts = new MatchedFonts();
	/** The text for {@link #textTicks} ticks left. */
	private String text = "";
	private int textTicks = -1;

	@Inject
	ThrallTimerOverlay(ThrallTracker tracker, ThrallTimer timer, ThrallInOneConfig config, Client client,
		SimulatedThrall simulated)
	{
		this.tracker = tracker;
		this.timer = timer;
		this.config = config;
		this.client = client;
		this.simulated = simulated;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!config.timerEnabled())
		{
			return null;
		}
		Actor above = tracker.getOwned();
		int remaining = timer.getRemainingTicks();
		if (above == null || remaining < 0)
		{
			// Developer mode's Simulate Thrall, above your own character; -1 for players.
			remaining = simulated.remainingTicks(client.getTickCount());
			if (remaining < 0 || (above = client.getLocalPlayer()) == null)
			{
				return null;
			}
		}

		// The text changes at most once a tick; built then, not every frame.
		if (remaining != textTicks)
		{
			text = ThrallTimer.format(remaining);
			textTicks = remaining;
		}
		String text = this.text;
		int size = config.timerFontSize();
		// Set before placing the text, which centers it with the current font.
		fonts.apply(graphics, config.timerFont(), size);
		Point location = above.getCanvasTextLocation(graphics, text, above.getLogicalHeight() + 40);
		if (location != null)
		{
			drawOutlined(graphics, text, location.getX(), location.getY(), outlineWidth(size), timerColor(config, remaining));
		}
		return null;
	}

	/** Black outline width in pixels: one font pixel, so it keeps up as the text grows. */
	static int outlineWidth(int fontSize)
	{
		return Math.max(1, Math.round(fontSize / (float) BASE_FONT_SIZE));
	}

	/**
	 * Text with a black outline all round, so it reads on any ground. A 1 px outline is the four
	 * straight neighbours; wider ones add the diagonals to fill the corners.
	 */
	private static void drawOutlined(Graphics2D graphics, String text, int x, int y, int width, Color color)
	{
		graphics.setColor(Color.BLACK);
		graphics.drawString(text, x + width, y);
		graphics.drawString(text, x - width, y);
		graphics.drawString(text, x, y + width);
		graphics.drawString(text, x, y - width);
		if (width > 1)
		{
			graphics.drawString(text, x + width, y + width);
			graphics.drawString(text, x - width, y + width);
			graphics.drawString(text, x + width, y - width);
			graphics.drawString(text, x - width, y - width);
		}
		graphics.setColor(color);
		graphics.drawString(text, x, y);
	}

	private static Color timerColor(ThrallInOneConfig config, int remainingTicks)
	{
		// Compared in shown seconds, so every "5s" is the same color.
		return ThrallTimer.seconds(remainingTicks) <= config.timerWarnSeconds() ? config.timerWarnColor() : config.timerColor();
	}
}

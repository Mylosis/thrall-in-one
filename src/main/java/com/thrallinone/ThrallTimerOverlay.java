package com.thrallinone;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.Constants;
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
	private final Countdown countdown = new Countdown();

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
			countdown.reset();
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
				countdown.reset();
				return null;
			}
		}

		String text = countdown.text(remaining, client.getTickCount(), System.nanoTime());
		int size = config.timerFontSize();
		// Set before placing the text, which centers it with the current font.
		fonts.apply(graphics, config.timerFont(), size);
		Point location = above.getCanvasTextLocation(graphics, text, above.getLogicalHeight() + 40);
		if (location != null)
		{
			drawOutlined(graphics, text, location.getX(), location.getY(), outlineWidth(size), countdown.color(config));
		}
		return null;
	}

	/** Round between ticks so each number lasts about a second. Only game ticks can end the countdown. */
	static final class Countdown
	{
		private int lastTicks = -1;
		private int lastGameTick;
		private long tickStart;
		private int seconds = -1;
		private String text;

		void reset()
		{
			lastTicks = -1;
		}

		String text(int ticks, int gameTick, long nowNanos)
		{
			if (gameTick != lastGameTick || ticks != lastTicks)
			{
				lastGameTick = gameTick;
				tickStart = nowNanos;
			}
			int shown = displaySeconds(ticks, TimeUnit.NANOSECONDS.toMillis(nowNanos - tickStart));
			// A one-tick correction may repeat a count. Never undo a change the player already saw.
			if (ticks == lastTicks)
			{
				shown = Math.min(shown, seconds);
			}
			lastTicks = ticks;
			if (shown != seconds)
			{
				seconds = shown;
				text = seconds + "s";
			}
			return text;
		}

		Color color(ThrallInOneConfig config)
		{
			return seconds <= config.timerWarnSeconds() ? config.timerWarnColor() : config.timerColor();
		}
	}

	static int displaySeconds(int ticks, long elapsedMillis)
	{
		// During a stall, stop at the next tick's value. Keep 1s visible throughout the last tick.
		int withinTick = (int) Math.min(Constants.GAME_TICK_LENGTH, Math.max(0, elapsedMillis));
		int millis = ticks * Constants.GAME_TICK_LENGTH - withinTick;
		return ticks == 0 ? 0 : Math.max(1, (millis + 500) / 1000);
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
}

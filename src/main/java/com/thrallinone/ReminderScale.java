package com.thrallinone;

import java.awt.Dimension;

/**
 * The reminder boxes' size, as a percentage of the game's own text size. Set by Alt-dragging
 * the boxes (RuneLite's overlay resize) and kept as a percentage rather than as the dragged
 * rectangle, since the stack's shape changes with how many boxes are showing.
 */
final class ReminderScale
{
	static final int DEFAULT = 100;
	static final int MIN = 50;
	static final int MAX = 300;

	private ReminderScale()
	{
	}

	static int clamp(int percent)
	{
		return Math.max(MIN, Math.min(MAX, percent));
	}

	/**
	 * The size after a resize drag: the size at the start of the drag times how far the dragged
	 * rectangle moved from the boxes' bounds at the start, on the side that changed most (an edge
	 * drag changes one side, a corner drag both).
	 */
	static int afterDrag(int startPercent, Dimension start, Dimension dragged)
	{
		if (start.width <= 0 || start.height <= 0 || dragged.width <= 0 || dragged.height <= 0)
		{
			return startPercent;
		}
		double byWidth = dragged.width / (double) start.width;
		double byHeight = dragged.height / (double) start.height;
		double ratio = Math.abs(Math.log(byWidth)) >= Math.abs(Math.log(byHeight)) ? byWidth : byHeight;
		return clamp((int) Math.round(startPercent * ratio));
	}

	/** The bold font size for a percentage, in whole pixels so the text stays even. */
	static int fontSize(int percent)
	{
		return Math.max(8, Math.round(ThrallTimerOverlay.BASE_FONT_SIZE * clamp(percent) / 100f));
	}

	/**
	 * The icon area inside an icon tile: the 24 px tile less its 3 px margins
	 * at this font size, rounded to the nearest whole step of the 16 px icon
	 * art, so the icon is drawn doubled or tripled and fills it. The tile is
	 * built around this, so tiles grow in steps as Size changes.
	 */
	static int iconArea(int fontSize)
	{
		int wanted = scaled(TILE, fontSize) - 2 * scaled(TILE_PAD, fontSize);
		return ICON_STEP * Math.max(1, Math.round(wanted / (float) ICON_STEP));
	}

	/** An icon tile's side and margin at 100%, and the icon art's own size. */
	static final int TILE = 24;
	static final int TILE_PAD = 3;
	static final int ICON_STEP = 16;

	/** A spacing scaled to the font, never below one pixel. */
	static int scaled(int pixels, int fontSize)
	{
		return Math.max(1, Math.round(pixels * fontSize / (float) ThrallTimerOverlay.BASE_FONT_SIZE));
	}
}

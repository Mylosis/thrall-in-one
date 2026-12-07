package com.thrallinone;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import net.runelite.client.ui.FontManager;

/**
 * The three {@link TextFont}s at a pixel size, with capitals the same height
 * in each, so switching font changes the letters and not the size. A font's
 * size is nominal: at the same number the sans-serif's letters are taller
 * than the game font's, so Arial is sized to the game font's capital height.
 * One per overlay; fonts are derived once per size change, not every frame.
 * Draw thread.
 */
final class MatchedFonts
{
	/** A large size to measure the sans-serif's capital height at, for an accurate ratio. */
	private static final int ARIAL_REFERENCE_SIZE = 100;

	private int size = -1;
	private Font game;
	private Font plain;
	private Font arial;

	/** RuneScape Bold at this size: the one the others are matched to. */
	Font game(int size)
	{
		if (game == null || this.size != size)
		{
			Font base = FontManager.getRunescapeBoldFont();
			game = size == ThrallTimerOverlay.BASE_FONT_SIZE ? base : base.deriveFont((float) size);
			this.size = size;
			plain = null;
			arial = null;
		}
		return game;
	}

	/**
	 * Sets the font on the graphics, and smoothing for Arial (the game fonts
	 * are pixel fonts, sharpest drawn as they are), and returns it.
	 */
	Font apply(Graphics2D graphics, TextFont kind, int size)
	{
		Font font = font(kind, size, graphics.getFontRenderContext());
		if (kind == TextFont.ARIAL)
		{
			graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		}
		graphics.setFont(font);
		return font;
	}

	private Font font(TextFont kind, int size, FontRenderContext context)
	{
		Font bold = game(size);
		switch (kind)
		{
			case GAME_PLAIN:
				// RuneScape plain shares RuneScape Bold's capital height and line measurements.
				if (plain == null)
				{
					Font base = FontManager.getRunescapeFont();
					plain = size == ThrallTimerOverlay.BASE_FONT_SIZE ? base : base.deriveFont((float) size);
				}
				return plain;
			case ARIAL:
				if (arial == null)
				{
					Font reference = new Font(Font.SANS_SERIF, Font.BOLD, ARIAL_REFERENCE_SIZE);
					double gameCap = capHeight(bold, context);
					double sansCap = capHeight(reference, context);
					float matched = sansCap > 0 ? (float) (ARIAL_REFERENCE_SIZE * gameCap / sansCap) : bold.getSize2D();
					arial = reference.deriveFont(matched);
				}
				return arial;
			default:
				return bold;
		}
	}

	private static double capHeight(Font font, FontRenderContext context)
	{
		return font.createGlyphVector(context, "H").getVisualBounds().getHeight();
	}
}

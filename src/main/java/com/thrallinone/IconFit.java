package com.thrallinone;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import javax.annotation.Nullable;

/**
 * Fits a pixel-art icon into a square tile once, for drawing every frame
 * after: its empty border trimmed so the art itself fills the tile, then
 * scaled only by whole numbers, as the game enlarges its own sprites. Growing
 * repeats each pixel 2, 3 or more times, so edges stay sharp; art too big
 * for the tile is shrunk to a half, a third and so on, averaging the pixels.
 * Between whole steps the icon is a little smaller than its tile rather than
 * smeared to fill it.
 */
final class IconFit
{
	private IconFit()
	{
	}

	/**
	 * The icon trimmed and scaled by a whole number to fit a {@code box}-pixel
	 * square; null while it has nothing drawn yet (an item image still loading).
	 */
	@Nullable
	static BufferedImage fit(BufferedImage icon, int box)
	{
		BufferedImage art = trim(icon);
		if (art == null || box <= 0)
		{
			return null;
		}
		int width = art.getWidth();
		int height = art.getHeight();
		if (width <= box && height <= box)
		{
			int times = Math.min(box / width, box / height);
			return times == 1 ? art : resize(art, width * times, height * times,
				RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
		}
		int part = 2;
		while (width / part > box || height / part > box)
		{
			part++;
		}
		return resize(art, Math.max(1, width / part), Math.max(1, height / part),
			RenderingHints.VALUE_INTERPOLATION_BILINEAR);
	}

	/** The smallest part of the image with anything drawn in it, or null if it's all clear. */
	@Nullable
	static BufferedImage trim(BufferedImage image)
	{
		int left = image.getWidth();
		int top = image.getHeight();
		int right = -1;
		int bottom = -1;
		for (int y = 0; y < image.getHeight(); y++)
		{
			for (int x = 0; x < image.getWidth(); x++)
			{
				if ((image.getRGB(x, y) >>> 24) != 0)
				{
					left = Math.min(left, x);
					right = Math.max(right, x);
					top = Math.min(top, y);
					bottom = Math.max(bottom, y);
				}
			}
		}
		if (right < 0)
		{
			return null;
		}
		return image.getSubimage(left, top, right - left + 1, bottom - top + 1);
	}

	private static BufferedImage resize(BufferedImage image, int width, int height, Object interpolation)
	{
		BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = out.createGraphics();
		graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation);
		graphics.drawImage(image, 0, 0, width, height, null);
		graphics.dispose();
		return out;
	}
}

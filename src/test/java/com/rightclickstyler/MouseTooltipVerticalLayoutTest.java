package com.rightclickstyler;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Dimension;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.IndexedSprite;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The mouse tooltip centres the visible glyphs in its box, keeps its baseline whatever the text,
 * and only grows past 19px when a glyph, icon or shadow would not fit.
 */
public class MouseTooltipVerticalLayoutTest
{
	private static final Color BACKGROUND = new Color(0x808080);
	private static final Color TEXT = Color.WHITE;
	private static final int START_X = 3;
	private static final String FLAT = "HEIZdhkl0123";
	private static final RightClickStylerConfig CONFIG = new RightClickStylerConfig() {};
	private static final RightClickStylerConfig BOLD_RULE = new RightClickStylerConfig()
	{
		@Override
		public String highlightRules()
		{
			return "HEIZdhkl0123=#FF0000";
		}
	};

	private static Theme theme(FontChoice font, int size, boolean shadow)
	{
		return BuiltInThemes.find("classic").withBg(BACKGROUND).withOpacity(100).withText(TEXT)
			.withRadius(0).withShowBorder(false).withFont(font).withFontSize(size).withTextShadow(shadow);
	}

	private static List<Object[]> fonts()
	{
		return RenderingReferenceTest.variants();
	}

	private static final class Drawn
	{
		final BufferedImage image;
		final int width;
		final int height;

		Drawn(BufferedImage image, int width, int height)
		{
			this.image = image;
			this.width = width;
			this.height = height;
		}

		int firstInkRow(Color ignore)
		{
			for (int y = 0; y < height; y++)
			{
				if (rowHasInk(y, ignore))
				{
					return y;
				}
			}
			return -1;
		}

		int lastInkRow(Color ignore)
		{
			for (int y = height - 1; y >= 0; y--)
			{
				if (rowHasInk(y, ignore))
				{
					return y;
				}
			}
			return -1;
		}

		private boolean rowHasInk(int y, Color ignore)
		{
			for (int x = 0; x < image.getWidth(); x++)
			{
				int argb = image.getRGB(x, y);
				if ((argb >>> 24) != 0 && argb != BACKGROUND.getRGB() && (ignore == null || argb != ignore.getRGB()))
				{
					return true;
				}
			}
			return false;
		}
	}

	private static Drawn draw(Theme theme, RightClickStylerConfig config, String option, Client client)
	{
		BufferedImage image = new BufferedImage(400, 80, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		Dimension size;
		try
		{
			size = new MenuRenderer().renderTooltip(g, client, theme, config,
				new MenuRenderer.Row(option, "", MenuRenderer.TargetKind.OTHER), new Point(0, 0), 3);
		}
		finally
		{
			g.dispose();
		}
		return new Drawn(image, size.width, size.height);
	}

	@Test
	public void visibleGlyphsAreCentredInTheBoxForEveryFont()
	{
		for (Object[] f : fonts())
		{
			Drawn d = draw(theme((FontChoice) f[0], (Integer) f[1], false), CONFIG, FLAT, null);
			int above = d.firstInkRow(null);
			int below = d.height - 1 - d.lastInkRow(null);
			assertEquals(f[0] + "/" + f[1] + " height", 19, d.height);
			assertTrue(f[0] + "/" + f[1] + " margins " + above + "/" + below, Math.abs(above - below) <= 1);
		}
	}

	@Test
	public void baselineAndHeightDoNotChangeWithTheText()
	{
		for (Object[] f : fonts())
		{
			Theme theme = theme((FontChoice) f[0], (Integer) f[1], true);
			Drawn flat = draw(theme, CONFIG, "HEIZ0123", null);
			Drawn descenders = draw(theme, CONFIG, "HEIZ0123 gjpqy()[]", null);
			Drawn shortText = draw(theme, CONFIG, "H", null);
			String name = f[0] + "/" + f[1];
			assertEquals(name, flat.height, descenders.height);
			assertEquals(name, flat.height, shortText.height);
			assertEquals(name + " top", flat.firstInkRow(null), shortText.firstInkRow(null));
			assertEquals(name + " top", flat.firstInkRow(null), descenders.firstInkRow(null));
		}
	}

	@Test
	public void descendersBracketsAndShadowAreNeverClipped()
	{
		for (Object[] f : fonts())
		{
			assertNotClipped(theme((FontChoice) f[0], (Integer) f[1], true), "gjpqy()[] HEIZ");
		}
	}

	@Test
	public void boxGrowsOnlyWhenTheTextWouldNotFit()
	{
		for (Object[] f : fonts())
		{
			assertEquals("limits fit in 19px " + f[0] + "/" + f[1], 19,
				draw(theme((FontChoice) f[0], (Integer) f[1], true), CONFIG, "gjpqy()[]", null).height);
		}
		Theme large = theme(FontChoice.SANS, 40, true);
		Drawn grown = draw(large, CONFIG, "gjpqy()[] HEIZ", null);
		assertTrue("grew to " + grown.height, grown.height > 19);
		assertNotClipped(large, "gjpqy()[] HEIZ");
		Drawn smallAgain = draw(theme(FontChoice.RS_REGULAR, 12, true), CONFIG, "gjpqy()[]", null);
		assertEquals(19, smallAgain.height);
	}

	@Test
	public void highlightedBoldTextShareTheBaselineOfRegularText()
	{
		for (Object[] f : fonts())
		{
			Theme theme = theme((FontChoice) f[0], (Integer) f[1], false);
			Drawn highlighted = draw(theme, BOLD_RULE, FLAT, null);
			Drawn plain = draw(theme, BOLD_RULE, FLAT + " ", null);
			Drawn plainTarget = draw(theme, CONFIG, FLAT, null);
			String name = f[0] + "/" + f[1];
			assertEquals(name, 19, highlighted.height);
			// Bold highlight text and regular text must land on the same rows.
			assertTrue(name + " bold " + highlighted.lastInkRow(null) + " vs " + plain.lastInkRow(null),
				Math.abs(highlighted.lastInkRow(null) - plain.lastInkRow(null)) <= 1);
			assertEquals(name, highlighted.height, plainTarget.height);
		}
	}

	@Test
	public void modIconsStayInsideTheBox()
	{
		Client client = mock(Client.class);
		IndexedSprite sprite = mock(IndexedSprite.class);
		when(sprite.getWidth()).thenReturn(2);
		when(sprite.getHeight()).thenReturn(2);
		when(sprite.getPixels()).thenReturn(new byte[]{1, 1, 1, 1});
		when(sprite.getPalette()).thenReturn(new int[]{0, 0xFF00FF});
		when(client.getModIcons()).thenReturn(new IndexedSprite[]{sprite});
		for (Object[] f : fonts())
		{
			Theme theme = theme((FontChoice) f[0], (Integer) f[1], true);
			Drawn withIcon = draw(theme, CONFIG, "<img=0>" + FLAT, client);
			java.awt.FontMetrics metrics = new BufferedImage(1, 1, 2).createGraphics()
				.getFontMetrics(MenuRenderer.buildFont((FontChoice) f[0], (Integer) f[1]));
			int top = withIcon.firstInkRow(null);
			int magentaRows = 0;
			for (int y = 0; y < withIcon.height; y++)
			{
				if (withIcon.image.getRGB(START_X, y) == Color.MAGENTA.getRGB()
					|| withIcon.image.getRGB(START_X + 1, y) == Color.MAGENTA.getRGB())
				{
					magentaRows++;
				}
			}
			assertEquals(f[0] + "/" + f[1] + " icon fully drawn", metrics.getAscent(), magentaRows);
			assertTrue("icon starts inside the box", top >= 0);
			assertTrue(f[0] + "/" + f[1] + " height " + withIcon.height, withIcon.height >= 19);
		}
	}

	@Test
	public void baselineNudgeStillMovesTheTextWithoutResizingTheBox()
	{
		RightClickStylerConfig nudged = new RightClickStylerConfig()
		{
			@Override
			public int baselineNudge()
			{
				return 2;
			}
		};
		for (Object[] f : fonts())
		{
			Theme theme = theme((FontChoice) f[0], (Integer) f[1], false);
			Drawn centred = draw(theme, CONFIG, "HEIZ0123", null);
			Drawn moved = draw(theme, nudged, "HEIZ0123", null);
			String name = f[0] + "/" + f[1];
			assertEquals(name, centred.height, moved.height);
			assertEquals(name, centred.firstInkRow(null) + 2, moved.firstInkRow(null));
		}
	}

	/** Compares against the same text drawn unclipped at the baseline the tooltip chose. */
	private static void assertNotClipped(Theme theme, String text)
	{
		Drawn d = draw(theme, CONFIG, text, null);
		Font font = MenuRenderer.buildFont(theme.font, theme.fontSize);
		Drawn flat = draw(theme.withTextShadow(false), CONFIG, "H", null);
		FontRenderContext context = new BufferedImage(1, 1, 2).createGraphics().getFontRenderContext();
		java.awt.Rectangle h = font.createGlyphVector(context, "H").getPixelBounds(context, 0, 0);
		int baseline = flat.lastInkRow(null) + 1 - (h.y + h.height);

		BufferedImage reference = new BufferedImage(400, 200, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = reference.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setColor(BACKGROUND);
		g.fillRect(0, 0, 400, 200);
		g.setFont(font);
		if (theme.textShadow)
		{
			g.setColor(Color.BLACK);
			g.drawString(text, START_X + 1, 50 + baseline + 1);
		}
		g.setColor(TEXT);
		g.drawString(text, START_X, 50 + baseline);
		g.dispose();

		String name = theme.font + "/" + theme.fontSize;
		int boxInk = 0;
		for (int y = 0; y < d.height; y++)
		{
			for (int x = 0; x < d.width; x++)
			{
				if (d.image.getRGB(x, y) != BACKGROUND.getRGB())
				{
					boxInk++;
				}
			}
		}
		int referenceInk = 0;
		for (int y = 50; y < 50 + d.height; y++)
		{
			for (int x = 0; x < d.width; x++)
			{
				if (reference.getRGB(x, y) != BACKGROUND.getRGB())
				{
					referenceInk++;
				}
			}
		}
		int unclipped = 0;
		for (int y = 0; y < 200; y++)
		{
			for (int x = 0; x < d.width; x++)
			{
				if (reference.getRGB(x, y) != BACKGROUND.getRGB())
				{
					unclipped++;
				}
			}
		}
		assertEquals(name + " tooltip drew all of its ink", unclipped, boxInk);
		assertEquals(name + " ink lies within the box", unclipped, referenceInk);
	}
}

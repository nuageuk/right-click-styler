package com.rightclickstyler;

import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Assume;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;

/**
 * Pixel references captured from the released v1.2.0 renderer: every built-in theme at every
 * font choice, drawn as a menu with its header and a menu without a header. These must never
 * change, so menu rows and headers stay pixel-identical across releases. The tooltip is pinned to
 * v1.2.1, which centred its text on purpose; the v1.2.0 tooltip references are kept to show that.
 *
 * <p>The logical Sans and Serif fonts come from the platform, so their references only apply on
 * a machine whose fingerprint matches the recorded one.
 *
 * <p>Set the environment variable {@code RCS_WRITE_RENDER_GOLDEN} to a directory to capture new
 * references there instead of checking them. Never set it for a verification run.
 */
public class RenderingReferenceTest
{
	private static final String MENU_GOLDEN = "render-reference-menu.txt";
	private static final String RELEASED_TOOLTIP_GOLDEN = "render-reference-tooltip-v1.2.0.txt";
	private static final String TOOLTIP_GOLDEN = "render-reference-tooltip-v1.2.1.txt";
	private static final RightClickStylerConfig CONFIG = new RightClickStylerConfig() {};
	private static final Rectangle BOUNDS = new Rectangle(8, 8, 190, 8 + 19 + 15 * 6);
	private static final List<MenuRenderer.Row> ROWS = Arrays.asList(
		new MenuRenderer.Row("Attack", "<col=ffff00>Guard</col> <col=ffffff>(level-21)</col>", MenuRenderer.TargetKind.NPC),
		new MenuRenderer.Row("Pickpocket", "<col=ffff00>Gypsy</col>", MenuRenderer.TargetKind.NPC),
		new MenuRenderer.Row("Use", "<col=ff9040>Lobster</col>", MenuRenderer.TargetKind.ITEM),
		new MenuRenderer.Row("Walk here", "", MenuRenderer.TargetKind.OTHER),
		new MenuRenderer.Row("Examine", "<col=00ffff>Bank booth</col>", MenuRenderer.TargetKind.OBJECT),
		new MenuRenderer.Row("Cancel", "", MenuRenderer.TargetKind.OTHER));
	private static final List<MenuRenderer.Row> TOOLTIP_ROWS = Arrays.asList(ROWS.get(0), ROWS.get(1), ROWS.get(3));

	@Test
	public void menuRenderingMatchesTheReleasedReferences() throws Exception
	{
		Map<String, String> actual = menuHashes();
		if (!writeIfRequested(MENU_GOLDEN, actual))
		{
			compare(actual, golden(MENU_GOLDEN));
		}
	}

	@Test
	public void tooltipRenderingMatchesTheV121References() throws Exception
	{
		Map<String, String> actual = tooltipHashes();
		if (!writeIfRequested(TOOLTIP_GOLDEN, actual))
		{
			compare(actual, golden(TOOLTIP_GOLDEN));
		}
	}

	@Test
	public void runeScapeFontTooltipsDifferFromV120ByTheCentringFix() throws Exception
	{
		Map<String, String> actual = tooltipHashes();
		Map<String, String> released = golden(RELEASED_TOOLTIP_GOLDEN);
		int checked = 0;
		for (Map.Entry<String, String> entry : released.entrySet())
		{
			if (entry.getKey().contains("/Regular/") || entry.getKey().contains("/Small/")
				|| entry.getKey().contains("/Bold/"))
			{
				assertNotEquals(entry.getKey(), entry.getValue(), actual.get(entry.getKey()));
				checked++;
			}
		}
		assertEquals(BuiltInThemes.ALL.size() * 3, checked);
	}

	static List<Object[]> variants()
	{
		List<Object[]> variants = new ArrayList<>();
		for (FontChoice font : FontChoice.values())
		{
			if (font.isScalable())
			{
				for (int size = Limits.MIN_FONT_SIZE; size <= Limits.MAX_FONT_SIZE; size++)
				{
					variants.add(new Object[]{font, size});
				}
			}
			else
			{
				variants.add(new Object[]{font, 12});
			}
		}
		return variants;
	}

	static Map<String, String> menuHashes() throws Exception
	{
		Map<String, String> hashes = new LinkedHashMap<>();
		hashes.put("fingerprint", fingerprint());
		for (Theme base : BuiltInThemes.ALL)
		{
			for (Object[] variant : variants())
			{
				Theme theme = base.withFont((FontChoice) variant[0]).withFontSize((Integer) variant[1]);
				String key = base.id + "/" + variant[0] + "/" + variant[1];
				hashes.put(key + "/menu", hash(renderMenu(theme)));
				hashes.put(key + "/menu-no-header", hash(renderMenu(theme.withShowHeader(false))));
			}
		}
		return hashes;
	}

	static Map<String, String> tooltipHashes() throws Exception
	{
		Map<String, String> hashes = new LinkedHashMap<>();
		hashes.put("fingerprint", fingerprint());
		for (Theme base : BuiltInThemes.ALL)
		{
			for (Object[] variant : variants())
			{
				Theme theme = base.withFont((FontChoice) variant[0]).withFontSize((Integer) variant[1]);
				hashes.put(base.id + "/" + variant[0] + "/" + variant[1] + "/tooltip", hash(renderTooltips(theme)));
			}
		}
		return hashes;
	}

	static BufferedImage renderMenu(Theme theme)
	{
		BufferedImage image = new BufferedImage(210, 130, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = graphics(image);
		try
		{
			new MenuRenderer().render(g, null, theme, CONFIG, ROWS, BOUNDS, 1, 3);
		}
		finally
		{
			g.dispose();
		}
		return image;
	}

	static BufferedImage renderTooltips(Theme theme)
	{
		BufferedImage image = new BufferedImage(260, 30 * TOOLTIP_ROWS.size(), BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = graphics(image);
		try
		{
			MenuRenderer renderer = new MenuRenderer();
			for (int i = 0; i < TOOLTIP_ROWS.size(); i++)
			{
				renderer.renderTooltip(g, null, theme, CONFIG, TOOLTIP_ROWS.get(i), new Point(4, 4 + 30 * i), 3);
			}
		}
		finally
		{
			g.dispose();
		}
		return image;
	}

	private static Graphics2D graphics(BufferedImage image)
	{
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		return g;
	}

	/** Identifies the platform's logical fonts, which the Sans and Serif references depend on. */
	private static String fingerprint() throws Exception
	{
		BufferedImage image = new BufferedImage(260, 60, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = graphics(image);
		g.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 12));
		g.drawString("Sphinx of black quartz, judge my vow", 2, 18);
		g.setFont(new java.awt.Font(java.awt.Font.SERIF, java.awt.Font.BOLD, 13));
		g.drawString("Sphinx of black quartz, judge my vow", 2, 42);
		g.dispose();
		return hash(image);
	}

	private static String hash(BufferedImage image) throws Exception
	{
		MessageDigest digest = MessageDigest.getInstance("SHA-256");
		int[] row = new int[image.getWidth()];
		for (int y = 0; y < image.getHeight(); y++)
		{
			image.getRGB(0, y, row.length, 1, row, 0, row.length);
			for (int argb : row)
			{
				digest.update((byte) (argb >>> 24));
				digest.update((byte) (argb >>> 16));
				digest.update((byte) (argb >>> 8));
				digest.update((byte) argb);
			}
		}
		StringBuilder hex = new StringBuilder();
		for (byte b : digest.digest())
		{
			hex.append(String.format("%02x", b));
		}
		return hex.toString();
	}

	private static boolean writeIfRequested(String name, Map<String, String> hashes) throws IOException
	{
		String dir = System.getenv("RCS_WRITE_RENDER_GOLDEN");
		if (dir == null || dir.isEmpty())
		{
			return false;
		}
		StringBuilder out = new StringBuilder("# key<TAB>SHA-256 of the ARGB pixels\n");
		hashes.forEach((k, v) -> out.append(k).append('\t').append(v).append('\n'));
		Files.write(Paths.get(dir, name), out.toString().getBytes(StandardCharsets.UTF_8));
		return true;
	}

	private static void compare(Map<String, String> actual, Map<String, String> expected)
	{
		boolean sameFonts = actual.get("fingerprint").equals(expected.get("fingerprint"));
		Assume.assumeTrue("Sans and Serif references were captured on a different platform", sameFonts);
		int checked = 0;
		for (Map.Entry<String, String> entry : expected.entrySet())
		{
			assertEquals(entry.getKey(), entry.getValue(), actual.get(entry.getKey()));
			checked++;
		}
		assertEquals("every reference is checked", actual.size(), checked);
	}

	static Map<String, String> golden(String name) throws IOException
	{
		Map<String, String> map = new LinkedHashMap<>();
		try (InputStream in = RenderingReferenceTest.class.getResourceAsStream(name))
		{
			assertNotNull(name, in);
			BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
			for (String line; (line = reader.readLine()) != null; )
			{
				if (!line.isEmpty() && !line.startsWith("#"))
				{
					String[] parts = line.split("\t", 2);
					map.put(parts[0], parts[1]);
				}
			}
		}
		return map;
	}
}

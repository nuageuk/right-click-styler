package com.rightclickstyler;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Mouse Tooltip typography is profile-wide, independent of the active theme, and never reaches
 * menus, saved themes or the style shared with other plugins.
 */
public class TooltipTypographyTest
{
	private static final RightClickStylerConfig DEFAULTS = new RightClickStylerConfig() {};
	private static final MenuRenderer.Row ATTACK = new MenuRenderer.Row("Attack",
		"<col=ffff00>Guard</col> <col=ffffff>(level-21)</col>", MenuRenderer.TargetKind.NPC);
	private static final MenuRenderer.Row USE = new MenuRenderer.Row("Use", "<col=ff9040>Lobster</col>",
		MenuRenderer.TargetKind.ITEM);

	private static RightClickStylerConfig config(TooltipFont font, int size, boolean bold)
	{
		return new RightClickStylerConfig()
		{
			@Override
			public TooltipFont tooltipFont()
			{
				return font;
			}

			@Override
			public int tooltipFontSize()
			{
				return size;
			}

			@Override
			public boolean highlightsBold()
			{
				return bold;
			}
		};
	}

	private static int[] tooltip(MenuRenderer renderer, Theme theme, RightClickStylerConfig config, MenuRenderer.Row row)
	{
		BufferedImage image = new BufferedImage(220, 40, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		try
		{
			renderer.renderTooltip(g, null, theme, config, row, new Point(3, 3), 3);
		}
		finally
		{
			g.dispose();
		}
		return image.getRGB(0, 0, 220, 40, null, 0, 220);
	}

	private static int[] menu(Theme theme, RightClickStylerConfig config)
	{
		BufferedImage image = new BufferedImage(210, 130, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		try
		{
			new MenuRenderer().render(g, null, theme, config,
				Arrays.asList(ATTACK, USE), new Rectangle(8, 8, 190, 50), 1, 3);
		}
		finally
		{
			g.dispose();
		}
		return image.getRGB(0, 0, 210, 130, null, 0, 210);
	}

	@Test
	public void defaultsFollowTheMenuAndHoldTheDocumentedSize()
	{
		assertEquals(TooltipFont.SAME_AS_MENU, DEFAULTS.tooltipFont());
		assertEquals(12, DEFAULTS.tooltipFontSize());
		assertEquals("Same as menu", TooltipFont.SAME_AS_MENU.toString());
		assertEquals(Arrays.asList("Same as menu", "Regular", "Small", "Bold", "Sans", "Serif"),
			Arrays.asList(TooltipFont.values()).stream().map(Object::toString)
				.collect(java.util.stream.Collectors.toList()));
	}

	@Test
	public void everyTooltipFontMatchesAThemeUsingThatFont()
	{
		for (Theme base : BuiltInThemes.ALL)
		{
			for (Object[] variant : RenderingReferenceTest.variants())
			{
				FontChoice font = (FontChoice) variant[0];
				int size = (Integer) variant[1];
				TooltipFont choice = TooltipFont.valueOf(font.name());
				// Highlights off the bold face: the one difference between an explicit font and a theme font.
				RightClickStylerConfig explicit = config(choice, size, false);
				RightClickStylerConfig inherited = config(TooltipFont.SAME_AS_MENU, 12, false);
				for (MenuRenderer.Row row : Arrays.asList(ATTACK, USE))
				{
					assertArrayEquals(base.id + "/" + font + "/" + size,
						tooltip(new MenuRenderer(), base.withFont(font).withFontSize(size), inherited, row),
						tooltip(new MenuRenderer(), base, explicit, row));
				}
			}
		}
	}

	@Test
	public void sameAsMenuIsTheReleasedTooltipForEveryThemeFont()
	{
		for (Theme base : BuiltInThemes.ALL)
		{
			for (Object[] variant : RenderingReferenceTest.variants())
			{
				Theme theme = base.withFont((FontChoice) variant[0]).withFontSize((Integer) variant[1]);
				assertArrayEquals(tooltip(new MenuRenderer(), theme, DEFAULTS, ATTACK),
					tooltip(new MenuRenderer(), theme, config(TooltipFont.SAME_AS_MENU, 13, true), ATTACK));
			}
		}
	}

	@Test
	public void explicitFontOverridesBoldHighlightsButKeepsTheirColour()
	{
		Theme theme = BuiltInThemes.find("dark");
		int[] explicitRegular = tooltip(new MenuRenderer(), theme, config(TooltipFont.RS_REGULAR, 12, true), ATTACK);
		int[] regularNoBold = tooltip(new MenuRenderer(), theme.withFont(FontChoice.RS_REGULAR),
			config(TooltipFont.SAME_AS_MENU, 12, false), ATTACK);
		assertArrayEquals("explicit Regular beats the bold highlight", regularNoBold, explicitRegular);
		assertTrue("highlight colour is kept", contains(explicitRegular, 0xFFFF5C5C));
		int[] inherited = tooltip(new MenuRenderer(), theme, config(TooltipFont.SAME_AS_MENU, 12, true), ATTACK);
		assertFalse("inherited mode still bolds highlights", Arrays.equals(inherited, explicitRegular));
	}

	@Test
	public void sizeOnlyAppliesToScalableFontsAndIsClamped()
	{
		Theme theme = BuiltInThemes.find("dark");
		assertArrayEquals(tooltip(new MenuRenderer(), theme, config(TooltipFont.RS_SMALL, 11, true), USE),
			tooltip(new MenuRenderer(), theme, config(TooltipFont.RS_SMALL, 13, true), USE));
		assertArrayEquals("above the maximum is the maximum",
			tooltip(new MenuRenderer(), theme, config(TooltipFont.SANS, 13, true), USE),
			tooltip(new MenuRenderer(), theme, config(TooltipFont.SANS, 99, true), USE));
		assertArrayEquals("below the minimum is the minimum",
			tooltip(new MenuRenderer(), theme, config(TooltipFont.SERIF, 11, true), USE),
			tooltip(new MenuRenderer(), theme, config(TooltipFont.SERIF, -5, true), USE));
		assertFalse(Arrays.equals(tooltip(new MenuRenderer(), theme, config(TooltipFont.SANS, 11, true), USE),
			tooltip(new MenuRenderer(), theme, config(TooltipFont.SANS, 13, true), USE)));
	}

	@Test
	public void changingTheSettingTakesEffectOnTheSameRenderer()
	{
		Theme theme = BuiltInThemes.find("midnight");
		MenuRenderer renderer = new MenuRenderer();
		int[] inherited = tooltip(renderer, theme, DEFAULTS, ATTACK);
		int[] sans = tooltip(renderer, theme, config(TooltipFont.SANS, 12, true), ATTACK);
		assertFalse(Arrays.equals(inherited, sans));
		assertArrayEquals("back to Same as menu", inherited, tooltip(renderer, theme, DEFAULTS, ATTACK));
		int[] serif = tooltip(renderer, theme, config(TooltipFont.SERIF, 13, true), ATTACK);
		assertArrayEquals(tooltip(new MenuRenderer(), theme, config(TooltipFont.SERIF, 13, true), ATTACK), serif);
		// Another explicit font at the same size, on the same theme, is not served from the last one.
		assertArrayEquals(tooltip(new MenuRenderer(), theme, config(TooltipFont.SANS, 13, true), ATTACK),
			tooltip(renderer, theme, config(TooltipFont.SANS, 13, true), ATTACK));
		// A different active theme is picked up while the explicit font stays.
		Theme other = BuiltInThemes.find("light");
		assertArrayEquals(tooltip(new MenuRenderer(), other, config(TooltipFont.SERIF, 13, true), ATTACK),
			tooltip(renderer, other, config(TooltipFont.SERIF, 13, true), ATTACK));
		// Space collapsing follows the effective font, not the theme's.
		assertArrayEquals(tooltip(new MenuRenderer(), theme, config(TooltipFont.RS_BOLD, 12, true), ATTACK),
			tooltip(renderer, theme, config(TooltipFont.RS_BOLD, 12, true), ATTACK));
	}

	@Test
	public void tooltipTypographyNeverChangesMenus()
	{
		for (Theme theme : BuiltInThemes.ALL)
		{
			int[] released = menu(theme, DEFAULTS);
			for (TooltipFont font : TooltipFont.values())
			{
				assertArrayEquals(theme.id + "/" + font, released, menu(theme, config(font, 13, true)));
			}
		}
	}

	@Test
	public void sharedStyleAndSavedThemesIgnoreTooltipTypography() throws Exception
	{
		RuneLiteProfileStore store = RuneLiteProfileStore.released("main");
		ThemeManager manager = store.themeManager();
		String themes = store.get(RightClickStylerConfig.KEY_USER_THEMES);
		Theme active = manager.effectiveTheme();
		store.set(RightClickStylerConfig.KEY_TOOLTIP_FONT, TooltipFont.SERIF);
		store.set(RightClickStylerConfig.KEY_TOOLTIP_FONT_SIZE, 13);
		assertEquals("active theme font is untouched", active, manager.effectiveTheme());
		manager.reload();
		assertEquals(active.font, manager.effectiveTheme().font);
		assertEquals(themes, store.get(RightClickStylerConfig.KEY_USER_THEMES));
		assertFalse(manager.exportWorking().contains("tooltip"));
	}

	@Test
	public void settingsArePerProfileAndResetWithTheRest() throws Exception
	{
		RuneLiteProfileStore store = RuneLiteProfileStore.released("main", "alt");
		ThemeManager manager = store.themeManager();
		store.set(RightClickStylerConfig.KEY_TOOLTIP_FONT, TooltipFont.SANS);
		store.set(RightClickStylerConfig.KEY_TOOLTIP_FONT_SIZE, 11);
		assertEquals(TooltipFont.SANS, store.config().tooltipFont());
		store.switchTo("alt");
		assertEquals(TooltipFont.SAME_AS_MENU, store.config().tooltipFont());
		assertEquals(12, store.config().tooltipFontSize());
		store.switchTo("main");
		RightClickStylerPanel.resetAllSettings(store::unset, manager);
		assertEquals(TooltipFont.SAME_AS_MENU, store.config().tooltipFont());
		assertEquals(12, store.config().tooltipFontSize());
	}

	@Test
	public void unreadableStoredValuesFallBackToTheMenuFont()
	{
		RuneLiteProfileStore store = RuneLiteProfileStore.empty("main");
		store.setRaw(RightClickStylerConfig.KEY_TOOLTIP_FONT, "COMIC_SANS");
		store.setRaw(RightClickStylerConfig.KEY_TOOLTIP_FONT_SIZE, "big");
		assertEquals(TooltipFont.SAME_AS_MENU, store.config().tooltipFont());
		assertEquals(12, store.config().tooltipFontSize());
	}

	private static boolean contains(int[] pixels, int argb)
	{
		for (int pixel : pixels)
		{
			if (pixel == argb)
			{
				return true;
			}
		}
		return false;
	}
}

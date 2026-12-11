package com.rightclickstyler;

import com.google.gson.Gson;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.swing.DefaultListCellRenderer;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicHTML;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.ColorJButton;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.mock;

public class RightClickStylerPanelTest
{
	@Test
	public void disablesHtmlBeforeFirstThemeNameRender()
	{
		DefaultListCellRenderer renderer = RightClickStylerPanel.themeListCellRenderer();
		Theme theme = BuiltInThemes.find(BuiltInThemes.DEFAULT_ID)
			.withIdentity("literal", "<html>Rune Ω !?", false);

		Component component = renderer.getListCellRendererComponent(
			new JList<>(), theme, 0, false, false);

		assertEquals("<html>Rune Ω !?", ((JLabel) component).getText());
		assertNull(((JLabel) component).getClientProperty(BasicHTML.propertyKey));
	}

	@Test
	public void builtInMarkerDoesNotRequireAUnicodeGlyph()
	{
		JList<Theme> list = new JList<>();
		list.setFont(new Font(Font.DIALOG, Font.PLAIN, 12)
		{
			@Override
			public boolean canDisplay(int codePoint)
			{
				return codePoint < 128 && super.canDisplay(codePoint);
			}
		});
		DefaultListCellRenderer renderer = RightClickStylerPanel.themeListCellRenderer();
		Theme builtIn = BuiltInThemes.find(BuiltInThemes.DEFAULT_ID);
		JLabel label = (JLabel) renderer.getListCellRendererComponent(list, builtIn, 0, false, false);
		assertFalse("test font intentionally lacks the lock glyph", label.getFont().canDisplay(0x1F512));
		assertEquals("the theme name has no unsupported prefix", builtIn.name, label.getText());
		assertNotNull("built-in state still has a visible marker", label.getIcon());
		BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = image.createGraphics();
		try
		{
			label.setForeground(Color.WHITE);
			label.getIcon().paintIcon(label, graphics, 0, 0);
		}
		finally
		{
			graphics.dispose();
		}
		boolean painted = false;
		for (int y = 0; y < image.getHeight(); y++)
		{
			for (int x = 0; x < image.getWidth(); x++)
			{
				painted |= (image.getRGB(x, y) >>> 24) != 0;
			}
		}
		assertTrue("the marker paints without using a font", painted);
		Theme custom = builtIn.withIdentity("custom", "Custom", false);
		label = (JLabel) renderer.getListCellRendererComponent(list, custom, 1, false, false);
		assertEquals("Custom", label.getText());
		assertNull("renderer reuse clears the built-in icon", label.getIcon());
	}

	@Test
	public void actionIconsUseButtonForegroundAndScale() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			RightClickStylerPanel panel = newPanel();
			JButton more = moreButton(panel);
			JButton remove = firstRemoveButton(panel);
			assertEquals("More", more.getText());
			assertTrue(more.getText().chars().allMatch(c -> c < 128));
			assertTrue(remove.getText() == null || remove.getText().isEmpty());
			assertEquals("More theme actions", more.getToolTipText());
			assertEquals("Remove rule", remove.getToolTipText());
			for (JButton button : Arrays.asList(more, remove))
			{
				assertNotNull(button.getIcon());
				for (Color foreground : Arrays.asList(Color.BLACK, Color.WHITE))
				{
					int normalPixels = paintedPixels(button.getIcon(), button, foreground, 1);
					int scaledPixels = paintedPixels(button.getIcon(), button, foreground, 2);
					assertTrue("icon paints in the button foreground", normalPixels > 0);
					assertTrue("icon scales with the graphics transform", scaledPixels > normalPixels);
				}
			}
		});
	}

	@Test
	public void moreIconFollowsCopiedFeedback() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			RightClickStylerPanel panel = newPanel();
			JButton more = moreButton(panel);
			Icon icon = more.getIcon();
			panel.setMoreCopied(true);
			assertEquals("Copied!", more.getText());
			assertNull(more.getIcon());
			panel.setMoreCopied(false);
			assertEquals("More", more.getText());
			assertEquals(icon, more.getIcon());
		});
	}

	@Test
	public void removeIconKeepsRuleRemovalAction() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			RightClickStylerPanel panel = newPanel();
			JPanel rulesPanel = rulesPanel(panel);
			JPanel firstRule = (JPanel) rulesPanel.getComponent(0);
			int count = rulesPanel.getComponentCount();
			try
			{
				firstRemoveButton(panel).doClick();
			}
			catch (NullPointerException expected)
			{
				// This panel test has no ConfigManager; persistence follows removal.
			}
			assertEquals(count - 1, rulesPanel.getComponentCount());
			assertNull(firstRule.getParent());
		});
	}

	private static RightClickStylerPanel newPanel()
	{
		MutableTargetConfig config = new MutableTargetConfig();
		ThemeManager themes = new ThemeManager(() -> "[]", (key, value) -> {}, config, new Gson());
		return new RightClickStylerPanel(new LocalPlayerSnapshot(), themes, config, null, null);
	}

	private static JButton moreButton(RightClickStylerPanel panel)
	{
		JPanel themeRow = (JPanel) panel.getComponent(1);
		JPanel buttons = (JPanel) themeRow.getComponent(1);
		return (JButton) buttons.getComponent(3);
	}

	private static JPanel rulesPanel(RightClickStylerPanel panel)
	{
		CollapsibleSection highlights = (CollapsibleSection) panel.getComponent(5);
		JPanel body = (JPanel) highlights.getComponent(1);
		return (JPanel) body.getComponent(2);
	}

	private static JButton firstRemoveButton(RightClickStylerPanel panel)
	{
		JPanel rule = (JPanel) rulesPanel(panel).getComponent(0);
		JPanel actions = (JPanel) rule.getComponent(1);
		return (JButton) actions.getComponent(1);
	}

	private static int paintedPixels(Icon icon, JButton button, Color foreground, int scale)
	{
		BufferedImage image = new BufferedImage(icon.getIconWidth() * scale, icon.getIconHeight() * scale,
			BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = image.createGraphics();
		button.setForeground(foreground);
		try
		{
			graphics.scale(scale, scale);
			icon.paintIcon(button, graphics, 0, 0);
		}
		finally
		{
			graphics.dispose();
		}
		int painted = 0;
		for (int y = 0; y < image.getHeight(); y++)
		{
			for (int x = 0; x < image.getWidth(); x++)
			{
				int argb = image.getRGB(x, y);
				if ((argb >>> 24) != 0)
				{
					assertEquals("icon uses the current foreground", foreground.getRGB(), argb);
					painted++;
				}
			}
		}
		return painted;
	}

	@Test
	public void targetColourResetOnlyClearsTheFiveColourKeys()
	{
		List<String> cleared = new ArrayList<>();
		RightClickStylerPanel.resetTargetColourSettings(cleared::add);
		assertEquals(Arrays.asList(
			RightClickStylerConfig.KEY_NPC_COLOUR,
			RightClickStylerConfig.KEY_PLAYER_COLOUR,
			RightClickStylerConfig.KEY_ITEM_COLOUR,
			RightClickStylerConfig.KEY_OBJECT_COLOUR,
			RightClickStylerConfig.KEY_OTHER_COLOUR), cleared);
	}

	@Test
	public void targetControlsFollowModeAcrossReloadThemeSwitchAndReopen() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			MutableTargetConfig config = new MutableTargetConfig();
			ThemeManager themes = new ThemeManager(() -> "[]", (key, value) -> {}, config, new Gson());
			RightClickStylerPanel panel = new RightClickStylerPanel(
				new LocalPlayerSnapshot(), themes, config, null, null);
			assertTargetControls(panel, false, config);
			int gameModeHeight = targetModeRow(panel).getPreferredSize().height;

			config.mode = TargetMode.CUSTOM;
			panel.reloadFromConfig();
			assertTargetControls(panel, true, config);
			assertTrue("hidden explanation should not reserve space",
				gameModeHeight > targetModeRow(panel).getPreferredSize().height);
			JPanel themeRow = (JPanel) panel.getComponent(1);
			@SuppressWarnings("unchecked")
			JComboBox<Theme> themeCombo = (JComboBox<Theme>) themeRow.getComponent(0);
			themeCombo.setSelectedItem(BuiltInThemes.find("glass"));
			assertTargetControls(panel, true, config);

			config.mode = TargetMode.GAME;
			panel.reloadFromConfig();
			assertTargetControls(panel, false, config);
			RightClickStylerPanel reopened = new RightClickStylerPanel(
				new LocalPlayerSnapshot(), themes, config, null, null);
			assertTargetControls(reopened, false, config);
		});
	}

	@Test
	public void tooltipFontSizeIsOnlyEnabledForAnExplicitScalableFont() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			TooltipFont[] selected = {TooltipFont.SAME_AS_MENU};
			RightClickStylerConfig config = new RightClickStylerConfig()
			{
				@Override
				public TooltipFont tooltipFont()
				{
					return selected[0];
				}
			};
			ThemeManager themes = new ThemeManager(() -> "[]", (key, value) -> {}, config, new Gson());
			RightClickStylerPanel panel = new RightClickStylerPanel(
				new LocalPlayerSnapshot(), themes, config, null, null);
			// Tooltips is the ninth component added by the panel constructor.
			JPanel body = (JPanel) ((CollapsibleSection) panel.getComponent(8)).getComponent(1);
			JComboBox<?> font = (JComboBox<?>) ((JPanel) body.getComponent(1)).getComponent(1);
			Component size = ((JPanel) body.getComponent(2)).getComponent(1);
			for (TooltipFont choice : TooltipFont.values())
			{
				selected[0] = choice;
				panel.reloadFromConfig();
				assertEquals(choice, font.getSelectedItem());
				assertEquals(choice.name(), choice == TooltipFont.SANS || choice == TooltipFont.SERIF,
					size.isEnabled());
			}
		});
	}

	private static void assertTargetControls(RightClickStylerPanel panel, boolean enabled,
		MutableTargetConfig config)
	{
		// Targets is the seventh section added by the panel constructor.
		CollapsibleSection targets = (CollapsibleSection) panel.getComponent(6);
		JPanel body = (JPanel) targets.getComponent(1);
		JPanel modeRow = targetModeRow(panel);
		JComboBox<?> mode = (JComboBox<?>) modeRow.getComponent(1);
		assertEquals(config.mode, mode.getSelectedItem());
		JLabel explanation = (JLabel) ((BorderLayout) modeRow.getLayout())
			.getLayoutComponent(BorderLayout.SOUTH);
		assertEquals("Game colours active. Custom to edit.", explanation.getText());
		assertTrue("explanation fits even with a sidebar scrollbar",
			explanation.getPreferredSize().width <= PluginPanel.PANEL_WIDTH
				- 2 * PluginPanel.BORDER_OFFSET - PluginPanel.SCROLLBAR_WIDTH);
		assertEquals(!enabled, explanation.isVisible());
		for (int i = 0; i < 5; i++)
		{
			JPanel row = (JPanel) body.getComponent(i + 1);
			JLabel label = (JLabel) row.getComponent(0);
			ColorJButton button = (ColorJButton) row.getComponent(1);
			assertEquals(label.getText(), enabled, label.isEnabled());
			assertEquals(label.getText(), enabled, button.isEnabled());
			assertEquals(label.getText(), "#" + Integer.toHexString(config.colours[i].getRGB() & 0xFFFFFF)
				.toUpperCase(), button.getText());
			if (enabled)
			{
				assertEquals(label.getText(), config.colours[i], button.getColor());
			}
			else
			{
				assertNotEquals(label.getText(), config.colours[i], button.getColor());
				assertTrue(label.getText(), saturation(button.getColor()) < saturation(config.colours[i]));
			}
		}
		JButton reset = (JButton) body.getComponent(6);
		assertEquals(enabled, reset.isEnabled());
	}

	private static JPanel targetModeRow(RightClickStylerPanel panel)
	{
		CollapsibleSection targets = (CollapsibleSection) panel.getComponent(6);
		JPanel body = (JPanel) targets.getComponent(1);
		return (JPanel) body.getComponent(0);
	}

	private static float saturation(Color colour)
	{
		return Color.RGBtoHSB(colour.getRed(), colour.getGreen(), colour.getBlue(), null)[1];
	}

	private static final RightClickStylerConfig DEFAULTS = new RightClickStylerConfig() {};
	private static final RightClickStylerConfig CUSTOMISED = new RightClickStylerConfig()
	{
		@Override
		public Color itemColour()
		{
			return Color.MAGENTA;
		}

		@Override
		public Color higherLevelColour()
		{
			return Color.MAGENTA;
		}
	};

	@Test
	public void combatColourResetUnsetsOnlyTheLevelColours()
	{
		List<String> unset = new ArrayList<>();
		RightClickStylerPanel.resetCombatColourSettings(unset::add);
		assertEquals(Arrays.asList(RightClickStylerConfig.KEY_LOWER_LEVEL_COLOUR,
			RightClickStylerConfig.KEY_SAME_LEVEL_COLOUR, RightClickStylerConfig.KEY_HIGHER_LEVEL_COLOUR), unset);
		assertFalse(unset.contains(RightClickStylerConfig.KEY_COMBAT_LEVEL_MODE));
	}

	@Test
	public void targetColourResetKeepsTheTargetMode()
	{
		List<String> unset = new ArrayList<>();
		RightClickStylerPanel.resetTargetColourSettings(unset::add);
		assertEquals(5, unset.size());
		assertFalse(unset.contains(RightClickStylerConfig.KEY_TARGET_MODE));
	}

	@Test
	public void cancelledColourResetChangesNothing()
	{
		int[] asked = {0};
		boolean reset = RightClickStylerPanel.resetColoursIfConfirmed(
			RightClickStylerPanel.combatColours(CUSTOMISED), RightClickStylerPanel.combatColours(DEFAULTS),
			() ->
			{
				asked[0]++;
				return false;
			}, () -> fail("reset after Cancel"));
		assertFalse(reset);
		assertEquals(1, asked[0]);
	}

	@Test
	public void confirmedColourResetRunsTheReset()
	{
		int[] resets = {0};
		assertTrue(RightClickStylerPanel.resetColoursIfConfirmed(
			RightClickStylerPanel.targetColours(CUSTOMISED), RightClickStylerPanel.targetColours(DEFAULTS),
			() -> true, () -> resets[0]++));
		assertEquals(1, resets[0]);
	}

	@Test
	public void colourResetAtDefaultsDoesNotAsk()
	{
		BooleanSupplier neverAsk = () ->
		{
			throw new AssertionError("asked to confirm with nothing to reset");
		};
		assertFalse(RightClickStylerPanel.resetColoursIfConfirmed(RightClickStylerPanel.targetColours(DEFAULTS),
			RightClickStylerPanel.targetColours(DEFAULTS), neverAsk, () -> fail("reset at defaults")));
		assertFalse(RightClickStylerPanel.resetColoursIfConfirmed(RightClickStylerPanel.combatColours(DEFAULTS),
			RightClickStylerPanel.combatColours(DEFAULTS), neverAsk, () -> fail("reset at defaults")));
	}

	@Test
	public void cancelledRevertKeepsTheUnsavedEdits()
	{
		ThemeManager themes = themeManager();
		Theme edited = themes.effectiveTheme().withText(Color.MAGENTA);
		themes.setWorking(edited);

		assertFalse(RightClickStylerPanel.revertEdits(themes, () -> false));
		assertSame(edited, themes.effectiveTheme());
		assertTrue(themes.isEdited());
	}

	@Test
	public void confirmedRevertRestoresTheSavedTheme()
	{
		ThemeManager themes = themeManager();
		themes.setWorking(themes.effectiveTheme().withText(Color.MAGENTA));

		assertTrue(RightClickStylerPanel.revertEdits(themes, () -> true));
		assertFalse(themes.isEdited());
		assertTrue(themes.effectiveTheme().sameStyle(themes.active()));
	}

	@Test
	public void revertWithoutUnsavedEditsDoesNotAsk()
	{
		ThemeManager themes = themeManager();
		assertTrue(RightClickStylerPanel.revertEdits(themes, () ->
		{
			throw new AssertionError("asked to confirm with nothing to discard");
		}));
		assertFalse(themes.isEdited());
	}

	private static ThemeManager themeManager()
	{
		return new ThemeManager(() -> null, (key, value) ->
		{
		}, mock(RightClickStylerConfig.class), new Gson());
	}

	private static final class MutableTargetConfig implements RightClickStylerConfig
	{
		private TargetMode mode = TargetMode.GAME;
		private final Color[] colours = {
			new Color(0x110022), new Color(0x220033), new Color(0x3300FF),
			new Color(0x440055), new Color(0x550066)
		};

		@Override
		public TargetMode targetMode()
		{
			return mode;
		}

		@Override
		public Color npcColour()
		{
			return colours[0];
		}

		@Override
		public Color playerColour()
		{
			return colours[1];
		}

		@Override
		public Color itemColour()
		{
			return colours[2];
		}

		@Override
		public Color objectColour()
		{
			return colours[3];
		}

		@Override
		public Color otherColour()
		{
			return colours[4];
		}
	}
}

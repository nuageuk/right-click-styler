package com.rightclickstyler;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.Assume;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Upgrading from v1.2.0. The fixtures were written by the compiled v1.2.0 release, which shares its
 * theme storage with v1.1.0 to v1.1.2, so they stand for every release from v1.1.0 onwards.
 */
public class V120UpgradeCompatibilityTest
{
	@Test
	public void loadingAProfileWritesNothingAndKeepsEveryTheme() throws IOException
	{
		RuneLiteProfileStore store = RuneLiteProfileStore.released("v1.2.0");
		Map<String, String> before = store.snapshot("v1.2.0");
		store.clearWrites();
		ThemeManager manager = store.themeManager();

		assertTrue("nothing is migrated or rewritten", store.writes().isEmpty());
		assertEquals(before, store.snapshot("v1.2.0"));
		List<String[]> exports = exports();
		assertEquals(exports.size() - 1, manager.userThemes().size());
		for (int i = 0; i < manager.userThemes().size(); i++)
		{
			assertEquals(exports.get(i)[0], manager.userThemes().get(i).id);
			assertEquals(exports.get(i)[1], manager.userThemes().get(i).name);
		}
		assertEquals(exports.get(1)[0], manager.activeId());
		assertEquals(exports.get(1)[1], manager.active().name);
	}

	/** Identical strings mean v1.2.0 can import and re-read everything this build writes. */
	@Test
	public void exportsAndResavedStorageAreByteIdenticalToV120() throws IOException
	{
		RuneLiteProfileStore store = RuneLiteProfileStore.released("v1.2.0");
		ThemeManager manager = store.themeManager();
		String stored = store.get(RightClickStylerConfig.KEY_USER_THEMES);
		List<String[]> exports = exports();
		for (String[] export : exports.subList(0, exports.size() - 1))
		{
			manager.applyTheme(export[0]);
			assertEquals(export[1], export[2], manager.exportWorking());
			manager.save();
			assertEquals("saving " + export[1], stored, store.get(RightClickStylerConfig.KEY_USER_THEMES));
		}
		manager.applyTheme(exports.get(1)[0]);
		manager.setWorking(manager.effectiveTheme().withRadius(1).withHoverOpacity(42));
		assertEquals("unsaved edits export as before", exports.get(exports.size() - 1)[2], manager.exportWorking());
	}

	@Test
	public void v120ExportsImportWithEveryProperty() throws IOException
	{
		ThemeManager source = RuneLiteProfileStore.released("v1.2.0").themeManager();
		List<String[]> exports = exports();
		for (String[] export : exports.subList(0, exports.size() - 1))
		{
			ThemeManager target = RuneLiteProfileStore.empty("fresh").themeManager();
			assertNull(export[1], target.importTheme(export[2]));
			source.applyTheme(export[0]);
			assertTrue(export[1], source.active().sameStyle(target.active()));
			assertEquals(export[1], target.active().name);
		}
	}

	@Test
	public void globalSettingsAreUnchangedAndTooltipTypographyFollowsTheMenu() throws IOException
	{
		RightClickStylerConfig config = RuneLiteProfileStore.released("v1.2.0").config();
		assertEquals(false, config.showSidebarButton());
		assertEquals(false, config.themeMouseTooltips());
		assertEquals(true, config.highlightsEnabled());
		assertEquals(false, config.highlightsBold());
		assertEquals("Attack=#112233\nTake=#445566", config.highlightRules());
		assertEquals(TargetMode.CUSTOM, config.targetMode());
		assertEquals(new Color(0x123456), config.npcColour());
		assertEquals(new Color(0x234567), config.playerColour());
		assertEquals(new Color(0x345678), config.itemColour());
		assertEquals(new Color(0x456789), config.objectColour());
		assertEquals(new Color(0x56789A), config.otherColour());
		assertEquals(CombatLevelMode.CUSTOM, config.combatLevelMode());
		assertEquals(new Color(0x6789AB), config.lowerLevelColour());
		assertEquals(new Color(0x789ABC), config.sameLevelColour());
		assertEquals(new Color(0x89ABCD), config.higherLevelColour());
		assertEquals(7, config.textOffsetX());
		assertEquals(-2, config.baselineNudge());
		assertEquals(false, config.showHitRows());
		assertEquals(TooltipFont.SAME_AS_MENU, config.tooltipFont());
		assertEquals(12, config.tooltipFontSize());
	}

	@Test
	public void customThemeMenusRenderAsTheyDidInV120() throws Exception
	{
		RuneLiteProfileStore store = RuneLiteProfileStore.released("v1.2.0");
		ThemeManager manager = store.themeManager();
		List<String[]> expected = lines("released/released-pixels-v1.2.0.txt");
		Assume.assumeTrue("Sans and Serif references were captured on a different platform",
			expected.get(0)[1].equals(RenderingReferenceTest.menuHashes().get("fingerprint")));
		assertEquals(manager.userThemes().size() + 1, expected.size());
		for (String[] line : expected.subList(1, expected.size()))
		{
			manager.applyTheme(line[0]);
			assertEquals(manager.active().name, line[1], menuHash(manager.active(), store.config()));
		}
	}

	private static String menuHash(Theme theme, RightClickStylerConfig config) throws Exception
	{
		BufferedImage image = new BufferedImage(210, 130, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		new MenuRenderer().render(g, null, theme, config, Arrays.asList(
			new MenuRenderer.Row("Attack", "<col=ffff00>Guard</col> <col=ffffff>(level-21)</col>", MenuRenderer.TargetKind.NPC),
			new MenuRenderer.Row("Take", "<col=ff9040>Lobster</col>", MenuRenderer.TargetKind.ITEM),
			new MenuRenderer.Row("Walk here", "", MenuRenderer.TargetKind.OTHER)),
			new Rectangle(8, 8, 190, 19 + 15 * 3 + 8), 1, 3);
		g.dispose();
		MessageDigest digest = MessageDigest.getInstance("SHA-256");
		for (int argb : image.getRGB(0, 0, 210, 130, null, 0, 210))
		{
			digest.update((byte) (argb >>> 24));
			digest.update((byte) (argb >>> 16));
			digest.update((byte) (argb >>> 8));
			digest.update((byte) argb);
		}
		StringBuilder hex = new StringBuilder();
		for (byte b : digest.digest())
		{
			hex.append(String.format("%02x", b));
		}
		return hex.toString();
	}

	private static List<String[]> exports() throws IOException
	{
		return lines("released/released-exports-v1.2.0.txt");
	}

	private static List<String[]> lines(String resource) throws IOException
	{
		List<String[]> lines = new ArrayList<>();
		try (InputStream in = V120UpgradeCompatibilityTest.class.getResourceAsStream(resource))
		{
			assertNotNull(resource, in);
			BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
			for (String line; (line = reader.readLine()) != null; )
			{
				if (!line.isEmpty() && !line.startsWith("#"))
				{
					lines.add(line.split("\t"));
				}
			}
		}
		return lines;
	}
}

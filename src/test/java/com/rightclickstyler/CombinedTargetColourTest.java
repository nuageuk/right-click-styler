package com.rightclickstyler;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetType;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class CombinedTargetColourTest
{
	private static final Color ITEM = new Color(0xCC33DD);
	private static final Color NPC = new Color(0x44DD55);
	private static final Color PLAYER = new Color(0x3366EE);
	private static final Color OBJECT = new Color(0xDD4444);
	private static final Color NATIVE_ITEM = new Color(0xFF9040);
	private static final Color THIRD_PARTY = new Color(0x39C949);
	private static final int GRACEFUL_TOP = 11854;
	private static final String TWO_ITEMS = "<col=ff9040>Rune pouch</col><col=ffffff> -> "
		+ "<col=ff9040>Drakan's medallion";
	private static final RightClickStylerConfig CUSTOM = new RightClickStylerConfig()
	{
		@Override public TargetMode targetMode() { return TargetMode.CUSTOM; }
		@Override public Color itemColour() { return ITEM; }
		@Override public Color npcColour() { return NPC; }
		@Override public Color playerColour() { return PLAYER; }
		@Override public Color objectColour() { return OBJECT; }
	};

	@Test
	public void inventoryItemOnInventoryItemColoursBothNames()
	{
		Widget selected = widget(InterfaceID.Inventory.ITEMS, -1, WidgetType.GRAPHIC);
		MenuEntry entry = entry(MenuAction.WIDGET_TARGET_ON_WIDGET, 22400, null, TWO_ITEMS, null);
		MenuRenderer.Row row = row(entry, selected);
		assertEquals(MenuRenderer.TargetKind.ITEM, row.kind());
		assertEquals(MenuRenderer.TargetKind.ITEM, row.sourceKind());
		BufferedImage image = render(row, CUSTOM);
		assertTrue(hasColour(image, ITEM));
		assertTrue(hasColour(image, Color.WHITE));
		assertFalse(hasColour(image, NATIVE_ITEM));

	}

	@Test
	public void inventoryItemOnWornItemColoursBothNames()
	{
		// Using an item on worn equipment targets the equipment tab's slot layer, as its Remove
		// and Examine ops do: the entry has no item id of its own; the worn item is child 1.
		Widget selected = widget(InterfaceID.Inventory.ITEMS, -1, WidgetType.GRAPHIC);
		String target = "<col=ff9040>Dust rune</col><col=ffffff> -> <col=ff9040>Graceful top";
		MenuEntry entry = entry(MenuAction.WIDGET_TARGET_ON_WIDGET, -1,
			wornSlot(InterfaceID.Wornitems.SLOT4, GRACEFUL_TOP), target, null);
		assertEquals(GRACEFUL_TOP, MenuOverlay.heldItemId(entry));
		assertTrue("the overlay must read the selected widget",
			MenuOverlay.requiresSelectedWidget(new MenuEntry[]{entry}));
		MenuRenderer.Row row = row(entry, selected);
		assertEquals(MenuRenderer.TargetKind.ITEM, row.kind());
		assertEquals(MenuRenderer.TargetKind.ITEM, row.sourceKind());
		BufferedImage image = render(row, CUSTOM);
		assertTrue(hasColour(image, ITEM));
		assertTrue(hasColour(image, Color.WHITE));
		assertFalse(hasColour(image, NATIVE_ITEM));

		BufferedImage game = render(row, new RightClickStylerConfig() { });
		assertTrue("Game mode keeps the native item colours", hasColour(game, NATIVE_ITEM));
		assertFalse(hasColour(game, ITEM));

		String override = "<col=ff9040>Dust rune</col><col=ffffff> -> <col=39c949>Graceful top";
		BufferedImage overridden = render(row(entry(MenuAction.WIDGET_TARGET_ON_WIDGET, -1,
			wornSlot(InterfaceID.Wornitems.SLOT4, GRACEFUL_TOP), override, null), selected), CUSTOM);
		assertTrue("an intentional third-party colour wins", hasColour(overridden, THIRD_PARTY));
		assertTrue("the native source is still recoloured", hasColour(overridden, ITEM));
		assertFalse(hasColour(overridden, NATIVE_ITEM));

		Widget spell = widget(0x12340000, -1, WidgetType.GRAPHIC);
		String cast = "<col=39c949>Spell</col><col=ffffff> -> <col=ff9040>Graceful top";
		MenuRenderer.Row spellRow = row(entry(MenuAction.WIDGET_TARGET_ON_WIDGET, -1,
			wornSlot(InterfaceID.Wornitems.SLOT4, GRACEFUL_TOP), cast, null), spell);
		assertEquals(MenuRenderer.TargetKind.ITEM, spellRow.kind());
		assertEquals(MenuRenderer.TargetKind.OTHER, spellRow.sourceKind());
		BufferedImage spellImage = render(spellRow, CUSTOM);
		assertTrue("a non-item source keeps its colour", hasColour(spellImage, THIRD_PARTY));
		assertTrue(hasColour(spellImage, ITEM));
		assertFalse(hasColour(spellImage, NATIVE_ITEM));
	}

	@Test
	public void targetingAnEmptySlotOrOtherEquipmentComponentKeepsTheNativeFallback()
	{
		Widget selected = widget(InterfaceID.Inventory.ITEMS, -1, WidgetType.GRAPHIC);
		String target = "<col=ff9040>Dust rune</col><col=ffffff> -> <col=ff9040>Graceful top";
		MenuEntry[] entries = {
			entry(MenuAction.WIDGET_TARGET_ON_WIDGET, -1, null, target, null),
			entry(MenuAction.WIDGET_TARGET_ON_WIDGET, -1, wornSlot(InterfaceID.Wornitems.SLOT4, -1), target, null),
			entry(MenuAction.WIDGET_TARGET_ON_WIDGET, -1,
				wornSlot(InterfaceID.Wornitems.EQUIPMENT, GRACEFUL_TOP), target, null),
			entry(MenuAction.WIDGET_TARGET_ON_WIDGET, -1,
				wornSlot(InterfaceID.Bankmain.WORNSLOT0, GRACEFUL_TOP), target, null)};
		for (int i = 0; i < entries.length; i++)
		{
			assertEquals("case " + i, -1, MenuOverlay.heldItemId(entries[i]));
			assertFalse("case " + i, MenuOverlay.requiresSelectedWidget(new MenuEntry[]{entries[i]}));
			MenuRenderer.Row row = row(entries[i], selected);
			assertEquals("case " + i, MenuRenderer.TargetKind.OTHER, row.kind());
			assertNull("case " + i, row.sourceKind());
			BufferedImage image = render(row, CUSTOM);
			assertTrue("case " + i, hasColour(image, NATIVE_ITEM));
			assertFalse("case " + i, hasColour(image, ITEM));
		}
	}

	@Test
	public void nativeItemSourcesAndDifferentDestinationsGetIndependentColours()
	{
		Widget selected = widget(InterfaceID.Inventory.ITEMS, -1, WidgetType.GRAPHIC);
		checkPair(MenuAction.WIDGET_TARGET_ON_GROUND_ITEM, -1, "Ground item (3)",
			"ff9040", MenuRenderer.TargetKind.ITEM, ITEM, selected);
		checkPair(MenuAction.WIDGET_TARGET_ON_NPC, -1, "Guard (level-21)",
			"ffff00", MenuRenderer.TargetKind.NPC, NPC, selected);
		checkPair(MenuAction.WIDGET_TARGET_ON_PLAYER, -1, "Player",
			"ffffff", MenuRenderer.TargetKind.PLAYER, PLAYER, selected);
		checkPair(MenuAction.WIDGET_TARGET_ON_GAME_OBJECT, -1, "Door",
			"00ffff", MenuRenderer.TargetKind.OBJECT, OBJECT, selected);
	}

	@Test
	public void spellOnItemKeepsSpellColourAndColoursRecipient()
	{
		Widget spell = widget(0x12340000, -1, WidgetType.GRAPHIC);
		String target = "<col=39c949>High Level Alchemy</col><col=ffffff> -> <col=ff9040>Rune pouch";
		MenuRenderer.Row row = row(entry(MenuAction.WIDGET_TARGET_ON_WIDGET, 12791, null, target, null), spell);
		assertEquals(MenuRenderer.TargetKind.OTHER, row.sourceKind());
		BufferedImage image = render(row, CUSTOM);
		assertTrue(hasColour(image, THIRD_PARTY));
		assertTrue(hasColour(image, ITEM));
		assertFalse(hasColour(image, NATIVE_ITEM));
		assertNull(MenuOverlay.interactionSourceKind(
			entry(MenuAction.WIDGET_TARGET_ON_WIDGET, 12791, null, target, null), null));
	}

	@Test
	public void thirdPartyOverridesAndMetadataSuffixesRemainIntact()
	{
		Widget selected = widget(InterfaceID.Inventory.ITEMS, -1, WidgetType.GRAPHIC);
		String override = "<col=39c949>Rune pouch</col><col=ffffff> -> "
			+ "<col=dfab23>Drakan's medallion";
		BufferedImage overridden = render(row(entry(MenuAction.WIDGET_TARGET_ON_WIDGET, 22400,
			null, override, null), selected), CUSTOM);
		assertTrue(hasColour(overridden, THIRD_PARTY));
		assertTrue(hasColour(overridden, new Color(0xDFAB23)));
		assertFalse(hasColour(overridden, ITEM));

		String suffix = "<col=ff9040>Rune pouch<col=dfab23> (ID: 12791)</col>"
			+ "<col=ffffff> -> <col=ff9040>Drakan's medallion"
			+ "<col=ff9040> (ID: 22400)";
		BufferedImage suffixed = render(row(entry(MenuAction.WIDGET_TARGET_ON_WIDGET, 22400,
			null, suffix, null), selected), CUSTOM);
		assertTrue(hasColour(suffixed, ITEM));
		assertTrue(hasColour(suffixed, new Color(0xDFAB23)));
		assertTrue("later native-colour metadata stays explicit", hasColour(suffixed, NATIVE_ITEM));
	}

	@Test
	public void gameModeKeepsBothNativeItemColours()
	{
		MenuRenderer.Row row = row(entry(MenuAction.ITEM_USE_ON_ITEM, 22400, null, TWO_ITEMS, null), null);
		assertEquals(MenuRenderer.TargetKind.ITEM, row.sourceKind());
		BufferedImage image = render(row, new RightClickStylerConfig() { });
		assertTrue(hasColour(image, NATIVE_ITEM));
		assertTrue(hasColour(image, Color.WHITE));
		assertFalse(hasColour(image, ITEM));
	}

	@Test
	public void copiedAndNestedSubmenuTargetsKeepVerifiedItemContext()
	{
		Widget selected = widget(InterfaceID.Inventory.ITEMS, -1, WidgetType.GRAPHIC);
		Menu child = menu(180, 20, entry(MenuAction.RUNELITE, -1, null, TWO_ITEMS, null));
		MenuEntry copy = entry(MenuAction.RUNELITE, -1, null, TWO_ITEMS, child);
		MenuEntry nativeEntry = entry(MenuAction.WIDGET_TARGET_ON_WIDGET, 22400, null, TWO_ITEMS, null);
		Menu root = menu(10, 10, nativeEntry, copy);
		SubmenuTree tree = SubmenuTree.capture(root);
		List<MenuRenderer.Row> rootRows = new ArrayList<>();
		MenuOverlay.fillMenuRows(tree.nodes.get(0), null, rootRows, new ArrayList<>(), selected);
		MenuRenderer.Row parent = MenuOverlay.openingRow(tree, tree.nodes.get(1),
			tree.nodes.get(0), rootRows);
		assertEquals(MenuRenderer.TargetKind.ITEM, parent.kind());
		assertEquals(MenuRenderer.TargetKind.ITEM, parent.sourceKind());
		List<MenuRenderer.Row> childRows = new ArrayList<>();
		assertEquals(MenuRenderer.TargetKind.ITEM,
			MenuOverlay.fillMenuRows(tree.nodes.get(1), parent, childRows, new ArrayList<>(), selected));
		assertEquals(MenuRenderer.TargetKind.ITEM, childRows.get(0).sourceKind());
		assertFalse(hasColour(render(parent, CUSTOM), NATIVE_ITEM));
		assertFalse(hasColour(render(childRows.get(0), CUSTOM), NATIVE_ITEM));
		BufferedImage header = renderHeader(TWO_ITEMS, parent.kind(), parent.sourceKind());
		assertTrue(hasHeaderColour(header, ITEM));
		assertFalse(hasHeaderColour(header, NATIVE_ITEM));
	}

	@Test
	public void malformedConnectorAndUnmatchedPluginEntryUseExistingSafePath()
	{
		Widget selected = widget(InterfaceID.Inventory.ITEMS, -1, WidgetType.GRAPHIC);
		String malformed = "<col=ff9040>Rune pouch -> <col=ff9040>Drakan's medallion";
		BufferedImage fallback = render(row(entry(MenuAction.WIDGET_TARGET_ON_WIDGET, 22400,
			null, malformed, null), selected), CUSTOM);
		assertTrue(hasColour(fallback, ITEM));
		assertTrue(hasColour(fallback, NATIVE_ITEM));

		Menu pluginChild = menu(180, 20, entry(MenuAction.RUNELITE, -1, null, "Plugin", null));
		MenuRenderer.Row unmatched = row(entry(MenuAction.RUNELITE, -1, null, TWO_ITEMS,
			pluginChild), selected);
		assertEquals(MenuRenderer.TargetKind.OTHER, unmatched.kind());
		assertNull(unmatched.sourceKind());
		BufferedImage plugin = render(unmatched, CUSTOM);
		assertTrue(hasColour(plugin, NATIVE_ITEM));
		assertFalse(hasColour(plugin, ITEM));
	}

	@Test
	public void singleTargetsAndCacheContextRemainCorrect()
	{
		MenuRenderer.Row single = new MenuRenderer.Row("", "<col=ff9040>Rune pouch",
			MenuRenderer.TargetKind.ITEM);
		assertTrue(hasColour(render(single, CUSTOM), ITEM));
		assertFalse(hasColour(render(single, CUSTOM), NATIVE_ITEM));
		MenuRenderer.Row explicit = new MenuRenderer.Row("", "<col=39c949>Rune pouch",
			MenuRenderer.TargetKind.ITEM);
		assertTrue(hasColour(render(explicit, CUSTOM), THIRD_PARTY));

		Rectangle bounds = new Rectangle(0, 0, 800, 40);
		MenuRenderer.Row paired = new MenuRenderer.Row("", TWO_ITEMS, MenuRenderer.TargetKind.ITEM);
		paired.sourceKind(MenuRenderer.TargetKind.ITEM);
		MenuRenderer.Row unpaired = new MenuRenderer.Row("", TWO_ITEMS, MenuRenderer.TargetKind.ITEM);
		SubmenuImageCache.Menu a = SubmenuImageCache.menu(bounds, "Choose Option", 0, -1,
			Collections.singletonList(paired));
		SubmenuImageCache.Menu b = SubmenuImageCache.menu(bounds, "Choose Option", 0, -1,
			Collections.singletonList(unpaired));
		assertEquals(SubmenuImageCache.Miss.ROWS,
			SubmenuImageCache.menusDifference(new SubmenuImageCache.Menu[]{a},
				new SubmenuImageCache.Menu[]{b}));
		SubmenuImageCache.Menu headerA = SubmenuImageCache.menu(bounds, TWO_ITEMS,
			MenuRenderer.TargetKind.ITEM, MenuRenderer.TargetKind.ITEM, 0, -1,
			Collections.singletonList(paired));
		SubmenuImageCache.Menu headerB = SubmenuImageCache.menu(bounds, TWO_ITEMS,
			MenuRenderer.TargetKind.ITEM, null, 0, -1, Collections.singletonList(paired));
		assertEquals(SubmenuImageCache.Miss.HEADER,
			SubmenuImageCache.menusDifference(new SubmenuImageCache.Menu[]{headerA},
				new SubmenuImageCache.Menu[]{headerB}));
	}

	private static void checkPair(MenuAction action, int itemId, String destination, String nativeTag,
		MenuRenderer.TargetKind expectedKind, Color expectedColour, Widget selected)
	{
		String target = "<col=ff9040>Rune pouch</col><col=ffffff> -> <col="
			+ nativeTag + ">" + destination;
		MenuRenderer.Row row = row(entry(action, itemId, null, target, null), selected);
		assertEquals(action.name(), expectedKind, row.kind());
		assertEquals(action.name(), MenuRenderer.TargetKind.ITEM, row.sourceKind());
		BufferedImage image = render(row, CUSTOM);
		assertTrue(action.name() + " source", hasColour(image, ITEM));
		assertTrue(action.name() + " recipient", hasColour(image, expectedColour));
		if (expectedKind == MenuRenderer.TargetKind.ITEM)
		{
			assertFalse(hasColour(image, NATIVE_ITEM));
		}
	}

	private static MenuRenderer.Row row(MenuEntry entry, Widget selected)
	{
		Menu root = menu(0, 0, entry);
		SubmenuTree.Node node = SubmenuTree.capture(root).nodes.get(0);
		List<MenuRenderer.Row> rows = new ArrayList<>();
		MenuOverlay.fillMenuRows(node, null, rows, new ArrayList<>(), selected);
		return rows.get(0);
	}

	private static BufferedImage render(MenuRenderer.Row row, RightClickStylerConfig config)
	{
		Theme theme = BuiltInThemes.find(BuiltInThemes.DEFAULT_ID).withFont(FontChoice.SANS)
			.withBg(Color.BLACK).withShowHeader(false).withShowBorder(false)
			.withShowShadow(false).withTextShadow(false).withOpacity(100);
		BufferedImage image = new BufferedImage(800, 50, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		try
		{
			new MenuRenderer().render(g, null, theme, config, Collections.singletonList(row),
				new Rectangle(0, 0, 790, 40), -1, 0);
		}
		finally
		{
			g.dispose();
		}
		return image;
	}

	private static BufferedImage renderHeader(String target, MenuRenderer.TargetKind kind,
		MenuRenderer.TargetKind sourceKind)
	{
		Theme theme = BuiltInThemes.find(BuiltInThemes.DEFAULT_ID).withFont(FontChoice.SANS)
			.withBg(Color.BLACK).withHeader(Color.BLACK).withShowHeader(true)
			.withShowBorder(false).withShowShadow(false).withTextShadow(false).withOpacity(100);
		BufferedImage image = new BufferedImage(800, 50, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		try
		{
			new MenuRenderer().render(g, null, theme, CUSTOM,
				Collections.singletonList(new MenuRenderer.Row("", "", MenuRenderer.TargetKind.OTHER)),
				new Rectangle(0, 0, 790, 40), -1, 0, target, kind, sourceKind, 0);
		}
		finally
		{
			g.dispose();
		}
		return image;
	}

	private static boolean hasColour(BufferedImage image, Color colour)
	{
		return hasColour(image, colour, 19, 34);
	}

	private static boolean hasHeaderColour(BufferedImage image, Color colour)
	{
		return hasColour(image, colour, 0, 19);
	}

	private static boolean hasColour(BufferedImage image, Color colour, int top, int bottom)
	{
		for (int y = top; y < bottom; y++)
		{
			for (int x = 0; x < image.getWidth(); x++)
			{
				if (image.getRGB(x, y) == colour.getRGB())
				{
					return true;
				}
			}
		}
		return false;
	}

	/** The worn slot layer as the equipment tab builds it: [0] background graphic, [1] the item. */
	private static Widget wornSlot(int componentId, int itemId)
	{
		return widget(componentId, -1, WidgetType.LAYER, widget(componentId, -1, WidgetType.GRAPHIC),
			widget(componentId, itemId, WidgetType.GRAPHIC));
	}

	private static Widget widget(int id, int itemId, int type, Widget... children)
	{
		return (Widget) Proxy.newProxyInstance(Widget.class.getClassLoader(), new Class<?>[]{Widget.class},
			(proxy, method, args) ->
			{
				switch (method.getName())
				{
					case "getId": return id;
					case "getItemId": return itemId;
					case "getType": return type;
					case "getChild":
						int index = (Integer) args[0];
						return index >= 0 && index < children.length ? children[index] : null;
					default: throw new UnsupportedOperationException(method.getName());
				}
			});
	}

	private static MenuEntry entry(MenuAction action, int itemId, Widget widget, String target, Menu child)
	{
		return (MenuEntry) Proxy.newProxyInstance(MenuEntry.class.getClassLoader(),
			new Class<?>[]{MenuEntry.class}, (proxy, method, args) ->
			{
				switch (method.getName())
				{
					case "getType": return action;
					case "getItemId": return itemId;
					case "getWidget": return widget;
					case "getOption": return "";
					case "getTarget": return target;
					case "getSubMenu": return child;
					case "getNpc":
					case "getPlayer": return null;
					default: throw new UnsupportedOperationException(method.getName());
				}
			});
	}

	private static Menu menu(int x, int y, MenuEntry... entries)
	{
		return (Menu) Proxy.newProxyInstance(Menu.class.getClassLoader(), new Class<?>[]{Menu.class},
			(proxy, method, args) ->
			{
				switch (method.getName())
				{
					case "getMenuX": return x;
					case "getMenuY": return y;
					case "getMenuWidth": return 790;
					case "getMenuHeight": return 19 + 15 * entries.length;
					case "getMenuEntries": return entries;
					default: throw new UnsupportedOperationException(method.getName());
				}
			});
	}
}
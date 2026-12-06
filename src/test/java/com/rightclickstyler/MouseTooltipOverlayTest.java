package com.rightclickstyler;

import java.lang.reflect.Constructor;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.client.ui.overlay.components.LayoutableRenderableEntity;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class MouseTooltipOverlayTest
{
	private static final String TARGET = "<col=ffff00>Guard";

	private final Client client = mock(Client.class);
	private final RightClickStylerConfig config = mock(RightClickStylerConfig.class);
	private final TooltipManager tooltips = new TooltipManager();
	private MouseTooltipOverlay overlay;

	@Before
	public void setUp() throws ReflectiveOperationException
	{
		when(config.themeMouseTooltips()).thenReturn(true);
		Constructor<MouseTooltipOverlay> constructor = MouseTooltipOverlay.class.getDeclaredConstructor(
			Client.class, RightClickStylerConfig.class, ThemeManager.class, TooltipManager.class);
		constructor.setAccessible(true);
		overlay = constructor.newInstance(client, config, mock(ThemeManager.class), tooltips);
	}

	@Test
	public void actionWithTargetIsThemed()
	{
		hover("Attack", TARGET);
		assertNotNull(componentAfterRender(new Tooltip("Attack " + TARGET)));
	}

	@Test
	public void actionWithoutTargetIsThemed()
	{
		hover("Deposit inventory", "");
		assertNotNull(componentAfterRender(new Tooltip("Deposit inventory")));
	}

	@Test
	public void otherTextIsLeftAlone()
	{
		hover("Attack", TARGET);
		assertNull(componentAfterRender(new Tooltip("Attack Guard")));
	}

	@Test
	public void existingComponentIsKept()
	{
		hover("Attack", TARGET);
		LayoutableRenderableEntity component = mock(LayoutableRenderableEntity.class);
		Tooltip tooltip = new Tooltip(component);
		tooltip.setText("Attack " + TARGET);
		assertSame(component, componentAfterRender(tooltip));
	}

	@Test
	public void toggleOffDoesNothing()
	{
		when(config.themeMouseTooltips()).thenReturn(false);
		hover("Attack", TARGET);
		assertNull(componentAfterRender(new Tooltip("Attack " + TARGET)));
	}

	private void hover(String option, String target)
	{
		MenuEntry entry = mock(MenuEntry.class);
		when(entry.getOption()).thenReturn(option);
		when(entry.getTarget()).thenReturn(target);
		when(entry.getType()).thenReturn(MenuAction.NPC_SECOND_OPTION);
		when(entry.getItemId()).thenReturn(-1);
		when(client.getMenuEntries()).thenReturn(new MenuEntry[]{entry});
	}

	private LayoutableRenderableEntity componentAfterRender(Tooltip tooltip)
	{
		tooltips.add(tooltip);
		overlay.render(null);
		return tooltip.getComponent();
	}
}

package com.rightclickstyler;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.MenuEntry;
import net.runelite.api.Player;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LayoutableRenderableEntity;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;

/**
 * Gives the tooltip added by RuneLite's Mouse Tooltips plugin a themed component. Draws nothing
 * itself: RuneLite's tooltip overlay draws and positions the component.
 */
@Slf4j
class MouseTooltipOverlay extends Overlay
{
	private final Client client;
	private final RightClickStylerConfig config;
	private final ThemeManager themeManager;
	private final TooltipManager tooltipManager;
	private final MenuRenderer renderer = new MenuRenderer();
	private final List<MenuRenderer.Row> rows = new ArrayList<>();
	private final List<MenuRenderer.Row> rowPool = new ArrayList<>();
	// Volatile because the plugin resets it from startUp.
	private volatile boolean failed;

	@Inject
	private MouseTooltipOverlay(Client client, RightClickStylerConfig config, ThemeManager themeManager,
		TooltipManager tooltipManager)
	{
		this.client = client;
		this.config = config;
		this.themeManager = themeManager;
		this.tooltipManager = tooltipManager;
		// Runs between the two core overlays: dynamic overlays draw in ascending priority, after
		// Mouse Tooltips has added its tooltip, and all of them before the tooltip overlay.
		setPosition(OverlayPosition.DYNAMIC);
		setPriority(PRIORITY_HIGHEST);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
		drawAfterInterface(InterfaceID.TOPLEVEL_DISPLAY);
	}

	void resetFailure()
	{
		failed = false;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!config.themeMouseTooltips() || failed || client.isMenuOpen())
		{
			return null;
		}
		MenuEntry[] entries = client.getMenuEntries();
		if (entries.length == 0)
		{
			return null;
		}
		MenuEntry entry = entries[entries.length - 1];
		String target = entry.getTarget();
		String text = entry.getOption() + (target == null || target.isEmpty() ? "" : " " + target);
		for (Tooltip tooltip : tooltipManager.getTooltips())
		{
			if (tooltip.getComponent() == null && text.equals(tooltip.getText()))
			{
				MenuOverlay.fillRows(entries, null, null, rows, rowPool, null, null, null,
					MenuOverlay.requiresSelectedWidget(entries) ? client.getSelectedWidget() : null);
				tooltip.setComponent(new ThemedTooltip(rows.get(0)));
				break;
			}
		}
		return null;
	}

	private final class ThemedTooltip implements LayoutableRenderableEntity
	{
		private final MenuRenderer.Row row;
		private final Rectangle bounds = new Rectangle();

		private ThemedTooltip(MenuRenderer.Row row)
		{
			this.row = row;
		}

		@Override
		public Dimension render(Graphics2D graphics)
		{
			try
			{
				Player local = client.getLocalPlayer();
				bounds.setSize(renderer.renderTooltip(graphics, client, themeManager.effectiveTheme(), config,
					row, bounds.getLocation(), local != null ? local.getCombatLevel() : 0));
			}
			catch (RuntimeException e)
			{
				// Throwing here would also drop every tooltip queued after this one.
				failed = true;
				log.warn("Right Click Styler failed to draw a tooltip; using RuneLite's tooltips until the plugin is restarted", e);
			}
			return bounds.getSize();
		}

		@Override
		public Rectangle getBounds()
		{
			return bounds;
		}

		@Override
		public void setPreferredLocation(Point position)
		{
			bounds.setLocation(position);
		}

		@Override
		public void setPreferredSize(Dimension dimension)
		{
		}
	}
}

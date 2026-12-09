package com.rightclickstyler;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.api.Client;
import net.runelite.api.IndexedSprite;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.Text;

/**
 * Draws a themed menu. Shared by the live overlay and the sidebar preview, which each resolve their
 * own bounds/hover row and pass in plain {@link Row}s instead of real menu entries.
 * <p>
 * Each caller owns its own instance and only ever uses it from one thread (the overlay from the
 * client thread, the preview from the EDT), so the caches here need no synchronisation. The preview
 * passes a null {@code Client}, so nothing here may touch the client off the client thread.
 */
final class MenuRenderer
{
	// Excludes '<' from the tag body so a stray '<' in text doesn't swallow the following real tag.
	private static final Pattern TAG = Pattern.compile("<([^<>]*)>");
	private static final Pattern COL = Pattern.compile("col=([0-9a-fA-F]{1,6})", Pattern.CASE_INSENSITIVE);
	private static final Pattern IMG = Pattern.compile("img=(\\d{1,4})", Pattern.CASE_INSENSITIVE);
	private static final Pattern LEVEL = Pattern.compile("\\(level-(-?\\d{1,4})\\)", Pattern.CASE_INSENSITIVE);
	// Whitespace followed only by tags/whitespace up to the end, i.e. visually trailing.
	private static final Pattern TRAILING_SPACE = Pattern.compile("\\s+(?=(?:<[^<>]*>|\\s)*$)");
	private static final Pattern WHITESPACE_RUN = Pattern.compile("\\s+");
	private static final String CLOSE_COL = "/col";

	// The game's own menu geometry. Its click rows use these, so ours must too.
	static final int HEADER_HEIGHT = 19;
	static final int ROW_HEIGHT = 15;
	private static final int TOOLTIP_HEIGHT = ROW_HEIGHT + 4;
	// Flat-bottomed capitals, digits and ascenders, which sit on the baseline in every font choice.
	// The visible text is centred on their extent; descenders and brackets only have to stay inside.
	private static final String TEXT_BAND_GLYPHS = "EHIZdhklxz0123456789";
	private static final String TEXT_INK_GLYPHS = TEXT_BAND_GLYPHS + "gjpqy()[]";

	private static final String HEADER_TEXT = "Choose Option";
	private static final Color DEFAULT_TAG_COLOUR = Color.YELLOW;
	private static final Color NATIVE_ITEM_COLOUR = new Color(0xFF9040);
	private static final Color NATIVE_OBJECT_COLOUR = Color.CYAN;
	private static final Color TEXT_SHADOW_COLOUR = Color.BLACK;
	private static final Color HIT_ROW_COLOUR = Color.MAGENTA;
	private static final int TEXT_SHADOW_OFFSET = 1;
	private static final int SUBMENU_RIGHT_RESERVE = 16;
	private static final int ICON_GAP = 1;
	private static final int TEXT_EDGE_PADDING = 4;
	private static final String ELLIPSIS = "...";
	private static final int HOVER_BAR_WIDTH = 3;
	private static final int OUTLINE_INSET = 1;
	private static final int MAX_ENTRY_LENGTH = 512;
	// Large enough that a big menu's entries all fit, so a full menu never thrashes the cache.
	private static final int SEGMENT_CACHE_SIZE = 256;
	private static final int MAX_ALPHA = 255;
	private static final double PERCENT = 100.0;

	// Drop shadow: SHADOW_LAYERS offset copies, fading out with distance.
	private static final int SHADOW_LAYERS = 3;
	private static final Color[] SHADOW_COLOURS = {
		new Color(0, 0, 0, 45), new Color(0, 0, 0, 30), new Color(0, 0, 0, 15)
	};

	private final Map<Integer, BufferedImage> modIconCache = new HashMap<>();
	private final Map<Integer, IndexedSprite> modIconSprites = new HashMap<>();
	private final Map<String, OptionSegments> optionCache = boundedCache();
	private final Map<String, List<Run>> targetCache = boundedCache();
	// Kept apart from targetCache so hiding combat levels never runs a regex per frame.
	private final Map<String, List<Run>> strippedTargetCache = boundedCache();
	private final RoundRectangle2D.Float menuShape = new RoundRectangle2D.Float();
	private final RoundRectangle2D.Float scratchShape = new RoundRectangle2D.Float();
	private final Rectangle boxBounds = new Rectangle();
	private final TargetColours targetColours = new TargetColours();

	// Derived from the theme, rebuilt only when it changes.
	private Theme theme;
	// The game pads some text with extra spaces that only line up in its own fonts, so the standard
	// fonts show each run of spaces as one. Parsed text depends on this, so the caches are cleared
	// when it flips.
	private boolean collapseSpaces;
	private Font font;
	private Font boldFont;
	private Color bgColour;
	private Color headerColour;
	private Color hoverColour;

	private String cachedRulesRaw;
	private Map<String, Color> cachedRules = Collections.emptyMap();

	// Set by prepare() for the current call; shared by drawing and measuring.
	private Client client;
	private Object modIconSource;
	private FontMetrics metrics;
	private FontMetrics highlightMetrics;
	private Map<String, Color> rules;
	private boolean boldHighlights;
	private boolean hideLevel;
	private int textOffsetX;
	private Theme tooltipSource;
	private Theme tooltipTheme;
	// Vertical extents, relative to the baseline, of the glyphs set above for the fonts in use.
	private Font bandFont;
	private Font bandHighlightFont;
	private FontRenderContext bandContext;
	private int bandTop;
	private int bandBottom;
	private int inkTop;
	private int inkBottom;
	/**
	 * @param client null when not on the client thread; {@code <img>} tags are then skipped
	 * @param localCombatLevel used to colour combat levels in Custom mode
	 */
	void render(Graphics2D graphics, Client client, Theme theme, RightClickStylerConfig config,
		List<Row> rows, Rectangle bounds, int hoverIndex, int localCombatLevel)
	{
		render(graphics, client, theme, config, rows, bounds, hoverIndex, localCombatLevel, HEADER_TEXT);
	}

	void render(Graphics2D graphics, Client client, Theme theme, RightClickStylerConfig config,
		List<Row> rows, Rectangle bounds, int hoverIndex, int localCombatLevel, String headerText)
	{
		render(graphics, client, theme, config, rows, bounds, hoverIndex,
			localCombatLevel, headerText, 0);
	}

	void render(Graphics2D graphics, Client client, Theme theme, RightClickStylerConfig config,
		List<Row> rows, Rectangle bounds, int hoverIndex, int localCombatLevel,
		String headerText, int scrollRows)
	{
		render(graphics, client, theme, config, rows, bounds, hoverIndex,
			localCombatLevel, headerText, null, scrollRows);
	}

	/**
	 * @param headerKind the target kind of a header that repeats the opening row's target, so
	 * its native target colour follows Custom target colours like that row; null for any other
	 * header, whose tags are drawn as written
	 */
	void render(Graphics2D graphics, Client client, Theme theme, RightClickStylerConfig config,
		List<Row> rows, Rectangle bounds, int hoverIndex, int localCombatLevel,
		String headerText, TargetKind headerKind, int scrollRows)
	{
		render(graphics, client, theme, config, rows, bounds, hoverIndex, localCombatLevel,
			headerText, headerKind, null, scrollRows);
	}

	void render(Graphics2D graphics, Client client, Theme theme, RightClickStylerConfig config,
		List<Row> rows, Rectangle bounds, int hoverIndex, int localCombatLevel,
		String headerText, TargetKind headerKind, TargetKind headerSourceKind, int scrollRows)
	{
		// Work on a copy so no colour/font/clip change leaks to other overlays or Swing children.
		Graphics2D g = (Graphics2D) graphics.create();
		try
		{
			prepare(g, client, theme, config);
			targetColours.load(config, localCombatLevel);
			renderMenu(g, config, rows, bounds, hoverIndex, headerText, headerKind,
				headerSourceKind, scrollRows);
		}
		finally
		{
			g.dispose();
		}
	}

	/**
	 * Draws one row in a themed box sized to fit it, without a drop shadow.
	 *
	 * @return the box's size
	 */
	Dimension renderTooltip(Graphics2D graphics, Client client, Theme theme, RightClickStylerConfig config,
		Row row, Point location, int localCombatLevel)
	{
		Graphics2D g = (Graphics2D) graphics.create();
		try
		{
			prepare(g, client, tooltipTheme(theme, config), config, config.tooltipFont().choice == null);
			targetColours.load(config, localCombatLevel);
			int width = textOffsetX + layoutRow(null, row, 0, 0, Integer.MAX_VALUE, false)
				+ Math.max(TEXT_EDGE_PADDING, textOffsetX) + TEXT_SHADOW_OFFSET;
			measureGlyphBands(g);
			int shadow = theme.textShadow ? TEXT_SHADOW_OFFSET : 0;
			int top = Math.min(inkTop, rowHasIcon(row) ? -Math.max(metrics.getAscent(), highlightMetrics.getAscent()) : 0);
			int height = TOOLTIP_HEIGHT;
			// Centre the visible text, growing the box only when a glyph, icon or shadow would not fit.
			int baseline = centredBaseline(height);
			while ((baseline + top < 0 || baseline + inkBottom + shadow > height))
			{
				baseline = centredBaseline(++height);
			}
			Rectangle box = new Rectangle(location.x, location.y, width, height);
			Shape shape = menuShape(box);
			g.setColor(bgColour);
			g.fill(shape);

			Shape previousClip = g.getClip();
			g.clip(shape);
			layoutRow(g, row, box.x + textOffsetX, box.y + baseline + Limits.baselineNudge(config),
				box.x + width, false);
			g.setClip(previousClip);

			drawBorder(g, box);
			return box.getSize();
		}
		finally
		{
			g.dispose();
		}
	}

	private int centredBaseline(int boxHeight)
	{
		return (boxHeight - (bandBottom - bandTop)) / 2 - bandTop;
	}

	private boolean rowHasIcon(Row row)
	{
		for (Run run : optionSegments(row.option).runs)
		{
			if (run.iconIndex >= 0 && modIcon(run.iconIndex) != null)
			{
				return true;
			}
		}
		if (row.target != null)
		{
			for (Run run : targetRuns(row.target))
			{
				if (run.iconIndex >= 0 && modIcon(run.iconIndex) != null)
				{
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Measures the fixed glyph sets rather than the row's own text, so the baseline stays put as
	 * the tooltip's content changes. Only remeasured when the fonts or rendering context change.
	 */
	private void measureGlyphBands(Graphics2D graphics)
	{
		FontRenderContext context = graphics.getFontRenderContext();
		Font regular = metrics.getFont();
		Font highlight = highlightMetrics.getFont();
		if (regular.equals(bandFont) && highlight.equals(bandHighlightFont) && context.equals(bandContext))
		{
			return;
		}
		bandFont = regular;
		bandHighlightFont = highlight;
		bandContext = context;
		bandTop = Integer.MAX_VALUE;
		inkTop = Integer.MAX_VALUE;
		bandBottom = Integer.MIN_VALUE;
		inkBottom = Integer.MIN_VALUE;
		for (Font f : new Font[]{regular, highlight})
		{
			Rectangle band = f.createGlyphVector(context, TEXT_BAND_GLYPHS).getPixelBounds(context, 0, 0);
			Rectangle ink = f.createGlyphVector(context, TEXT_INK_GLYPHS).getPixelBounds(context, 0, 0);
			bandTop = Math.min(bandTop, band.y);
			bandBottom = Math.max(bandBottom, band.y + band.height);
			inkTop = Math.min(inkTop, ink.y);
			inkBottom = Math.max(inkBottom, ink.y + ink.height);
		}
	}

	/**
	 * The theme with the Mouse Tooltip font applied, or the theme itself when it follows the menu.
	 * Kept until an input changes, so {@link #prepare} sees one theme object and rebuilds its fonts
	 * only when the font does.
	 */
	private Theme tooltipTheme(Theme theme, RightClickStylerConfig config)
	{
		FontChoice choice = config.tooltipFont().choice;
		if (choice == null)
		{
			return theme;
		}
		int size = Limits.tooltipFontSize(config);
		if (tooltipSource != theme || tooltipTheme.font != choice || tooltipTheme.fontSize != size)
		{
			tooltipSource = theme;
			tooltipTheme = theme.withFont(choice).withFontSize(size);
		}
		return tooltipTheme;
	}

	private void prepare(Graphics2D graphics, Client client, Theme theme, RightClickStylerConfig config)
	{
		prepare(graphics, client, theme, config, true);
	}

	/**
	 * @param highlightsMayBold false when an explicitly chosen font must also be used for highlighted
	 * actions, which then keep their colour but not the bold face
	 */
	private void prepare(Graphics2D graphics, Client client, Theme theme, RightClickStylerConfig config,
		boolean highlightsMayBold)
	{
		boolean themeChanged = theme != this.theme;
		if (themeChanged)
		{
			if (theme.font.isScalable() != collapseSpaces)
			{
				collapseSpaces = !collapseSpaces;
				optionCache.clear();
				targetCache.clear();
				strippedTargetCache.clear();
			}
			this.theme = theme;
			font = buildFont(theme.font, theme.fontSize);
			boldFont = buildBoldFont(theme.font, theme.fontSize);
			int alpha = (int) Math.round(theme.opacity * MAX_ALPHA / PERCENT);
			bgColour = ColorUtil.colorWithAlpha(theme.bg, alpha);
			headerColour = ColorUtil.colorWithAlpha(theme.header, alpha);
			hoverColour = ColorUtil.colorWithAlpha(theme.hover,
				(int) Math.round(theme.hoverOpacity * MAX_ALPHA / PERCENT));
		}
		Object currentIcons = client == null ? null : client.getModIcons();
		if (currentIcons != modIconSource)
		{
			modIconCache.clear();
			modIconSprites.clear();
			modIconSource = currentIcons;
		}
		this.client = client;
		metrics = graphics.getFontMetrics(font);

		boolean highlights = config.highlightsEnabled();
		boolean bold = highlights && config.highlightsBold() && highlightsMayBold;
		Map<String, Color> newRules = highlights ? rules(config.highlightRules()) : Collections.emptyMap();
		boolean hide = config.combatLevelMode() == CombatLevelMode.HIDE;
		int offset = Limits.textOffsetX(config);
		highlightMetrics = bold ? graphics.getFontMetrics(boldFont) : metrics;
		boldHighlights = bold;
		rules = newRules;
		hideLevel = hide;
		textOffsetX = offset;
	}

	private void renderMenu(Graphics2D graphics, RightClickStylerConfig config, List<Row> rows, Rectangle bounds,
		int hoverIndex, String headerText, TargetKind headerKind, TargetKind headerSourceKind, int scrollRows)
	{
		int baselineNudge = Limits.baselineNudge(config);

		// Rows always sit on the game's click rows; hiding the header just trims the box above them.
		Rectangle box = bounds;
		if (!theme.showHeader)
		{
			box = boxBounds;
			box.setBounds(bounds.x, bounds.y + HEADER_HEIGHT, bounds.width, bounds.height - HEADER_HEIGHT);
		}

		drawShadow(graphics, box);
		Shape shape = menuShape(box);
		graphics.setColor(bgColour);
		graphics.fill(shape);

		Shape previousClip = graphics.getClip();
		graphics.clip(shape);
		if (theme.showHeader)
		{
			// Header and hover fills use source-over on the menu background. Each
			// fill's alpha compounds with the background where they overlap.
			graphics.setColor(headerColour);
			graphics.fillRect(bounds.x, bounds.y, bounds.width, HEADER_HEIGHT);
			graphics.setFont(font);
			drawHeader(graphics, headerText == null ? HEADER_TEXT : headerText,
				headerText == null ? null : headerKind, headerSourceKind, bounds,
				bounds.y + centreOffset(HEADER_HEIGHT, baselineNudge));
		}
		drawRows(graphics, config, rows, bounds, hoverIndex,
			bounds.y + HEADER_HEIGHT, baselineNudge, scrollRows);
		graphics.setClip(previousClip);

		drawBorder(graphics, box);
	}

	private void drawRows(Graphics2D graphics, RightClickStylerConfig config, List<Row> rows, Rectangle bounds,
		int hoverIndex, int firstRowY, int baselineNudge, int scrollRows)
	{
		boolean showHitRows = config.showHitRows();
		int rowTextOffsetY = centreOffset(ROW_HEIGHT, baselineNudge);
		Rectangle visible = graphics.getClipBounds();

		for (int rowIndex = scrollRows; rowIndex < rows.size(); rowIndex++)
		{
			int rowY = firstRowY + (rowIndex - scrollRows) * ROW_HEIGHT;
			if (visible != null && rowY >= visible.y + visible.height)
			{
				break;
			}
			boolean hovered = rowIndex == hoverIndex;
			if (hovered)
			{
				drawHover(graphics, bounds.x, rowY, bounds.width);
			}
			if (showHitRows)
			{
				graphics.setColor(HIT_ROW_COLOUR);
				graphics.drawRect(bounds.x, rowY, bounds.width - 1, ROW_HEIGHT - 1);
			}
			Row row = rows.get(rowIndex);
			int startX = rowStartX(bounds, row);
			int maxX = rowMaxX(bounds, row);
			int available = maxX - startX;
			int measured = layoutRow(null, row, 0, 0, Integer.MAX_VALUE, hovered);
			if (shouldCompress(available, measured))
			{
				// The game's rectangle was sized with its own font. Keep its click and submenu
				// geometry while fitting the selected font's complete row into that rectangle.
				Graphics2D fitted = (Graphics2D) graphics.create();
				try
				{
					fitted.translate(startX, 0);
					fitted.scale((double) available / measured, 1);
					keepRunScaleProportional(fitted);
					layoutRow(fitted, row, 0, rowY + rowTextOffsetY, measured, hovered);
				}
				finally
				{
					fitted.dispose();
				}
			}
			else
			{
				layoutRow(graphics, row, startX, rowY + rowTextOffsetY, maxX, hovered);
			}
			if (row.hasSubMenu)
			{
				int arrowX = bounds.x + bounds.width - 9;
				int arrowY = rowY + ROW_HEIGHT / 2;
				graphics.setColor(hovered ? theme.accent : theme.text);
				int tipX = arrowX + 4;
				graphics.drawLine(arrowX, arrowY - 4, tipX, arrowY);
				graphics.drawLine(tipX, arrowY, arrowX, arrowY + 4);
			}
		}
	}

	private int rowStartX(Rectangle bounds, Row row)
	{
		return bounds.x + textOffsetX;
	}

	private int rowMaxX(Rectangle bounds, Row row)
	{
		return row.hasSubMenu
			? bounds.x + bounds.width - Math.max(SUBMENU_RIGHT_RESERVE, textOffsetX) - TEXT_SHADOW_OFFSET
			: plainMaxX(bounds);
	}

	/** The right edge of text in a row without a right-hand submenu arrow, and in the header. */
	private int plainMaxX(Rectangle bounds)
	{
		return bounds.x + bounds.width - Math.max(TEXT_EDGE_PADDING, textOffsetX) - TEXT_SHADOW_OFFSET;
	}

	/**
	 * The RuneScape fonts are pixel fonts whose hinting snaps a horizontally scaled glyph to the
	 * next whole pixel size, so a fit of even 1px drew every glyph about 6% narrower while each run
	 * still started at its scaled position, opening gaps between option, target and coloured spans.
	 * Fractional metrics keep their advances at the scaled measured widths.
	 */
	private void keepRunScaleProportional(Graphics2D fitted)
	{
		if (!theme.font.isScalable())
		{
			fitted.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		}
	}

	private static boolean shouldCompress(int available, int measured)
	{
		return available > 0 && measured > available;
	}

	/**
	 * Draws a row's option and target, or only measures them when {@code graphics} is null.
	 *
	 * @return the x position just after the row's content
	 */
	private int layoutRow(Graphics2D graphics, Row row, int startX, int textY, int maxX, boolean hovered)
	{
		OptionSegments option = optionSegments(row.option);
		Color highlight = rules.get(option.key);
		FontMetrics optionMetrics = highlight != null ? highlightMetrics : metrics;
		if (graphics != null)
		{
			graphics.setFont(optionMetrics.getFont());
		}

		int x = startX;
		boolean optionVisible = !option.plain.trim().isEmpty();
		if (!optionVisible)
		{
			for (Run run : option.runs)
			{
				if (run.iconIndex >= 0)
				{
					optionVisible = true;
					break;
				}
			}
		}
		if (optionVisible && hovered && theme.hoverStyle == HoverStyle.TEXT)
		{
			x += drawFittedRun(graphics, optionMetrics, option.plain, x, textY,
				theme.accent, maxX);
		}
		else if (optionVisible && highlight != null)
		{
			x += drawFittedRun(graphics, optionMetrics, option.plain, x, textY,
				highlight, maxX);
		}
		else if (optionVisible)
		{
			List<Run> runs = option.runs;
			for (int i = 0; i < runs.size(); i++)
			{
				if (x >= maxX)
				{
					return x;
				}
				Run run = runs.get(i);
				if (run.iconIndex >= 0)
				{
					int iconWidth = drawIcon(null, optionMetrics, run.iconIndex, x, textY);
					if (x + iconWidth > maxX)
					{
						return maxX;
					}
					x += drawIcon(graphics, optionMetrics, run.iconIndex, x, textY);
				}
				else
				{
					x += drawFittedRun(graphics, optionMetrics, run.text, x, textY,
						run.tagColour != null ? run.tagColour : theme.text, maxX);
				}
			}
		}

		if (row.target == null || row.target.isEmpty())
		{
			return x;
		}
		if (graphics != null)
		{
			graphics.setFont(font);
		}
		boolean targetOnly = x == startX;
		if (!targetOnly)
		{
			x += metrics.charWidth(' ');
		}
		List<Run> runs = targetRuns(row.target);
		int separator = pairedSeparator(runs, row.sourceKind);
		boolean entityHasText = false;
		for (int i = 0; i < runs.size(); i++)
		{
			if (x >= maxX)
			{
				return x;
			}
			Run run = runs.get(i);
			if (run.iconIndex >= 0)
			{
				int iconWidth = drawIcon(null, metrics, run.iconIndex, x, textY);
				if (x + iconWidth > maxX)
				{
					return maxX;
				}
				x += drawIcon(graphics, metrics, run.iconIndex, x, textY);
				targetOnly = false;
				continue;
			}
			String text = targetOnly ? run.text.stripLeading() : run.text;
			if (text.isEmpty())
			{
				continue;
			}
			Color colour = null;
			if (graphics != null)
			{
				if (separator < 0)
				{
					colour = targetColours.resolve(run, row.kind);
				}
				else if (i == separator || (i < separator && row.sourceKind == TargetKind.OTHER))
				{
					colour = run.tagColour != null ? run.tagColour : DEFAULT_TAG_COLOUR;
				}
				else
				{
					colour = targetColours.resolve(run,
						i < separator ? row.sourceKind : row.kind, !entityHasText);
				}
			}
			x += drawFittedRun(graphics, metrics, text, x, textY, colour, maxX);
			if (i == separator)
			{
				entityHasText = false;
			}
			else if (!text.trim().isEmpty())
			{
				entityHasText = true;
			}
			targetOnly = false;
		}
		return x;
	}

	private Map<String, Color> rules(String raw)
	{
		if (raw == null)
		{
			return Collections.emptyMap();
		}
		if (!raw.equals(cachedRulesRaw))
		{
			cachedRulesRaw = raw;
			cachedRules = HighlightRules.parseLookup(raw);
		}
		return cachedRules;
	}

	private Shape menuShape(Rectangle bounds)
	{
		if (theme.radius == 0)
		{
			return bounds;
		}
		menuShape.setRoundRect(bounds.x, bounds.y, bounds.width, bounds.height, theme.radius, theme.radius);
		return menuShape;
	}

	private void drawShadow(Graphics2D graphics, Rectangle bounds)
	{
		if (!theme.showShadow)
		{
			return;
		}
		for (int i = SHADOW_LAYERS; i >= 1; i--)
		{
			scratchShape.setRoundRect(bounds.x + i, bounds.y + i, bounds.width, bounds.height, theme.radius, theme.radius);
			graphics.setColor(SHADOW_COLOURS[i - 1]);
			graphics.fill(scratchShape);
		}
	}

	private void drawBorder(Graphics2D graphics, Rectangle bounds)
	{
		if (!theme.showBorder)
		{
			return;
		}
		graphics.setColor(theme.border);
		if (theme.radius > 0)
		{
			scratchShape.setRoundRect(bounds.x, bounds.y, bounds.width - 1, bounds.height - 1, theme.radius, theme.radius);
			graphics.draw(scratchShape);
		}
		else
		{
			graphics.drawRect(bounds.x, bounds.y, bounds.width - 1, bounds.height - 1);
		}
	}

	private void drawHover(Graphics2D graphics, int x, int rowY, int width)
	{
		switch (theme.hoverStyle)
		{
			case FILL:
				graphics.setColor(hoverColour);
				graphics.fillRect(x, rowY, width, ROW_HEIGHT);
				break;
			case BAR:
				graphics.setColor(hoverColour);
				graphics.fillRect(x, rowY, width, ROW_HEIGHT);
				graphics.setColor(theme.accent);
				graphics.fillRect(x, rowY, HOVER_BAR_WIDTH, ROW_HEIGHT);
				break;
			case OUTLINE:
				graphics.setColor(theme.accent);
				graphics.drawRect(x + OUTLINE_INSET, rowY + OUTLINE_INSET,
					width - 1 - OUTLINE_INSET * 2, ROW_HEIGHT - 1 - OUTLINE_INSET * 2);
				break;
			case TEXT:
				// drawn as an accent-coloured option in layoutRow
				break;
			case NONE:
			default:
				break;
		}
	}

	private int centreOffset(int boxHeight, int nudge)
	{
		return (boxHeight - (metrics.getAscent() + metrics.getDescent())) / 2 + metrics.getAscent() + nudge;
	}

	/**
	 * The game draws its header at the same x as its rows, in a rectangle sized to fit it, so the
	 * header shares a plain row's text box and is fitted the same way when the selected font or
	 * text offset needs more room than that box.
	 */
	private void drawHeader(Graphics2D graphics, String raw, TargetKind kind, TargetKind sourceKind,
		Rectangle bounds, int y)
	{
		if (raw.isEmpty())
		{
			return;
		}
		List<Run> runs = optionSegments(raw).runs;
		int startX = bounds.x + textOffsetX;
		int available = plainMaxX(bounds) - startX;
		if (available <= 0)
		{
			return;
		}
		int measured = layoutHeader(null, runs, kind, sourceKind, 0, y);
		if (shouldCompress(available, measured))
		{
			Graphics2D fitted = (Graphics2D) graphics.create();
			try
			{
				fitted.translate(startX, 0);
				fitted.scale((double) available / measured, 1);
				keepRunScaleProportional(fitted);
				layoutHeader(fitted, runs, kind, sourceKind, 0, y);
			}
			finally
			{
				fitted.dispose();
			}
		}
		else
		{
			layoutHeader(graphics, runs, kind, sourceKind, startX, y);
		}
	}

	/**
	 * Draws the header's runs, or only measures them when {@code graphics} is null.
	 *
	 * @return the header's width
	 */
	private int layoutHeader(Graphics2D graphics, List<Run> runs, TargetKind kind,
		TargetKind sourceKind, int startX, int y)
	{
		int x = startX;
		int separator = pairedSeparator(runs, sourceKind);
		boolean entityHasText = false;
		for (int i = 0; i < runs.size(); i++)
		{
			Run run = runs.get(i);
			Color colour = null;
			if (graphics != null && run.iconIndex < 0)
			{
				if (separator < 0)
				{
					colour = headerRunColour(run, kind);
				}
				else if (i == separator || (i < separator && sourceKind == TargetKind.OTHER))
				{
					colour = headerRunColour(run, null);
				}
				else
				{
					colour = targetColours.resolve(run, i < separator ? sourceKind : kind, !entityHasText);
				}
			}
			x += run.iconIndex >= 0
				? drawIcon(graphics, metrics, run.iconIndex, x, y)
				: drawRun(graphics, metrics, run.text, x, y, colour);
			if (i == separator)
			{
				entityHasText = false;
			}
			else if (run.iconIndex < 0 && !run.text.trim().isEmpty())
			{
				entityHasText = true;
			}
		}
		return x - startX;
	}

	/**
	 * A target-derived header colours its tagged spans exactly as the opening row's target does,
	 * so a Custom target colour also reaches it. An untagged item target uses the Custom Item
	 * colour. Other untagged text, and headers that are not target text, keep the header colour.
	 */
	private Color headerRunColour(Run run, TargetKind kind)
	{
		if (run.tagColour == null)
		{
			return kind == TargetKind.ITEM && targetColours.targetMode == TargetMode.CUSTOM
				? targetColours.resolve(run, kind) : theme.headerText;
		}
		return kind == null ? run.tagColour : targetColours.resolve(run, kind);
	}

	private int drawFittedRun(Graphics2D graphics, FontMetrics fontMetrics,
		String text, int x, int y, Color colour, int maxX)
	{
		int available = maxX - x;
		if (text.isEmpty() || available <= 0)
		{
			return 0;
		}
		if (fontMetrics.stringWidth(text) <= available)
		{
			return drawRun(graphics, fontMetrics, text, x, y, colour);
		}
		int ellipsisWidth = fontMetrics.stringWidth(ELLIPSIS);
		if (ellipsisWidth <= available)
		{
			String visible = fitPrefix(text, fontMetrics, available - ellipsisWidth);
			drawRun(graphics, fontMetrics, visible + ELLIPSIS, x, y, colour);
		}
		return available;
	}

	private static String fitPrefix(String text, FontMetrics fontMetrics, int maxWidth)
	{
		if (maxWidth <= 0)
		{
			return "";
		}
		if (fontMetrics.stringWidth(text) <= maxWidth)
		{
			return text;
		}
		int low = 0;
		int high = text.codePointCount(0, text.length());
		while (low < high)
		{
			int middle = (low + high + 1) >>> 1;
			int end = text.offsetByCodePoints(0, middle);
			if (fontMetrics.stringWidth(text.substring(0, end)) <= maxWidth)
			{
				low = middle;
			}
			else
			{
				high = middle - 1;
			}
		}
		return text.substring(0, text.offsetByCodePoints(0, low));
	}

	/**
	 * @return the run's width; nothing is drawn when {@code graphics} is null
	 */
	private int drawRun(Graphics2D graphics, FontMetrics fontMetrics, String text, int x, int y, Color colour)
	{
		if (text.isEmpty())
		{
			return 0;
		}
		if (graphics != null)
		{
			if (theme.textShadow)
			{
				graphics.setColor(TEXT_SHADOW_COLOUR);
				graphics.drawString(text, x + TEXT_SHADOW_OFFSET, y + TEXT_SHADOW_OFFSET);
			}
			graphics.setColor(colour);
			graphics.drawString(text, x, y);
		}
		return fontMetrics.stringWidth(text);
	}

	/**
	 * @return the icon's width plus spacing; nothing is drawn when {@code graphics} is null
	 */
	private int drawIcon(Graphics2D graphics, FontMetrics fontMetrics, int index, int x, int y)
	{
		BufferedImage icon = modIcon(index);
		if (icon == null)
		{
			return 0;
		}
		int height = Math.max(1, fontMetrics.getAscent());
		int width = Math.max(1, icon.getWidth() * height / icon.getHeight());
		if (graphics != null)
		{
			graphics.drawImage(icon, x, y - height, width, height, null);
		}
		return width + ICON_GAP;
	}

	private BufferedImage modIcon(int index)
	{
		IndexedSprite[] icons = client != null ? client.getModIcons() : null;
		IndexedSprite sprite = icons != null && index >= 0 && index < icons.length ? icons[index] : null;
		if (sprite == null)
		{
			modIconCache.remove(index);
			modIconSprites.remove(index);
			return null;
		}
		BufferedImage cached = modIconCache.get(index);
		if (cached != null && modIconSprites.get(index) == sprite)
		{
			return cached;
		}
		BufferedImage built = buildModIcon(sprite);
		if (built != null)
		{
			modIconCache.put(index, built);
			modIconSprites.put(index, sprite);
		}
		return built;
	}

	private static BufferedImage buildModIcon(IndexedSprite sprite)
	{
		int width = sprite.getWidth();
		int height = sprite.getHeight();
		byte[] pixels = sprite.getPixels();
		int[] palette = sprite.getPalette();
		if (width <= 0 || height <= 0 || pixels == null || palette == null)
		{
			return null;
		}
		int[] argb = new int[width * height];
		for (int i = 0; i < pixels.length && i < argb.length; i++)
		{
			int paletteIndex = pixels[i] & 0xFF;
			argb[i] = paletteIndex == 0 || paletteIndex >= palette.length ? 0 : (0xFF000000 | palette[paletteIndex]);
		}
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		image.setRGB(0, 0, width, height, argb, 0, width);
		return image;
	}

	static Font buildFont(FontChoice choice, int size)
	{
		if (choice.isScalable())
		{
			return new Font(choice.family, Font.PLAIN, size);
		}
		switch (choice)
		{
			case RS_SMALL:
				return FontManager.getRunescapeSmallFont();
			case RS_BOLD:
				return FontManager.getRunescapeBoldFont();
			case RS_REGULAR:
			default:
				return FontManager.getRunescapeFont();
		}
	}

	private static Font buildBoldFont(FontChoice choice, int size)
	{
		return choice.isScalable() ? new Font(choice.family, Font.BOLD, size) : FontManager.getRunescapeBoldFont();
	}

	private OptionSegments optionSegments(String raw)
	{
		String key = clean(raw);
		OptionSegments segments = optionCache.get(key);
		if (segments == null)
		{
			String plain = Text.removeTags(key);
			// Rules match the option as the game spells it, so only the displayed text is collapsed.
			segments = new OptionSegments(parseRuns(key), collapse(plain), plain.toLowerCase(Locale.ROOT).trim());
			optionCache.put(key, segments);
		}
		return segments;
	}

	private List<Run> targetRuns(String raw)
	{
		String key = clean(raw);
		Map<String, List<Run>> cache = hideLevel ? strippedTargetCache : targetCache;
		List<Run> runs = cache.get(key);
		if (runs == null)
		{
			runs = new ArrayList<>();
			for (Run run : parseRuns(hideLevel ? stripLevel(key) : key))
			{
				splitLevel(run, runs);
			}
			cache.put(key, runs);
		}
		return runs;
	}

	/**
	 * Each visible text run of a target paired with the colour a row of {@code kind} draws it
	 * in, in drawing order. Package-private so tests can check every span without a Graphics.
	 */
	List<Map.Entry<String, Color>> targetRunColours(RightClickStylerConfig config, String target,
		TargetKind kind, int localCombatLevel)
	{
		targetColours.load(config, localCombatLevel);
		List<Map.Entry<String, Color>> resolved = new ArrayList<>();
		for (Run run : targetRuns(target))
		{
			if (run.iconIndex < 0 && !run.text.trim().isEmpty())
			{
				resolved.add(new AbstractMap.SimpleImmutableEntry<>(run.text, targetColours.resolve(run, kind)));
			}
		}
		return resolved;
	}

	/** A standalone connector in a verified targeting row separates its two entity names. */
	private static int pairedSeparator(List<Run> runs, TargetKind sourceKind)
	{
		if (sourceKind == null)
		{
			return -1;
		}
		int separator = -1;
		boolean before = false;
		boolean after = false;
		for (int i = 0; i < runs.size(); i++)
		{
			Run run = runs.get(i);
			if (run.iconIndex >= 0)
			{
				continue;
			}
			String text = run.text.trim();
			if (text.equals("->"))
			{
				if (separator >= 0 || !before)
				{
					return -1;
				}
				separator = i;
			}
			else if (text.contains("->"))
			{
				return -1;
			}
			else if (!text.isEmpty() && separator < 0)
			{
				before = true;
			}
			else if (!text.isEmpty())
			{
				after = true;
			}
		}
		return after ? separator : -1;
	}

	private static String clean(String raw)
	{
		return raw == null ? "" : Limits.truncate(raw, MAX_ENTRY_LENGTH);
	}

	/**
	 * Removes any {@code (level-N)} segment and the whitespace it leaves trailing the name.
	 */
	private static String stripLevel(String target)
	{
		Matcher matcher = LEVEL.matcher(target);
		if (!matcher.find())
		{
			return target;
		}
		return TRAILING_SPACE.matcher(matcher.replaceAll("")).replaceAll("");
	}

	/**
	 * Splits on {@code <col=..>}, {@code </col>} and {@code <img=N>} tags. Every other tag (and any
	 * unparseable one) is stripped, so unknown markup never shows up as literal text.
	 */
	private List<Run> parseRuns(String raw)
	{
		List<Run> runs = new ArrayList<>();
		Matcher matcher = TAG.matcher(raw);
		int last = 0;
		Color current = null;
		int colourSpan = -1;
		boolean uncolouredPrefix = false;
		// A colour tag only starts a new span once the current one has shown text, so a tag
		// that immediately replaces another (or follows only an icon) keeps the same span.
		boolean spanHasText = false;
		while (matcher.find())
		{
			if (matcher.start() > last)
			{
				String text = collapse(raw.substring(last, matcher.start()));
				runs.add(new Run(text, current, colourSpan));
				boolean visible = !text.trim().isEmpty();
				uncolouredPrefix |= colourSpan < 0 && visible;
				spanHasText |= colourSpan >= 0 && visible;
			}
			last = matcher.end();

			String inner = matcher.group(1);
			Matcher col = COL.matcher(inner);
			Matcher img = IMG.matcher(inner);
			if (col.matches())
			{
				current = new Color(Integer.parseInt(col.group(1), 16));
				if (colourSpan < 0)
				{
					colourSpan = uncolouredPrefix ? 1 : 0;
				}
				else if (spanHasText)
				{
					colourSpan++;
				}
				spanHasText = false;
			}
			else if (inner.equalsIgnoreCase(CLOSE_COL))
			{
				current = null;
			}
			else if (img.matches())
			{
				runs.add(Run.icon(Integer.parseInt(img.group(1))));
			}
		}
		if (last < raw.length())
		{
			runs.add(new Run(collapse(raw.substring(last)), current, colourSpan));
		}
		return runs;
	}

	private String collapse(String text)
	{
		return collapseSpaces ? WHITESPACE_RUN.matcher(text).replaceAll(" ") : text;
	}

	private static void splitLevel(Run run, List<Run> out)
	{
		if (run.iconIndex >= 0)
		{
			out.add(run);
			return;
		}
		Matcher matcher = LEVEL.matcher(run.text);
		int last = 0;
		while (matcher.find())
		{
			if (matcher.start() > last)
			{
				out.add(new Run(run.text.substring(last, matcher.start()), run.tagColour, run.colourSpan));
			}
			out.add(new Run(matcher.group(), run.tagColour, run.colourSpan,
				true, Integer.parseInt(matcher.group(1)), -1));
			last = matcher.end();
		}
		if (last == 0)
		{
			out.add(run);
		}
		else if (last < run.text.length())
		{
			out.add(new Run(run.text.substring(last), run.tagColour, run.colourSpan));
		}
	}

	private static <V> Map<String, V> boundedCache()
	{
		return new LinkedHashMap<String, V>(SEGMENT_CACHE_SIZE, 0.75f, true)
		{
			@Override
			protected boolean removeEldestEntry(Map.Entry<String, V> eldest)
			{
				return size() > SEGMENT_CACHE_SIZE;
			}
		};
	}

	/**
	 * One row to draw. The overlay builds these from real menu entries, the preview from fixed
	 * samples. {@code kind} drives Custom target colouring.
	 */
	static final class Row
	{
		private String option;
		private String target;
		private TargetKind kind;
		private TargetKind sourceKind;
		private boolean hasSubMenu;
		private boolean submenuOpensLeft;

		Row(String option, String target, TargetKind kind)
		{
			set(option, target, kind);
		}

		/**
		 * Lets the overlay reuse rows across frames instead of allocating them.
		 *
		 */
		void set(String option, String target, TargetKind kind)
		{
			this.option = option;
			this.target = target;
			this.kind = kind;
			this.sourceKind = null;
			this.hasSubMenu = false;
			this.submenuOpensLeft = false;
		}

		void set(String option, String target, TargetKind kind, boolean hasSubMenu, boolean opensLeft)
		{
			set(option, target, kind);
			this.hasSubMenu = hasSubMenu;
			this.submenuOpensLeft = opensLeft;
		}

		void sourceKind(TargetKind sourceKind)
		{
			this.sourceKind = sourceKind;
		}

		TargetKind sourceKind()
		{
			return sourceKind;
		}

		// Read by the submenu image cache, whose key is exactly what a row draws.
		String option()
		{
			return option;
		}

		String target()
		{
			return target;
		}

		TargetKind kind()
		{
			return kind;
		}

		/** Kind, submenu arrow and arrow side, packed for comparison. */
		int flags()
		{
			return (kind == null ? 7 : kind.ordinal()) << 5
				| (sourceKind == null ? 7 : sourceKind.ordinal()) << 2
				| (hasSubMenu ? 2 : 0) | (submenuOpensLeft ? 1 : 0);
		}
	}

	enum TargetKind
	{
		NPC,
		PLAYER,
		ITEM,
		OBJECT,
		OTHER
	}

	/**
	 * Target colour settings, read from config once per render rather than once per text run.
	 */
	private static final class TargetColours
	{
		private TargetMode targetMode;
		private CombatLevelMode levelMode;
		private int localLevel;
		private Color npc;
		private Color player;
		private Color item;
		private Color object;
		private Color other;
		private Color lower;
		private Color same;
		private Color higher;

		private void load(RightClickStylerConfig config, int localCombatLevel)
		{
			targetMode = config.targetMode();
			levelMode = config.combatLevelMode();
			localLevel = localCombatLevel;
			if (targetMode == TargetMode.CUSTOM)
			{
				npc = config.npcColour();
				player = config.playerColour();
				item = config.itemColour();
				object = config.objectColour();
				other = config.otherColour();
			}
			if (levelMode == CombatLevelMode.CUSTOM)
			{
				lower = config.lowerLevelColour();
				same = config.sameLevelColour();
				higher = config.higherLevelColour();
			}
		}

		private Color resolve(Run run, TargetKind kind)
		{
			return resolve(run, kind, false);
		}

		private Color resolve(Run run, TargetKind kind, boolean firstEntityRun)
		{
			Color tagColour = run.tagColour != null ? run.tagColour : DEFAULT_TAG_COLOUR;
			if (run.isLevel)
			{
				if (levelMode == CombatLevelMode.CUSTOM)
				{
					return orDefault(run.level < localLevel ? lower : run.level > localLevel ? higher : same, tagColour);
				}
				return tagColour;
			}
			if (targetMode != TargetMode.CUSTOM)
			{
				return tagColour;
			}
			// Native target tags are the category defaults. A different colour, or a
			// later span within the target, is intentional formatting to preserve.
			if (run.tagColour != null && ((run.colourSpan > 0 && !firstEntityRun)
				|| !isNativeTargetColour(run.tagColour, kind)))
			{
				return run.tagColour;
			}
			switch (kind)
			{
				case NPC:
					return orDefault(npc, tagColour);
				case PLAYER:
					return orDefault(player, tagColour);
				case ITEM:
					return orDefault(item, tagColour);
				case OBJECT:
					return orDefault(object, tagColour);
				case OTHER:
				default:
					return orDefault(other, tagColour);
			}
		}

		private static boolean isNativeTargetColour(Color colour, TargetKind kind)
		{
			switch (kind)
			{
				case NPC:
					return DEFAULT_TAG_COLOUR.equals(colour);
				case PLAYER:
					return Color.WHITE.equals(colour);
				case ITEM:
					return NATIVE_ITEM_COLOUR.equals(colour);
				case OBJECT:
					return NATIVE_OBJECT_COLOUR.equals(colour);
				case OTHER:
				default:
					return DEFAULT_TAG_COLOUR.equals(colour) || Color.WHITE.equals(colour);
			}
		}

		private static Color orDefault(Color colour, Color fallback)
		{
			return colour != null ? colour : fallback;
		}
	}

	private static final class OptionSegments
	{
		private final List<Run> runs;
		private final String plain;
		private final String key;

		private OptionSegments(List<Run> runs, String plain, String key)
		{
			this.runs = runs;
			this.plain = plain;
			this.key = key;
		}
	}

	private static final class Run
	{
		private final String text;
		private final Color tagColour;
		private final int colourSpan;
		private final boolean isLevel;
		private final int level;
		private final int iconIndex;

		private Run(String text, Color tagColour, int colourSpan)
		{
			this(text, tagColour, colourSpan, false, 0, -1);
		}

		private Run(String text, Color tagColour, int colourSpan, boolean isLevel, int level, int iconIndex)
		{
			this.text = text;
			this.tagColour = tagColour;
			this.colourSpan = colourSpan;
			this.isLevel = isLevel;
			this.level = level;
			this.iconIndex = iconIndex;
		}

		private static Run icon(int index)
		{
			return new Run("", null, -1, false, 0, index);
		}
	}
}

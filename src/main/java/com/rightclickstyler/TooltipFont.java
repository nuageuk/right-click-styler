package com.rightclickstyler;

/**
 * The Mouse Tooltip font: the active menu theme's font, or one of the {@link FontChoice}s
 * regardless of the theme. {@link #toString()} supplies the sidebar labels.
 */
public enum TooltipFont
{
	SAME_AS_MENU("Same as menu", null),
	RS_REGULAR("Regular", FontChoice.RS_REGULAR),
	RS_SMALL("Small", FontChoice.RS_SMALL),
	RS_BOLD("Bold", FontChoice.RS_BOLD),
	SANS("Sans", FontChoice.SANS),
	SERIF("Serif", FontChoice.SERIF);

	private final String label;
	// Null follows the menu theme.
	final FontChoice choice;

	TooltipFont(String label, FontChoice choice)
	{
		this.label = label;
		this.choice = choice;
	}

	@Override
	public String toString()
	{
		return label;
	}
}

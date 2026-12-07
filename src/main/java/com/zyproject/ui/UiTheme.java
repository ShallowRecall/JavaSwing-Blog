package com.zyproject.ui;

import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.util.UIScale;
import com.zyproject.domain.ArticleStatus;

import javax.swing.UIDefaults;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.InsetsUIResource;

import java.awt.Color;
import java.awt.Font;
import java.awt.Insets;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * The look of the application: one palette per theme, the geometry of controls, and the named button styles.
 * {@link DefaultThemeProvider} installs it right after FlatLaf and before any window is built.
 */
final class UiTheme {
    /** The colors of one status, used wherever an article's status is shown. */
    record Chip(Color text, Color background) {
    }

    /** window is around the pages, surface is a page or a card, and field is what is written in. */
    record Surfaces(Color window, Color surface, Color field) {
    }

    /** Primary is body text, secondary is captions and metadata, tertiary is placeholders and disabled text. */
    record Text(Color primary, Color secondary, Color tertiary) {
    }

    record Lines(Color border, Color divider) {
    }

    /** Backgrounds for a control under the pointer, while pressed, and while chosen in a list or a menu. */
    record States(Color hover, Color pressed, Color selected) {
    }

    /** The fill of a plain button, under the pointer, and while it is pressed. */
    record Fill(Color rest, Color hover, Color pressed) {
    }

    /** One accent in several shades: filled buttons, the text on its tint, and the text on the fill. */
    record Accent(Color base, Color hover, Color pressed, Color text, Color contrast) {
    }

    record Danger(Color text, Color hover, Color pressed, Color border) {
    }

    record Notice(Color background, Color text, Color border) {
    }

    record Scroll(Color thumb, Color thumbActive) {
    }

    /** The colors are grouped by role; the methods below hand out the ones that are used most. */
    record Palette(boolean dark, Surfaces surfaces, Text texts, Lines lines, States states, Fill fills,
                   Accent accents, Danger dangers, Notice notices, Scroll scrolls,
                   Map<ArticleStatus, Chip> chips) {
        Color window() {
            return surfaces.window();
        }

        Color surface() {
            return surfaces.surface();
        }

        Color field() {
            return surfaces.field();
        }

        Color text() {
            return texts.primary();
        }

        Color secondary() {
            return texts.secondary();
        }

        Color tertiary() {
            return texts.tertiary();
        }

        Color border() {
            return lines.border();
        }

        Color divider() {
            return lines.divider();
        }

        Color hover() {
            return states.hover();
        }

        Color pressed() {
            return states.pressed();
        }

        Color selected() {
            return states.selected();
        }

        /** The fill of a plain button. */
        Color buttonFill() {
            return fills.rest();
        }

        Color buttonHover() {
            return fills.hover();
        }

        Color buttonPressed() {
            return fills.pressed();
        }

        Color accent() {
            return accents.base();
        }

        Color accentHover() {
            return accents.hover();
        }

        Color accentPressed() {
            return accents.pressed();
        }

        Color accentText() {
            return accents.text();
        }

        Color onAccent() {
            return accents.contrast();
        }

        Color dangerText() {
            return dangers.text();
        }

        Color dangerHover() {
            return dangers.hover();
        }

        Color dangerPressed() {
            return dangers.pressed();
        }

        Color dangerBorder() {
            return dangers.border();
        }
    }

    private static final Palette LIGHT = new Palette(false,
            new Surfaces(hex("F3F4F6"), hex("FFFFFF"), hex("FFFFFF")),
            new Text(hex("1D2129"), hex("5F6672"), hex("707582")),
            new Lines(hex("D9DCE2"), hex("ECEEF1")),
            new States(hex("F2F3F5"), hex("E6E8EB"), hex("E8ECFB")),
            new Fill(hex("FFFFFF"), hex("F2F3F5"), hex("E6E8EB")),
            new Accent(hex("3B5BDB"), hex("3451C6"), hex("2D47AD"), hex("2F4AC0"), hex("FFFFFF")),
            new Danger(hex("C5343C"), hex("FCEBEC"), hex("F8D9DB"), hex("EFC3C6")),
            new Notice(hex("FFF4DE"), hex("7A4F01"), hex("F3D79B")),
            new Scroll(hex("D5D8DE"), hex("B4B9C2")),
            chips(hex("555C68"), hex("EFF1F4"), hex("8F5900"), hex("FFF0D2"),
                    hex("167A46"), hex("DDF3E5"), hex("B3373F"), hex("FBE3E4")));

    private static final Palette DARK = new Palette(true,
            new Surfaces(hex("17181B"), hex("1F2124"), hex("26282C")),
            new Text(hex("E3E5E9"), hex("A0A6B0"), hex("8A8F9B")),
            new Lines(hex("3A3D44"), hex("2D3035")),
            new States(hex("272A2F"), hex("30333A"), hex("2A3150")),
            new Fill(hex("26282C"), hex("2C2F35"), hex("363A41")),
            new Accent(hex("8E9BFF"), hex("9DA9FF"), hex("7E8BF0"), hex("B7C0FF"), hex("12163A")),
            new Danger(hex("F08A8E"), hex("3A2528"), hex("472B2F"), hex("6E3A3F")),
            new Notice(hex("3A3222"), hex("E8C07A"), hex("5A4C2C")),
            new Scroll(hex("3F434A"), hex("565C65")),
            chips(hex("B9BEC7"), hex("30333A"), hex("F0C674"), hex("3C321E"),
                    hex("7BD6A0"), hex("1E3A2C"), hex("F29A9E"), hex("43272B")));

    private static Palette installed;

    private UiTheme() {
    }

    static void install() {
        Palette palette = FlatLaf.isLafDark() ? DARK : LIGHT;
        installed = palette;
        UIDefaults defaults = UIManager.getDefaults();
        recolor(defaults, palette);
        controls(defaults, palette);
        tables(defaults, palette);
        styles(defaults, palette);
    }

    /** The palette of the theme in use; falls back to reading the look and feel when install was not called. */
    static Palette get() {
        return installed != null ? installed : FlatLaf.isLafDark() ? DARK : LIGHT;
    }

    /**
     * FlatLaf paints almost everything with a handful of base colors. Swapping those for ours recolors every
     * control, including ones this application never styles directly.
     *
     * Only the colors that are made are visited, and they are read from the entries of the table as they are
     * stored. Much of the table is still a recipe that FlatLaf cooks the first time its value is asked for, and
     * a recipe cooked before the methods below have put this theme's sizes and colors in place keeps what it
     * finds then: the border of a table cell takes its margins when it is made, and the border of a field reads
     * how round its corners are. Asked for the usual way, every recipe would be cooked here and would keep
     * FlatLaf's own values.
     */
    private static void recolor(UIDefaults defaults, Palette p) {
        Map<Integer, Color> swaps = new HashMap<>();
        if (p.dark()) {
            swaps.put(0x3C3F41, p.surface());
            swaps.put(0x46494B, p.field());
            swaps.put(0xBBBBBB, p.text());
            swaps.put(0x616365, p.border());
            swaps.put(0x303234, p.field());
            swaps.put(0x7A7D7F, p.tertiary());
            swaps.put(0x8C8C8C, p.tertiary());
            swaps.put(0x4B6EAF, p.accent());
        } else {
            swaps.put(0x000000, p.text());
            swaps.put(0xF2F2F2, p.window());
            swaps.put(0xC2C2C2, p.border());
            swaps.put(0x2675BF, p.accent());
            swaps.put(0x8C8C8C, p.tertiary());
        }
        for (Map.Entry<Object, Object> entry : defaults.entrySet()) {
            if (entry.getValue() instanceof Color color) {
                Color replacement = swaps.get(color.getRGB() & 0xFFFFFF);
                if (replacement != null) {
                    defaults.put(entry.getKey(), replacement);
                }
            }
        }
    }

    /** Sizes here are design pixels, which FlatLaf scales to the display on their own. */
    private static void controls(UIDefaults d, Palette p) {
        for (String key : new String[]{"Component.arc", "Button.arc", "TextComponent.arc", "ScrollPane.arc"}) {
            d.put(key, 8);
        }
        d.put("Component.innerFocusWidth", 0);
        d.put("Button.innerFocusWidth", 0);
        // A field that has the keyboard's attention says so with the accent, in both themes, where FlatLaf would
        // take the color the operating system uses for accents.
        d.put("Component.focusColor", p.accent());
        d.put("Component.focusedBorderColor", p.accent());
        d.put("Component.accentColor", p.accent());
        d.put("Component.linkColor", p.accent());
        // What is wrong with a field is said in the colors every refusal in the application uses; FlatLaf's own
        // outline for it is too faint to see on a field.
        for (String state : new String[]{"borderColor", "focusedBorderColor"}) {
            d.put("Component.error." + state, p.dangerText());
            d.put("Component.warning." + state, p.notices().text());
        }

        InsetsUIResource button = new InsetsUIResource(6, 16, 6, 16);
        d.put("Button.margin", button);
        d.put("ToggleButton.margin", button);
        InsetsUIResource field = new InsetsUIResource(6, 10, 6, 10);
        for (String type : new String[]{"TextField", "PasswordField", "FormattedTextField"}) {
            d.put(type + ".margin", field);
            d.put(type + ".placeholderForeground", p.tertiary());
        }
        d.put("ComboBox.padding", field);
        d.put("TextArea.margin", new InsetsUIResource(8, 10, 8, 10));
        for (String type : new String[]{"EditorPane", "TextPane"}) {
            d.put(type + ".margin", new InsetsUIResource(0, 0, 0, 0));
        }
        Color selection = alpha(p.accent().getRGB() & 0xFFFFFF, 90);
        for (String type : new String[]{"TextField", "PasswordField", "FormattedTextField", "TextArea",
                "EditorPane", "TextPane"}) {
            d.put(type + ".selectionBackground", selection);
        }

        // A plain button is a field to press: the same fill and the same outline, and the fill lifts the way a
        // list does under the pointer. FlatLaf's dark theme lifts its buttons well above its fields, which beside
        // the accent button reads as a second primary one, and its hover and pressed fills were mixed from that
        // color while it was loading.
        for (String type : new String[]{"Button", "ToggleButton"}) {
            d.put(type + ".background", p.buttonFill());
            d.put(type + ".hoverBackground", p.buttonHover());
            d.put(type + ".pressedBackground", p.buttonPressed());
            d.put(type + ".selectedBackground", p.buttonPressed());
            d.put(type + ".disabledSelectedBackground", p.buttonHover());
            d.put(type + ".disabledBackground", p.buttonFill());
            d.put(type + ".borderColor", p.border());
            d.put(type + ".hoverBorderColor", p.border());
            // An outline that is fainter than an enabled one makes the disabled control look like a lesser control
            // rather than the same one at rest; its grey text says that it cannot be used.
            d.put(type + ".disabledBorderColor", p.border());
            d.put(type + ".disabledText", p.tertiary());
            // A button that has the keyboard's attention is tinted like a chosen row and outlined in the accent.
            d.put(type + ".focusedBackground", p.selected());
            d.put(type + ".focusedBorderColor", p.accent());
            d.put(type + ".toolbar.hoverBackground", p.hover());
            d.put(type + ".toolbar.pressedBackground", p.pressed());
        }
        // The default button keeps its accent outline but no longer switches to a bold font. One that has no style
        // of its own, as in the message boxes of the look and feel, is otherwise a plain button: FlatLaf's dark theme
        // fills it with a blue of its own, and its light one gives it a second, pale ring.
        d.put("Button.default.boldText", false);
        d.put("Button.default.background", p.buttonFill());
        d.put("Button.default.focusedBackground", p.selected());
        d.put("Button.default.foreground", p.text());
        d.put("Button.default.hoverBackground", p.buttonHover());
        d.put("Button.default.pressedBackground", p.buttonPressed());
        d.put("Button.default.borderWidth", 1);
        for (String state : new String[]{"borderColor", "hoverBorderColor", "focusedBorderColor"}) {
            d.put("Button.default." + state, p.accent());
        }
        d.put("Button.default.focusColor", p.accent());

        d.put("ScrollBar.track", p.surface());
        d.put("ScrollBar.hoverTrackColor", p.surface());
        d.put("ScrollBar.thumb", p.scrolls().thumb());
        d.put("ScrollBar.hoverThumbColor", p.scrolls().thumbActive());
        d.put("ScrollBar.pressedThumbColor", p.scrolls().thumbActive().darker());
        d.put("ScrollPane.background", p.surface());
        d.put("scrollbar", p.surface());
        d.put("Separator.foreground", p.divider());
        // The menu bar is part of the window around the pages, so it takes the color of the sidebar.
        d.put("MenuBar.background", p.window());
        d.put("MenuBar.foreground", p.secondary());
        d.put("MenuBar.borderColor", p.divider());
        d.put("MenuBar.hoverBackground", p.hover());
        d.put("MenuItem.underlineSelectionBackground", p.hover());
        // A menu that is open and an item under the pointer take the tint that a chosen row does, in place of the
        // look and feel's solid accent, on which their labels are hard to read. The open menu is named in the
        // accent, the way the chosen place in the sidebar is.
        d.put("Menu.selectionBackground", p.selected());
        d.put("Menu.selectionForeground", p.accentText());
        d.put("MenuItem.selectionBackground", p.selected());
        d.put("MenuItem.selectionForeground", p.text());
        d.put("MenuItem.acceleratorForeground", p.secondary());
        d.put("MenuItem.acceleratorSelectionForeground", p.secondary());
    }

    private static void tables(UIDefaults d, Palette p) {
        // A table is not a card: it lies on its page and is told apart from it by hairlines alone.
        d.put("Table.background", p.surface());
        d.put("TableHeader.background", p.surface());
        d.put("Table.rowHeight", 40);
        d.put("Table.cellMargins", new InsetsUIResource(0, 16, 0, 16));
        d.put("TableHeader.height", 40);
        d.put("TableHeader.cellMargins", new InsetsUIResource(0, 16, 0, 16));
        d.put("TableHeader.foreground", p.secondary());
        d.put("TableHeader.bottomSeparatorColor", p.divider());
        d.put("TableHeader.separatorColor", p.divider());
        d.put("TableHeader.hoverBackground", p.hover());
        d.put("TableHeader.pressedBackground", p.pressed());
        d.put("Table.showHorizontalLines", true);
        d.put("Table.showVerticalLines", false);
        d.put("Table.gridColor", p.divider());
        d.put("Table.sortIconColor", p.secondary());
        // A selection is a tint of the accent, so the row keeps its readable text color.
        for (String type : new String[]{"Table", "List", "ComboBox"}) {
            d.put(type + ".selectionBackground", p.selected());
            d.put(type + ".selectionForeground", p.text());
            d.put(type + ".selectionInactiveBackground", p.selected());
            d.put(type + ".selectionInactiveForeground", p.text());
        }
    }

    /** Button styles that screens ask for by name with the FlatLaf.styleClass client property. */
    private static void styles(UIDefaults d, Palette p) {
        // An action that cannot be taken yet is shown the way any other disabled control is, in the grey of
        // disabled text that can still be read, and not as a pale copy of the accent that hides its own label.
        d.put("[style]Button.primary", css(
                "background", p.accent(), "hoverBackground", p.accentHover(), "pressedBackground", p.accentPressed(),
                "focusedBackground", p.accent(), "foreground", p.onAccent(),
                "disabledBackground", p.buttonFill(), "disabledText", p.tertiary(),
                "borderColor", p.accent(), "hoverBorderColor", p.accentHover(), "pressedBorderColor",
                p.accentPressed(), "focusedBorderColor", p.accent(), "disabledBorderColor", p.border(),
                "default.background", p.accent(), "default.foreground", p.onAccent(),
                "default.hoverBackground", p.accentHover(), "default.pressedBackground", p.accentPressed(),
                "default.boldText", "false",
                "default.borderColor", p.accent(), "default.hoverBorderColor", p.accentHover(),
                "default.pressedBorderColor", p.accentPressed(), "default.focusedBorderColor", p.accent(),
                "default.borderWidth", "1"));
        d.put("[style]Button.danger", css(
                "background", p.surface(), "hoverBackground", p.dangerHover(),
                "pressedBackground", p.dangerPressed(), "focusedBackground", p.dangerHover(),
                "foreground", p.dangerText(), "disabledText", p.tertiary(),
                "borderColor", p.dangerBorder(), "hoverBorderColor", p.dangerText(),
                "pressedBorderColor", p.dangerText(), "focusedBorderColor", p.dangerText(),
                // As the window's default button it would otherwise grow FlatLaf's second, pale ring.
                "default.borderWidth", "1",
                "default.borderColor", p.dangerBorder(), "default.hoverBorderColor", p.dangerText(),
                "default.focusedBorderColor", p.dangerText(), "default.boldText", "false"));
        for (String type : new String[]{"Button", "ToggleButton"}) {
            d.put("[style]" + type + ".quiet", css(
                    "buttonType", "borderless", "toolbar.hoverBackground", p.hover(),
                    "toolbar.pressedBackground", p.pressed()));
        }
        d.put("[style]ToggleButton.navItem", css(
                "buttonType", "borderless", "arc", "8",
                "toolbar.hoverBackground", p.hover(), "toolbar.pressedBackground", p.pressed(),
                "toolbar.selectedBackground", p.selected()));
        d.put("[style]ToggleButton.chip", css(
                "arc", "20", "minimumWidth", "0",
                "background", p.hover(), "hoverBackground", p.pressed(), "pressedBackground", p.pressed(),
                "borderColor", p.hover(), "hoverBorderColor", p.pressed(), "pressedBorderColor", p.pressed(),
                "focusedBorderColor", p.border(),
                "selectedBackground", p.selected(), "selectedForeground", p.accentText(),
                "selectedBorderColor", p.accent(), "hoverSelectedBorderColor", p.accent(),
                "pressedSelectedBorderColor", p.accentPressed(),
                "focusedSelectedBorderColor", p.accent()));
    }

    private static String css(Object... pairs) {
        StringBuilder style = new StringBuilder();
        for (int index = 0; index < pairs.length; index += 2) {
            if (index > 0) {
                style.append("; ");
            }
            Object value = pairs[index + 1];
            style.append(pairs[index]).append(": ")
                    .append(value instanceof Color color ? hex(color) : value);
        }
        return style.toString();
    }

    /** The flat color formats of FlatLaf style sheets, which put the alpha channel after the color. */
    static String hex(Color color) {
        return color.getAlpha() == 255
                ? String.format("#%06X", color.getRGB() & 0xFFFFFF)
                : String.format("#%06X%02X", color.getRGB() & 0xFFFFFF, color.getAlpha());
    }

    private static Color hex(String value) {
        return new Color(Integer.parseInt(value, 16));
    }

    private static Color alpha(String value, int alpha) {
        return alpha(Integer.parseInt(value, 16), alpha);
    }

    private static Color alpha(int rgb, int alpha) {
        return new Color((alpha << 24) | (rgb & 0xFFFFFF), true);
    }

    private static Map<ArticleStatus, Chip> chips(Color draftText, Color draftBackground,
                                                  Color pendingText, Color pendingBackground,
                                                  Color publishedText, Color publishedBackground,
                                                  Color offlineText, Color offlineBackground) {
        Map<ArticleStatus, Chip> chips = new EnumMap<>(ArticleStatus.class);
        chips.put(ArticleStatus.DRAFT, new Chip(draftText, draftBackground));
        chips.put(ArticleStatus.PENDING_REVIEW, new Chip(pendingText, pendingBackground));
        chips.put(ArticleStatus.PUBLISHED, new Chip(publishedText, publishedBackground));
        chips.put(ArticleStatus.OFFLINE, new Chip(offlineText, offlineBackground));
        return Map.copyOf(chips);
    }

    //---- sizes -----------------------------------------------------------------

    /** A design pixel on the user's display; FlatLaf scales its own sizes the same way. */
    static int px(int value) {
        return UIScale.scale(value);
    }

    static float px(float value) {
        return UIScale.scale(value);
    }

    static EmptyBorder pad(int top, int left, int bottom, int right) {
        return new EmptyBorder(UIScale.scale(new Insets(top, left, bottom, right)));
    }

    /** A font of the look and feel's family in the given size and weight. */
    static Font font(int style, float size) {
        Font base = UIManager.getFont("Label.font");
        return (base == null ? new Font(Font.SANS_SERIF, Font.PLAIN, 13) : base)
                .deriveFont(style, UIScale.scale(size));
    }
}

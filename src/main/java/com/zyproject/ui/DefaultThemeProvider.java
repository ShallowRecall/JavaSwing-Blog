package com.zyproject.ui;

import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;

import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import javax.swing.UIManager;

/**
 * FlatLaf with the application's palette and control sizes on top of it; the platform look and feel remains a
 * safe fallback. It is installed before the first window is built.
 */
public final class DefaultThemeProvider implements ThemeProvider {
    private static final boolean MAC = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");
    /**
     * The families a system shows Chinese in, the best one first. Each was drawn with Latin letters beside the
     * Chinese, so dates and names keep the same weight as the words around them.
     */
    private static final List<String> FAMILIES = List.of("PingFang SC", "Microsoft YaHei UI", "Microsoft YaHei",
            "Noto Sans CJK SC", "Source Han Sans SC", "WenQuanYi Micro Hei");

    private final String theme;

    public DefaultThemeProvider(String theme) {
        this.theme = theme == null ? "flatlaf-light" : theme.trim().toLowerCase();
    }

    @Override
    public void install() {
        nameTheApplicationOnMac();
        try {
            useTheSystemFamilyForChinese();
            if (theme.contains("dark")) {
                FlatDarkLaf.setup();
            } else {
                FlatLightLaf.setup();
            }
            // FlatLaf's own colors have to exist before the application's are laid over them.
            UiTheme.install();
            showTheDockIconOnMac();
        } catch (RuntimeException flatLafUnavailable) {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // Swing's default look and feel is still usable.
            }
        }
    }

    /**
     * FlatLaf picks a family that has no Chinese, and the runtime then borrows the Chinese from whatever fallback it
     * finds, which rarely has the same weight. The first of the families above that is installed replaces it, for
     * every control at once; where none is, FlatLaf's own choice stands.
     */
    private static void useTheSystemFamilyForChinese() {
        for (String family : FAMILIES) {
            if (family.equals(new Font(family, Font.PLAIN, 13).getFamily())) {
                FlatLaf.setPreferredFontFamily(family);
                return;
            }
        }
    }

    /**
     * macOS reads the name in its menu bar, and where the menus go, when the toolkit starts. Both are set here so
     * that they are in place before the first window is built, which is why the theme is installed first.
     */
    private static void nameTheApplicationOnMac() {
        if (MAC && !GraphicsEnvironment.isHeadless()) {
            System.setProperty("apple.awt.application.name", "JavaSwing Blog");
            System.setProperty("apple.laf.useScreenMenuBar", "true");
        }
    }

    /** The mark in the dock at the size the dock shows it, for a run that has no application bundle. */
    private static void showTheDockIconOnMac() {
        if (!MAC || GraphicsEnvironment.isHeadless()) {
            return;
        }
        try {
            Method application = Class.forName("com.apple.eawt.Application").getMethod("getApplication");
            Object dock = application.invoke(null);
            application.getDeclaringClass().getMethod("setDockIconImage", java.awt.Image.class)
                    .invoke(dock, BrandMark.image(256));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // A bundled application keeps the icon of its bundle.
        }
    }
}

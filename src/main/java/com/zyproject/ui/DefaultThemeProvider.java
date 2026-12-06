package com.zyproject.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.UIManager;

/** FlatLaf is preferred; the platform look and feel remains a safe fallback. */
public final class DefaultThemeProvider implements ThemeProvider {
    private final String theme;

    public DefaultThemeProvider(String theme) {
        this.theme = theme == null ? "flatlaf-light" : theme.trim().toLowerCase();
    }

    @Override
    public void install() {
        try {
            if (theme.contains("dark")) {
                FlatDarkLaf.setup();
            } else {
                FlatLightLaf.setup();
            }
        } catch (RuntimeException flatLafUnavailable) {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // Swing's default look and feel is still usable.
            }
        }
    }
}

package com.zyproject.ui;

import com.zyproject.domain.User;

import javax.swing.ButtonGroup;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.border.CompoundBorder;
import javax.swing.border.MatteBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Insets;

/** The strip at the left of the main window: the brand, the places to go, and who is signed in. */
final class Sidebar extends JPanel {
    private static final int WIDTH = 216;
    private final JPanel places = new JPanel();
    private final ButtonGroup group = new ButtonGroup();

    Sidebar(User user) {
        UiTheme.Palette theme = UiTheme.get();
        setLayout(new BorderLayout(0, UiTheme.px(28)));
        setBackground(theme.window());
        setBorder(UiTheme.pad(20, 12, 16, 12));
        setPreferredSize(new Dimension(UiTheme.px(WIDTH), 0));

        JPanel brand = new JPanel(new Kit.Inline(6));
        brand.setBackground(theme.window());
        // The mark is centered on the icons of the places below it, and the name starts where their labels do.
        brand.setBorder(UiTheme.pad(0, 9, 0, 0));
        brand.add(new JLabel(BrandMark.icon(24)));
        brand.add(Kit.text("JavaSwing Blog", Font.BOLD, 14, theme.text()));
        add(brand, BorderLayout.NORTH);

        places.setLayout(new BoxLayout(places, BoxLayout.Y_AXIS));
        places.setOpaque(false);
        add(places, BorderLayout.CENTER);

        add(new UserProfile(user), BorderLayout.SOUTH);
    }

    /** Adds a destination below the others. Choosing it runs action. */
    NavItem addPlace(String text, Icon icon, Runnable action) {
        NavItem item = new NavItem(text, icon, action);
        group.add(item);
        places.add(item);
        places.add(Box.createVerticalStrut(UiTheme.px(4)));
        return item;
    }

    /** Who is signed in, kept at the foot of the sidebar above a hairline. */
    private static final class UserProfile extends JPanel {
        UserProfile(User user) {
            setOpaque(false);
            setLayout(new BorderLayout(UiTheme.px(10), 0));
            // The portrait is centered on the same line as the marks above it.
            setBorder(new CompoundBorder(new MatteBorder(UiTheme.px(1), 0, 0, 0, UiTheme.get().divider()),
                    UiTheme.pad(14, 5, 0, 10)));
            add(Kit.avatar(user.username(), 32), BorderLayout.WEST);
            JPanel lines = new JPanel(new GridLayout(0, 1, 0, UiTheme.px(2)));
            lines.setOpaque(false);
            lines.add(Kit.text(user.username(), Font.BOLD, 13, UiTheme.get().text()));
            lines.add(Kit.meta(UiSupport.roleLabel(user)));
            add(lines, BorderLayout.CENTER);
        }
    }

    /** One destination: an icon and a name, tinted while it is the place being shown. */
    static final class NavItem extends JToggleButton {
        NavItem(String text, Icon icon, Runnable action) {
            super(text, icon);
            putClientProperty("FlatLaf.styleClass", "navItem");
            setHorizontalAlignment(SwingConstants.LEFT);
            setHorizontalTextPosition(SwingConstants.RIGHT);
            setIconTextGap(UiTheme.px(10));
            setMargin(new Insets(10, 12, 10, 12));
            setAlignmentX(LEFT_ALIGNMENT);
            setMaximumSize(new Dimension(Integer.MAX_VALUE, getPreferredSize().height));
            addActionListener(event -> action.run());
            getModel().addChangeListener(event -> recolor());
            recolor();
        }

        private void recolor() {
            UiTheme.Palette theme = UiTheme.get();
            setForeground(isSelected() ? theme.accentText()
                    : getModel().isRollover() ? theme.text() : theme.secondary());
        }
    }
}

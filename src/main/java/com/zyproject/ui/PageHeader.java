package com.zyproject.ui;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.CompoundBorder;
import javax.swing.border.MatteBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;

/** The top of a page: what the page is for and the actions that apply to all of it, above a hairline. */
final class PageHeader extends JPanel {
    private final JPanel actions = new JPanel(new Kit.Inline(8));
    private final JLabel description;

    PageHeader(String title, String description) {
        setLayout(new BorderLayout(0, UiTheme.px(6)));
        setOpaque(false);
        setBorder(new CompoundBorder(new MatteBorder(0, 0, UiTheme.px(1), 0, UiTheme.get().divider()),
                UiTheme.pad(26, 32, 18, 32)));

        JPanel top = new JPanel(new BorderLayout(UiTheme.px(16), 0));
        top.setOpaque(false);
        // The title shares its line with the actions, so a page that has none keeps the header of the others.
        JPanel heading = new JPanel(new GridBagLayout());
        heading.setOpaque(false);
        GridBagConstraints at = new GridBagConstraints();
        at.weightx = 1;
        at.fill = GridBagConstraints.HORIZONTAL;
        at.anchor = GridBagConstraints.WEST;
        heading.add(Kit.title(title), at);
        heading.setPreferredSize(new Dimension(0, Kit.controlHeight()));
        top.add(heading, BorderLayout.CENTER);
        actions.setOpaque(false);
        top.add(actions, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        this.description = Kit.text(description, Font.PLAIN, 13, UiTheme.get().secondary());
        add(this.description, BorderLayout.CENTER);
    }

    /** Replaces the sentence under the title, which a page uses for its current state. */
    void setDescription(String text) {
        description.setText(text);
    }

    /** Adds an action at the right end of the header, after the ones already there. */
    void addAction(JButton button) {
        actions.add(button);
    }
}

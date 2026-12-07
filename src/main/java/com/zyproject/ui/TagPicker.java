package com.zyproject.ui;

import com.zyproject.domain.Tag;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import java.awt.Font;
import java.awt.Insets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The tags of an article as a row of chips; a chip is filled while its tag is chosen. */
final class TagPicker extends JPanel {
    private final Map<Long, Tag> catalog = new LinkedHashMap<>();
    private final Map<Long, JToggleButton> chips = new LinkedHashMap<>();

    TagPicker() {
        super(new Kit.Inline(8));
        setOpaque(false);
    }

    /** Replaces the tags to choose from. */
    void setTags(List<Tag> tags) {
        removeAll();
        catalog.clear();
        chips.clear();
        for (Tag tag : tags) {
            JToggleButton chip = new JToggleButton(tag.name());
            chip.putClientProperty("FlatLaf.styleClass", "chip");
            chip.setFont(UiTheme.font(Font.PLAIN, 12));
            chip.setMargin(new Insets(3, 12, 3, 12));
            chip.setToolTipText(tag.alias() == null || tag.alias().isBlank() ? null : "#" + tag.alias());
            catalog.put(tag.id(), tag);
            chips.put(tag.id(), chip);
            add(chip);
        }
        revalidate();
        repaint();
    }

    /** Chosen tags; a tag that is not among the choices is ignored. */
    void setSelected(Set<Tag> selected) {
        Set<Long> wanted = new LinkedHashSet<>();
        for (Tag tag : selected) {
            wanted.add(tag.id());
        }
        chips.forEach((id, chip) -> chip.setSelected(wanted.contains(id)));
    }

    Set<Tag> selected() {
        Set<Tag> selected = new LinkedHashSet<>();
        chips.forEach((id, chip) -> {
            if (chip.isSelected()) {
                selected.add(catalog.get(id));
            }
        });
        return selected;
    }
}

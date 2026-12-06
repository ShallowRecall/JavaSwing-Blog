package com.zyproject.ui;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Category;
import com.zyproject.domain.Tag;
import com.zyproject.domain.User;
import com.zyproject.service.ArticleService;
import com.zyproject.service.TaxonomyService;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Article editor for authors and administrators. */
public final class ArticleEditorPanel extends JPanel {
    private final User actor;
    private final ArticleService articles;
    private final TaxonomyService taxonomy;
    private final Runnable onChange;
    private final JTextField title = new JTextField();
    private final JComboBox<CategoryChoice> category = new JComboBox<>();
    private final DefaultListModel<Tag> tagModel = new DefaultListModel<>();
    private final JList<Tag> tagList = new JList<>(tagModel);
    private final JTextArea content = UiSupport.textArea(18);
    private final JButton save = UiSupport.button("保存");
    private final JButton saveAndSubmit = UiSupport.button("保存并提交审核");
    private final JButton startNew = UiSupport.button("新建文章");
    private final JLabel state = new JLabel();
    private boolean taxonomyLoaded;
    private boolean busy;
    private int loads;
    private Article current;

    /** Categories are optional, so the first choice stands for "no category". */
    private record CategoryChoice(Category value, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record Taxonomy(List<Category> categories, List<Tag> tags) {
    }

    private record Outcome(Article article, RuntimeException rejection) {
    }

    public ArticleEditorPanel(User actor, ArticleService articles, TaxonomyService taxonomy, Runnable onChange) {
        this.actor = actor;
        this.articles = articles;
        this.taxonomy = taxonomy;
        this.onChange = onChange;
        setLayout(new BorderLayout(0, 12));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        add(buildForm(), BorderLayout.NORTH);
        add(new JScrollPane(content), BorderLayout.CENTER);
        add(buildActions(), BorderLayout.SOUTH);
        loadTaxonomy();
        reset();
    }

    private JPanel buildForm() {
        JPanel form = new JPanel(new GridBagLayout());
        form.add(new JLabel("标题"), UiSupport.labelConstraints(0));
        form.add(title, UiSupport.fieldConstraints(0));
        form.add(new JLabel("分类"), UiSupport.labelConstraints(1));
        form.add(category, UiSupport.fieldConstraints(1));
        form.add(new JLabel("标签"), UiSupport.labelConstraints(2));
        tagList.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        tagList.setVisibleRowCount(3);
        form.add(new JScrollPane(tagList), UiSupport.fieldConstraints(2));
        return form;
    }

    private JPanel buildActions() {
        JPanel actions = new JPanel(new BorderLayout(12, 0));
        actions.add(state, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
        startNew.addActionListener(event -> reset());
        save.addActionListener(event -> persist(false));
        saveAndSubmit.addActionListener(event -> persist(true));
        buttons.add(startNew);
        buttons.add(save);
        buttons.add(saveAndSubmit);
        actions.add(buttons, BorderLayout.EAST);
        return actions;
    }

    /** Opens an existing article in the form. */
    public void load(Article article) {
        loads++;
        current = article;
        title.setText(article.title());
        content.setText(article.content());
        content.setCaretPosition(0);
        if (taxonomyLoaded) {
            select(article.category(), article.tags());
        }
        refreshState("正在编辑");
    }

    /** Clears the form so that the next save creates a new article. */
    public void reset() {
        loads++;
        current = null;
        title.setText("");
        content.setText("");
        if (taxonomyLoaded) {
            select(null, Set.of());
        }
        state.setText("新建文章");
        updateActions();
    }

    private void loadTaxonomy() {
        UiSupport.runAsync(this, "加载分类和标签失败", () -> {
            List<Category> categories = taxonomy.categories();
            List<Tag> tags = taxonomy.tags();
            return new Taxonomy(categories, tags);
        }, data -> {
            category.addItem(new CategoryChoice(null, "未分类"));
            for (Category item : data.categories()) {
                category.addItem(new CategoryChoice(item, item.name()));
            }
            for (Tag tag : data.tags()) {
                tagModel.addElement(tag);
            }
            taxonomyLoaded = true;
            if (current == null) {
                select(null, Set.of());
            } else {
                select(current.category(), current.tags());
            }
        }, () -> {
        });
    }

    /** Saves the form; with submitAfter the saved draft also goes to the review queue. */
    private void persist(boolean submitAfter) {
        String name = title.getText().trim();
        if (name.isBlank()) {
            JOptionPane.showMessageDialog(this, "标题不能为空", "无法保存", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Article form = new Article(current == null ? 0 : current.id(),
                current == null ? actor.id() : current.authorId(), null, name, content.getText(),
                ArticleStatus.DRAFT, selectedCategory(), selectedTags(), null, null);
        int load = loads;
        busy = true;
        updateActions();
        UiSupport.runAsync(this, "保存失败", () -> {
            Article saved = articles.save(actor, form);
            RuntimeException rejection = null;
            if (submitAfter) {
                try {
                    articles.submitForReview(actor, saved.id());
                } catch (RuntimeException failure) {
                    rejection = failure;
                }
            }
            return new Outcome(saved, rejection);
        }, outcome -> {
            onChange.run();
            if (load != loads) {
                return;
            }
            if (outcome.rejection() != null) {
                current = outcome.article();
                refreshState("已保存，但未提交");
                UiSupport.showError(this, "提交失败", outcome.rejection());
            } else if (submitAfter) {
                reset();
                state.setText("已提交审核");
            } else {
                current = outcome.article();
                refreshState("已保存");
            }
        }, () -> {
            busy = false;
            updateActions();
        });
    }

    private void refreshState(String action) {
        state.setText(action + " · " + UiSupport.statusLabel(current.status()) + " · ID " + current.id());
        updateActions();
    }

    private void updateActions() {
        save.setEnabled(!busy);
        saveAndSubmit.setEnabled(!busy && (current == null || articles.canSubmit(actor, current)));
        startNew.setEnabled(!busy);
    }

    private Category selectedCategory() {
        CategoryChoice choice = (CategoryChoice) category.getSelectedItem();
        return choice == null ? null : choice.value();
    }

    private Set<Tag> selectedTags() {
        return new LinkedHashSet<>(tagList.getSelectedValuesList());
    }

    private void select(Category selected, Set<Tag> selectedTags) {
        category.setSelectedIndex(category.getItemCount() > 0 ? 0 : -1);
        for (int index = 0; selected != null && index < category.getItemCount(); index++) {
            CategoryChoice choice = category.getItemAt(index);
            if (choice.value() != null && choice.value().id() == selected.id()) {
                category.setSelectedIndex(index);
                break;
            }
        }
        tagList.clearSelection();
        for (int index = 0; index < tagModel.size(); index++) {
            Tag tag = tagModel.get(index);
            for (Tag wanted : selectedTags) {
                if (wanted.id() == tag.id()) {
                    tagList.addSelectionInterval(index, index);
                    break;
                }
            }
        }
    }
}

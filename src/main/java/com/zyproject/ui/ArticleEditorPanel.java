package com.zyproject.ui;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Category;
import com.zyproject.domain.Tag;
import com.zyproject.domain.User;
import com.zyproject.service.ArticleService;
import com.zyproject.service.TaxonomyService;

import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.List;
import java.util.Set;

/** Article editor for authors and administrators. */
public final class ArticleEditorPanel extends JPanel {
    /** The writing sheet never grows wider than this, which keeps its lines easy to read. */
    private static final int SHEET_WIDTH = 880;
    /** The least height of the sheet's body in design pixels, so that a blank sheet fills an ordinary window. */
    private static final int SHEET_LEAST_BODY = 380;

    private final User actor;
    private final ArticleService articles;
    private final TaxonomyService taxonomy;
    private final Runnable onChange;
    private final PageHeader header = new PageHeader("写文章", "");
    private final JTextField title = new JTextField();
    private final JComboBox<CategoryChoice> category = new JComboBox<>();
    private final TagPicker tags = new TagPicker();
    private final EditorArea content = new EditorArea("从这里开始写正文…", SHEET_LEAST_BODY);
    private final ProblemLabel problem = new ProblemLabel();
    private final JButton save = Kit.secondary("保存");
    private final JButton saveAndSubmit = Kit.primary("保存并提交审核");
    private final JButton startNew = Kit.secondary(Icons.plus(), "新建文章");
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

        UiTheme.Palette theme = UiTheme.get();
        setLayout(new BorderLayout(0, 0));
        setBackground(theme.window());
        header.addAction(startNew);
        header.addAction(save);
        header.addAction(saveAndSubmit);
        add(header, BorderLayout.NORTH);
        add(Kit.scroll(buildSheet(), theme.window()), BorderLayout.CENTER);

        startNew.addActionListener(event -> startNew());
        save.addActionListener(event -> persist(false));
        saveAndSubmit.addActionListener(event -> persist(true));
        loadTaxonomy();
        reset();
    }

    /** The writing surface: a sheet of paper with the title, the category and tags, and the body. */
    private JComponent buildSheet() {
        UiTheme.Palette theme = UiTheme.get();

        title.setFont(UiTheme.font(Font.BOLD, 24));
        title.setForeground(theme.text());
        title.setOpaque(false);
        title.setBorder(UiTheme.pad(4, 0, 8, 0));
        title.putClientProperty("JTextField.placeholderText", "无标题文章");

        // A FlowLayout would start the row with its gap, further in than the title above it.
        JPanel meta = new JPanel(new Kit.Inline(10));
        meta.setOpaque(false);
        meta.setBorder(UiTheme.pad(0, 0, 24, 0));
        meta.add(Kit.meta("分类"));
        category.setPreferredSize(new Dimension(UiTheme.px(180), category.getPreferredSize().height));
        meta.add(category);
        meta.add(Box.createHorizontalStrut(UiTheme.px(24)));
        meta.add(Kit.meta("标签"));
        meta.add(tags);

        content.setForeground(theme.text());
        content.setFont(UiTheme.font(Font.PLAIN, 15));

        JPanel sheet = new JPanel();
        sheet.setLayout(new GridBagLayout());
        sheet.setOpaque(false);
        sheet.setBorder(Kit.rounded(theme.surface(), theme.border(), 14, new Insets(40, 48, 48, 48)));
        problem.setBorder(UiTheme.pad(2, 0, 10, 0));
        // The title and the category row keep the height they ask for; the body takes the rest of the sheet.
        GridBagConstraints row = new GridBagConstraints();
        row.gridx = 0;
        row.weightx = 1;
        row.fill = GridBagConstraints.HORIZONTAL;
        row.anchor = GridBagConstraints.LINE_START;
        sheet.add(title, row);
        // Between the title and the rest, so that a complaint about the title sits right under it.
        sheet.add(problem, row);
        sheet.add(meta, row);
        row.weighty = 1;
        row.fill = GridBagConstraints.BOTH;
        sheet.add(content, row);

        Column column = new Column();
        column.setBorder(UiTheme.pad(20, 32, 24, 32));
        column.stack(sheet, SHEET_WIDTH);
        column.stretchTheLastItem();
        return column;
    }

    /** Opens an existing article in the form. */
    public void load(Article article) {
        loads++;
        current = article;
        problem.report(null);
        title.setText(article.title());
        content.setText(article.content());
        content.setCaretPosition(0);
        if (taxonomyLoaded) {
            select(article.category(), article.tags());
        }
        describe("正在编辑");
    }

    /** Clears the form so that the next save creates a new article. */
    public void reset() {
        loads++;
        current = null;
        problem.report(null);
        title.setText("");
        content.setText("");
        content.setCaretPosition(0);
        if (taxonomyLoaded) {
            select(null, Set.of());
        }
        header.setDescription("新文章还没有保存。写好后可以存为草稿，或者直接提交审核。");
        updateActions();
    }

    /** Starts a new article, asking first when what is on the sheet would be lost. */
    private void startNew() {
        if (unsaved() && !Dialogs.confirm(this, Dialogs.Mood.CAUTION, Icons.alert(), "放弃这些修改？",
                "当前文章还没有保存，新建文章后这些修改就没有了。", Kit.danger(null, "放弃"))) {
            return;
        }
        reset();
    }

    /** Whether the sheet holds text that is not saved: an article that was started, or one that was changed. */
    private boolean unsaved() {
        if (current == null) {
            return !title.getText().isBlank() || !content.getText().isBlank();
        }
        return !title.getText().equals(current.title()) || !content.getText().equals(current.content());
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
            this.tags.setTags(data.tags());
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
            // Said on the sheet itself, so that the place to fix it is what the writer looks at next.
            problem.report("请填写标题");
            title.requestFocusInWindow();
            return;
        }
        Article form = new Article(current == null ? 0 : current.id(),
                current == null ? actor.id() : current.authorId(), name, content.getText(),
                ArticleStatus.DRAFT, selectedCategory(), tags.selected(), null, null);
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
                describe("已保存，但未提交");
                UiSupport.showError(this, "提交失败", outcome.rejection());
            } else if (submitAfter) {
                reset();
                header.setDescription("已提交审核。管理员通过后，文章就会发布。");
            } else {
                current = outcome.article();
                describe("已保存");
            }
        }, () -> {
            busy = false;
            updateActions();
        });
    }

    /** Says in the header what the editor is showing, in terms of the article's status. */
    private void describe(String action) {
        String what = switch (current.status()) {
            case DRAFT -> "草稿，其他人读不到它";
            case PENDING_REVIEW -> "正在等待审核";
            case PUBLISHED -> "已经发布";
            case OFFLINE -> "已下线，修改并保存后会回到草稿";
        };
        header.setDescription(action + " · #" + current.id() + " " + what);
        updateActions();
    }

    private void updateActions() {
        boolean editable = current == null || articles.canEdit(actor, current);
        save.setEnabled(!busy && editable);
        saveAndSubmit.setEnabled(!busy && editable && (current == null || articles.canSubmit(actor, current)));
        startNew.setEnabled(!busy);
        title.setEditable(!busy);
        content.setEditable(!busy);
        category.setEnabled(!busy);
        for (Component chip : tags.getComponents()) {
            chip.setEnabled(!busy);
        }
    }

    private Category selectedCategory() {
        CategoryChoice choice = (CategoryChoice) category.getSelectedItem();
        return choice == null ? null : choice.value();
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
        tags.setSelected(selectedTags);
    }
}

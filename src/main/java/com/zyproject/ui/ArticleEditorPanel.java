package com.zyproject.ui;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Category;
import com.zyproject.domain.Image;
import com.zyproject.domain.Tag;
import com.zyproject.domain.User;
import com.zyproject.service.ArticleService;
import com.zyproject.service.BusinessRuleException;
import com.zyproject.service.ImageService;
import com.zyproject.service.TaxonomyService;

import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;

/** Article editor for authors and administrators. */
public final class ArticleEditorPanel extends JPanel {
    /** The writing sheet never grows wider than this, which keeps its lines easy to read. */
    private static final int SHEET_WIDTH = 880;
    /** The least height of the sheet's body in design pixels, so that a blank sheet fills an ordinary window. */
    private static final int SHEET_LEAST_BODY = 380;

    private static final String INSERT_PICTURE = "插入图片";

    private final User actor;
    private final ArticleService articles;
    private final TaxonomyService taxonomy;
    private final ImageService images;
    private final Runnable onChange;
    private final PageHeader header = new PageHeader("写文章", "");
    private final JTextField title = new JTextField();
    private final JComboBox<CategoryChoice> category = new JComboBox<>();
    private final TagPicker tags = new TagPicker();
    private final EditorArea content = new EditorArea("从这里开始写正文…", SHEET_LEAST_BODY);
    private final ProblemLabel problem = new ProblemLabel();
    private final JButton insertPicture = Kit.secondary(Icons.image(), INSERT_PICTURE);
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

    /** A picture that was asked for, with what was wrong with it when it was refused. */
    private record Uploaded(Image image, BusinessRuleException refusal) {
    }

    public ArticleEditorPanel(User actor, ArticleService articles, TaxonomyService taxonomy, ImageService images,
                              Runnable onChange) {
        this.actor = actor;
        this.articles = articles;
        this.taxonomy = taxonomy;
        this.images = images;
        this.onChange = onChange;

        UiTheme.Palette theme = UiTheme.get();
        setLayout(new BorderLayout(0, 0));
        setBackground(theme.window());
        header.addAction(startNew);
        header.addAction(insertPicture);
        header.addAction(save);
        header.addAction(saveAndSubmit);
        add(header, BorderLayout.NORTH);
        add(Kit.scroll(buildSheet(), theme.window()), BorderLayout.CENTER);

        startNew.addActionListener(event -> startNew());
        insertPicture.addActionListener(event -> insertPicture());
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

    /** Asks which picture to put on the sheet. */
    private void insertPicture() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("选择要插入的图片");
        chooser.setFileFilter(new FileNameExtensionFilter("图片（PNG、JPG、GIF）", "png", "jpg", "jpeg", "gif"));
        chooser.setAcceptAllFileFilterUsed(false);
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        putPicture(chooser.getSelectedFile());
    }

    /**
     * Keeps the picture with the blog and puts it on the sheet where the caret is. The sheet waits while the
     * picture is on its way, as it does while an article is saved.
     */
    void putPicture(File file) {
        // Read no more than the service accepts, so that a file far too large is refused before it fills memory.
        int load = loads;
        int at = content.getCaretPosition();
        busy = true;
        insertPicture.setText("正在上传…");
        updateActions();
        UiSupport.runAsync(this, "插入图片失败", () -> {
            try {
                return new Uploaded(images.upload(actor, file.getName(), beginningOf(file)), null);
            } catch (BusinessRuleException refusal) {
                return new Uploaded(null, refusal);
            }
        }, uploaded -> {
            // The writer may have opened another article meanwhile; the picture then belongs to neither.
            if (uploaded.refusal() != null) {
                problem.report(uploaded.refusal().getMessage());
            } else if (load == loads) {
                problem.report(null);
                Placement placement = pictureAt(content.getText(), at, pictureLine(uploaded.image()));
                content.insert(placement.text(), at);
                content.setCaretPosition(at + placement.caret());
            }
            content.requestFocusInWindow();
        }, () -> {
            busy = false;
            insertPicture.setText(INSERT_PICTURE);
            updateActions();
        });
    }

    /** The start of the file, and never more than the service takes, so that a file far too large is not read whole. */
    private static byte[] beginningOf(File file) {
        try (InputStream in = Files.newInputStream(file.toPath())) {
            return in.readNBytes(ImageService.SIZE_LIMIT + 1);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    /**
     * The line an article shows a picture by. Its words come from the name of the file without its ending, for
     * the writer to correct. A bracket or a backslash is left out, because either would end the words early or
     * hide the mark after them, and a name with no letter or digit left, such as "[]()", gives 图片.
     */
    static String pictureLine(Image image) {
        int dot = image.name().lastIndexOf('.');
        String words = (dot >= 0 ? image.name().substring(0, dot) : image.name())
                .replace("[", "").replace("]", "").replace("\\", "").strip();
        boolean says = words.codePoints().anyMatch(Character::isLetterOrDigit);
        return "![" + (says ? words : "图片") + "](/image/" + image.id() + ")";
    }

    /** What goes into the text for a picture, and where the caret goes afterwards, both counted from where it was. */
    record Placement(String text, int caret) {
    }

    /**
     * The piece that puts a line on the sheet at the caret, on a line of its own with an empty line before it
     * and one after. A paragraph the caret sits in is broken around the line; an empty line that is there
     * already is kept as it is. The caret ends on the empty line after the picture, so that writing goes on
     * there and not at the end of the line of the picture.
     */
    static Placement pictureAt(String text, int at, String line) {
        String before = text.substring(0, at);
        String after = text.substring(at);
        String leading = before.isEmpty() ? "" : before.endsWith("\n\n") ? "" : before.endsWith("\n") ? "\n" : "\n\n";
        String trailing = after.startsWith("\n\n") ? "" : after.startsWith("\n") ? "\n" : "\n\n";
        // At least one line break follows the picture, given or added, and the caret goes past it.
        return new Placement(leading + line + trailing, leading.length() + line.length() + 1);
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
        insertPicture.setEnabled(!busy && editable);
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

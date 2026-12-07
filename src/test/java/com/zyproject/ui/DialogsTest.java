package com.zyproject.ui;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.GraphicsEnvironment;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class DialogsTest {
    private static final String ADDRESS = "Duplicate entry '一个很长很长很长很长很长很长很长很长很长的文章标题"
            + "用来看标题列被截断时的效果' for key 'article.uk_author_title' (jdbc:mysql://localhost:3306/db_blog?"
            + "useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai&characterEncoding=utf8mb4)";

    @BeforeAll
    static void putTheControlsInTheirLook() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to build a window");
        new DefaultThemeProvider("flatlaf-light").install();
    }

    @Test
    void everyWindowIsAsWideAndOnlyAsTallAsWhatItHolds() {
        UiSupport.onEventQueue(() -> {
            Dialogs.Sheet brief = question("删除后无法恢复。");
            Dialogs.Sheet wordy = question("当前文章还没有保存，新建文章后这些修改就没有了。"
                    + "新建的文章从一开始就不会带上这些内容，所以请先确认现在用不到它们。".repeat(3));
            Dialogs.Sheet message = new Dialogs.Sheet(null, "账号已创建", Dialogs.Mood.NOTICE, Icons.check(),
                    "已创建管理员 “admin”（ID 1），现在可以用它登录。", null);
            Dialogs.About about = new Dialogs.About(null);
            try {
                for (JDialog window : List.of(brief, wordy, message, about)) {
                    window.pack();
                    assertEquals(UiTheme.px(420), window.getWidth(), window.getTitle());
                    // Nothing spare below the buttons and nothing cut off: the window is what its content asks for.
                    assertEquals(window.getRootPane().getPreferredSize().height, window.getRootPane().getHeight(),
                            window.getTitle());
                }
                assertTrue(wordy.getHeight() > brief.getHeight());

                // The last button ends where the message above it does, at the margin of the sheet.
                for (JDialog window : List.of(brief, wordy, message)) {
                    Container row = window.getRootPane().getDefaultButton().getParent();
                    Component last = row.getComponent(row.getComponentCount() - 1);
                    assertEquals(window.getContentPane().getWidth() - UiTheme.px(36),
                            SwingUtilities.convertPoint(last, last.getWidth(), 0, window.getContentPane()).x,
                            window.getTitle());
                }
            } finally {
                for (JDialog window : List.of(brief, wordy, message, about)) {
                    window.dispose();
                }
            }
        });
    }

    @Test
    void aLongMessageScrollsInsteadOfGrowingTheWindowWithoutEnd() {
        UiSupport.onEventQueue(() -> {
            Dialogs.Sheet brief = new Dialogs.Sheet(null, "保存失败", Dialogs.Mood.PROBLEM, Icons.alert(),
                    "只有草稿可以提交审核。", null);
            Dialogs.Sheet lengthy = new Dialogs.Sheet(null, "保存失败", Dialogs.Mood.PROBLEM, Icons.alert(),
                    "这一段说明很长，需要滚动才能看完整。".repeat(60), null);
            try {
                brief.pack();
                lengthy.pack();

                JScrollPane scroll = first(lengthy.getContentPane(), JScrollPane.class);
                assertNotNull(scroll);
                assertEquals(UiTheme.px(420 - 72), scroll.getWidth());
                assertEquals(UiTheme.px(240), scroll.getHeight());
                assertTrue(lengthy.getHeight() - brief.getHeight() > UiTheme.px(200));
                assertTrue(lengthy.getHeight() - brief.getHeight() <= UiTheme.px(240));
            } finally {
                brief.dispose();
                lengthy.dispose();
            }
        });
    }

    @Test
    void anAddressWithNoBreakInItIsCutWhereTheLineEndsAndNothingIsLost() {
        Dialogs.Message text = new Dialogs.Message(ADDRESS);
        int width = UiTheme.px(348);

        List<String> lines = text.linesAt(width);

        assertTrue(lines.size() > 4, String.join(" | ", lines));
        for (String line : lines) {
            assertTrue(WrappedLabel.widthOf(line, text.getFont()) <= width, line);
        }
        assertEquals(ADDRESS, String.join("", lines));
    }

    @Test
    void theMessageGivesItsHeightForTheWidthItIsLaidOutIn() {
        String sentence = "只有草稿可以提交审核，已经发布的文章要先下线再修改。修改并保存之后，文章会回到草稿。";
        Dialogs.Message text = new Dialogs.Message(sentence);
        int wide = UiTheme.px(348);
        assertEquals(text.linesAt(wide).size() * text.getFontMetrics(text.getFont()).getHeight(),
                text.getPreferredSize().height);

        // A scroll bar beside the message takes some of its width, and the text needs more lines for it.
        text.setBounds(0, 0, wide / 2, text.getPreferredSize().height);

        int lines = text.linesAt(wide / 2).size();
        assertEquals(lines * text.getFontMetrics(text.getFont()).getHeight(), text.getPreferredSize().height);
        assertTrue(lines > text.linesAt(wide).size());
    }

    @Test
    void theSpaceBetweenParagraphsIsKept() {
        Dialogs.Message text = new Dialogs.Message("无法启动应用。\n\nCommunications link failure");

        assertEquals(List.of("无法启动应用。", "", "Communications link failure"),
                text.linesAt(UiTheme.px(348)));
    }

    @Test
    void everyWayBackOutOfAQuestionClosesItAndLeavesItUnanswered() {
        UiSupport.onEventQueue(() -> {
            JButton action = Kit.danger(Icons.trash(), "删除");
            Dialogs.Sheet sheet = question("删除后无法恢复。", action);
            // A window only closes once it is open. This one opens out of sight and without asking for the focus.
            sheet.setModalityType(Dialog.ModalityType.MODELESS);
            sheet.setAutoRequestFocus(false);
            sheet.setLocation(-20000, -20000);
            try {
                JButton back = sheet.getRootPane().getDefaultButton();
                assertEquals("取消", back.getText());
                assertTrue(back.isFocusable());
                assertTrue(action.isFocusable());

                List<Runnable> waysBack = List.of(
                        () -> sheet.getRootPane().getActionMap().get("close").actionPerformed(null),
                        back::doClick);
                for (Runnable wayBack : waysBack) {
                    sheet.setVisible(true);
                    assertTrue(sheet.isVisible());
                    wayBack.run();
                    assertFalse(sheet.isVisible(), "the window closes: " + wayBack);
                    assertFalse(sheet.answer(), "nothing was agreed to: " + wayBack);
                }

                sheet.setVisible(true);
                action.doClick();
                assertFalse(sheet.isVisible());
                assertTrue(sheet.answer(), "删除");
            } finally {
                sheet.dispose();
            }
        });
    }

    @Test
    void aMessageIsDismissedByItsOneButtonWhichEnterReaches() {
        UiSupport.onEventQueue(() -> {
            Dialogs.Sheet sheet = new Dialogs.Sheet(null, "账号已创建", Dialogs.Mood.NOTICE, Icons.check(),
                    "已创建管理员 “admin”。", null);
            try {
                JButton dismiss = sheet.getRootPane().getDefaultButton();
                assertEquals("好", dismiss.getText());
                assertTrue(dismiss.isFocusable(), "the keyboard has to reach the one button there is");
            } finally {
                sheet.dispose();
            }
        });
    }

    private static Dialogs.Sheet question(String text) {
        return question(text, Kit.danger(Icons.trash(), "删除"));
    }

    private static Dialogs.Sheet question(String text, JButton action) {
        return new Dialogs.Sheet(null, "删除这条评论？", Dialogs.Mood.CAUTION, Icons.alert(), text, action);
    }

    private static <T extends Component> T first(Container container, Class<T> type) {
        for (Component component : container.getComponents()) {
            if (type.isInstance(component)) {
                return type.cast(component);
            }
        }
        return null;
    }
}

package com.zyproject.ui;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleStatus;
import org.junit.jupiter.api.Test;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class RejectionDialogTest {
    private static final Article PENDING = new Article(11, 2, "recall", "周末去山里走了走", "正文",
            ArticleStatus.PENDING_REVIEW, null, null, null, null);
    private static final String LONG_TITLE = "一个很长很长很长很长很长很长很长很长很长很长的文章标题，用来看标题换行时的效果，"
            + "再加一些字让它更长一些，看看换行之后的样子";

    @Test
    void aMissingReasonIsAskedForAndTheFormKeepsAsking() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to build the form");
        SwingUtilities.invokeAndWait(() -> {
            RejectionDialog.Form form = new RejectionDialog.Form(null, PENDING);
            try {
                form.getRootPane().getDefaultButton().doClick();
                assertNull(form.answer());
                assertTrue(form.problem.complains());
                assertEquals("请写下驳回的理由", form.problem.getText());

                form.reason.setText("   \n  ");
                form.getRootPane().getDefaultButton().doClick();
                assertNull(form.answer());
                assertEquals("请写下驳回的理由", form.problem.getText());

                form.reason.setText("第二段的例子跑不通，请核对后重新提交。");
                form.getRootPane().getDefaultButton().doClick();
                assertEquals("第二段的例子跑不通，请核对后重新提交。", form.answer());
            } finally {
                form.dispose();
            }
        });
    }

    @Test
    void theReasonGoesBackTrimmedAndTheFormSaysWhichArticleItIsAbout() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to build the form");
        SwingUtilities.invokeAndWait(() -> {
            RejectionDialog.Form form = new RejectionDialog.Form(null, PENDING);
            RejectionDialog.Form unnamed = new RejectionDialog.Form(null,
                    new Article(9, 1, LONG_TITLE, "正文", ArticleStatus.PENDING_REVIEW, null, null, null, null));
            try {
                form.reason.setText("  第二段的例子跑不通。\n请核对后再提交。  \n");
                form.getRootPane().getDefaultButton().doClick();
                assertEquals("第二段的例子跑不通。\n请核对后再提交。", form.answer());

                assertTrue(form.intro.text().contains(PENDING.title()));
                assertTrue(form.intro.text().contains("recall"));
                assertTrue(unnamed.intro.text().contains("未知作者"));
            } finally {
                form.dispose();
                unnamed.dispose();
            }
        });
    }

    @Test
    void leavingTheFormDiscardsWhatWasWritten() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to build the form");
        SwingUtilities.invokeAndWait(() -> {
            RejectionDialog.Form form = new RejectionDialog.Form(null, PENDING);
            try {
                form.reason.setText("已经写了一半");
                form.getRootPane().getActionMap().get("cancel").actionPerformed(null);
                assertNull(form.answer());
                assertFalse(form.problem.complains());
            } finally {
                form.dispose();
            }
        });
    }

    @Test
    void enterWithTheMenuShortcutSendsAndEnterAloneStaysWithTheBox() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to build the form");
        SwingUtilities.invokeAndWait(() -> {
            RejectionDialog.Form form = new RejectionDialog.Form(null, PENDING);
            try {
                int shortcut = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
                assertEquals("send", form.reason.getInputMap(JComponent.WHEN_FOCUSED)
                        .get(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, shortcut)));

                // A new line belongs to the reason, so Enter on its own still goes to the box.
                form.reason.setText("第二段的例子跑不通。");
                form.reason.setCaretPosition(form.reason.getText().length());
                Object newLine = form.reason.getInputMap(JComponent.WHEN_FOCUSED)
                        .get(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0));
                form.reason.getActionMap().get(newLine)
                        .actionPerformed(new ActionEvent(form.reason, ActionEvent.ACTION_PERFORMED, ""));
                assertEquals("第二段的例子跑不通。\n", form.reason.getText());
                assertNull(form.answer());

                form.reason.getActionMap().get("send").actionPerformed(null);
                assertEquals("第二段的例子跑不通。", form.answer());
            } finally {
                form.dispose();
            }
        });
    }

    @Test
    void theFormIsAsTallAsWhatItShowsHoweverLongTheTitleIs() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to build the form");
        SwingUtilities.invokeAndWait(() -> {
            RejectionDialog.Form shortTitle = new RejectionDialog.Form(null, PENDING);
            RejectionDialog.Form longTitle = new RejectionDialog.Form(null,
                    new Article(9, 1, LONG_TITLE, "正文", ArticleStatus.PENDING_REVIEW, null, null, null, null));
            try {
                assertEquals(UiTheme.px(520), shortTitle.getSize().width);
                assertEquals(shortTitle.getPreferredSize(), shortTitle.getSize());
                assertEquals(longTitle.getPreferredSize(), longTitle.getSize());
                assertEquals(shortTitle.getWidth(), longTitle.getWidth());
                // A longer title adds lines above; the box to write in keeps the six rows it was given.
                assertEquals(shortTitle.reason.getHeight(), longTitle.reason.getHeight());
                assertTrue(longTitle.getHeight() > shortTitle.getHeight());
            } finally {
                shortTitle.dispose();
                longTitle.dispose();
            }
        });
    }

    @Test
    void theButtonsStandEightPixelsApartAndEndWhereTheBoxToWriteInDoes() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to build the form");
        SwingUtilities.invokeAndWait(() -> {
            RejectionDialog.Form form = new RejectionDialog.Form(null, PENDING);
            Container content = form.getContentPane();
            JButton reject = form.getRootPane().getDefaultButton();
            JButton cancel = (JButton) reject.getParent().getComponent(0);
            try {
                assertEquals(UiTheme.px(8), reject.getX() - cancel.getX() - cancel.getWidth());
                // The box is what the area to write in scrolls in.
                assertEquals(rightEdge(form.reason.getParent().getParent(), content), rightEdge(reject, content));
            } finally {
                form.dispose();
            }
        });
    }

    /** Where a component ends, counted from the left edge of the window's content. */
    private static int rightEdge(Component component, Container content) {
        return SwingUtilities.convertPoint(component, component.getWidth(), 0, content).x;
    }
}

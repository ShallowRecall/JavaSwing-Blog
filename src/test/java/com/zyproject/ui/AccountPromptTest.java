package com.zyproject.ui;

import com.zyproject.domain.Role;
import org.junit.jupiter.api.Test;

import javax.swing.JButton;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class AccountPromptTest {
    @Test
    void problemWithNamesWhatIsMissing() {
        char[] secret = "secret".toCharArray();

        assertEquals("请输入用户名", AccountPrompt.problemWith("  ", secret, secret));
        assertEquals("请输入密码", AccountPrompt.problemWith("admin", new char[0], new char[0]));
        assertEquals("两次输入的密码不一致",
                AccountPrompt.problemWith("admin", secret, "other".toCharArray()));
        assertNull(AccountPrompt.problemWith("admin", secret, secret));
    }

    @Test
    void theProblemTheFormReopenedForIsShownAndOtherwiseReplacedByAHint() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to build the form");
        SwingUtilities.invokeAndWait(() -> {
            AccountPrompt.Form reopened = new AccountPrompt.Form("admin", AccountPrompt.takenName("admin"));
            try {
                assertTrue(reopened.problem.isVisible());
                assertTrue(reopened.problem.complains());
                assertEquals(AccountPrompt.takenName("admin"), reopened.problem.getText());
                // The name is what has to change, so its field is the one pointed at.
                assertEquals("error", reopened.username.getClientProperty("JComponent.outline"));
                reopened.username.setText("admin2");
                assertNull(reopened.username.getClientProperty("JComponent.outline"));
                assertEquals(AccountPrompt.takenName("admin"), reopened.problem.getText());
            } finally {
                reopened.dispose();
            }

            AccountPrompt.Form fresh = new AccountPrompt.Form(null, null);
            try {
                assertFalse(fresh.problem.complains());
                assertEquals("第一个账号请选择「管理员」。", fresh.problem.getText());
                assertNull(fresh.username.getClientProperty("JComponent.outline"));
            } finally {
                fresh.dispose();
            }
        });
    }

    @Test
    void theCreateButtonWaitsForMatchingPasswords() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to build the form");
        SwingUtilities.invokeAndWait(() -> {
            AccountPrompt.Form form = new AccountPrompt.Form("", null);
            try {
                form.username.setText("  admin  ");
                form.password.setText("secret");
                form.confirmation.setText("other");
                form.role.setSelectedItem(Role.AUTHOR);

                form.getRootPane().getDefaultButton().doClick();
                assertNull(form.answer());
                assertEquals("两次输入的密码不一致", form.problem.getText());
                assertEquals("error", form.confirmation.getClientProperty("JComponent.outline"));

                // The outline goes with the edit that answers it; the complaint waits for the next attempt.
                form.confirmation.setText("secret");
                assertNull(form.confirmation.getClientProperty("JComponent.outline"));
                assertEquals("两次输入的密码不一致", form.problem.getText());
                form.getRootPane().getDefaultButton().doClick();
                assertEquals("admin", form.answer().username());
                assertEquals(Role.AUTHOR, form.answer().role());
                assertArrayEquals("secret".toCharArray(), form.answer().password());
            } finally {
                form.dispose();
            }
        });
    }

    @Test
    void theButtonsStandEightPixelsApartAndEndWhereTheFieldsDo() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to build the form");
        SwingUtilities.invokeAndWait(() -> {
            AccountPrompt.Form form = new AccountPrompt.Form(null, null);
            Container content = form.getContentPane();
            JButton create = form.getRootPane().getDefaultButton();
            JButton cancel = (JButton) create.getParent().getComponent(0);
            try {
                assertEquals(UiTheme.px(8), create.getX() - cancel.getX() - cancel.getWidth());
                assertEquals(rightEdge(form.role, content), rightEdge(create, content));
                assertEquals(content.getWidth() - UiTheme.px(36), rightEdge(create, content));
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

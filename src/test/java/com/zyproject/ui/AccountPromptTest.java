package com.zyproject.ui;

import com.zyproject.domain.Role;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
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
    void theProblemTheFormReopenedForIsShownAndOtherwiseHidden() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to build the form");
        SwingUtilities.invokeAndWait(() -> {
            AccountPrompt.Form reopened = new AccountPrompt.Form("admin", AccountPrompt.takenName("admin"));
            try {
                assertTrue(reopened.problem.isVisible());
                assertEquals(AccountPrompt.takenName("admin"), reopened.problem.getText());
            } finally {
                reopened.dispose();
            }

            AccountPrompt.Form fresh = new AccountPrompt.Form(null, null);
            try {
                assertFalse(fresh.problem.isVisible());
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

                form.confirmation.setText("secret");
                form.getRootPane().getDefaultButton().doClick();
                assertEquals("admin", form.answer().username());
                assertEquals(Role.AUTHOR, form.answer().role());
                assertArrayEquals("secret".toCharArray(), form.answer().password());
            } finally {
                form.dispose();
            }
        });
    }
}

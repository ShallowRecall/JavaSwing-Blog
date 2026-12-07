package com.zyproject.ui;

import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.ReviewDecision;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.Insets;
import java.lang.reflect.InvocationTargetException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class UiSupport {
    static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    .withZone(ZoneId.systemDefault());

    private UiSupport() {
    }

    static GridBagConstraints labelConstraints(int row) {
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = 0;
        constraints.gridy = row;
        constraints.anchor = GridBagConstraints.NORTHWEST;
        constraints.insets = new Insets(5, 0, 5, 12);
        return constraints;
    }

    static GridBagConstraints fieldConstraints(int row) {
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = 1;
        constraints.gridy = row;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.insets = new Insets(5, 0, 5, 0);
        return constraints;
    }

    static JScrollPane table(JTable table) {
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);
        return new JScrollPane(table);
    }

    static JButton button(String text) {
        JButton button = new JButton(text);
        button.setFocusable(false);
        return button;
    }

    static JTextArea textArea(int rows) {
        JTextArea area = new JTextArea(rows, 40);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        return area;
    }

    static String statusLabel(ArticleStatus status) {
        return switch (status) {
            case DRAFT -> "草稿";
            case PENDING_REVIEW -> "待审核";
            case PUBLISHED -> "已发布";
            case OFFLINE -> "已下线";
        };
    }

    static String decisionLabel(ReviewDecision decision) {
        return switch (decision) {
            case SUBMITTED -> "已提交";
            case APPROVED -> "已通过";
            case REJECTED -> "已驳回";
            case OFFLINE -> "已下线";
        };
    }

    static String roleLabel(Role role) {
        return switch (role) {
            case ADMIN -> "管理员";
            case AUTHOR -> "作者";
            case READER -> "读者";
        };
    }

    /** The label of the strongest role the user holds. */
    static String roleLabel(User user) {
        if (user.hasRole(Role.ADMIN)) {
            return roleLabel(Role.ADMIN);
        }
        if (user.hasRole(Role.AUTHOR)) {
            return roleLabel(Role.AUTHOR);
        }
        return roleLabel(Role.READER);
    }

    /** Escapes user-written text for a component that renders HTML and keeps its line breaks. */
    static String html(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>");
    }

    /** The deepest message in the cause chain, which is where service rules and SQL errors are reported. */
    static String rootMessage(Throwable failure) {
        String message = failure.getMessage();
        Throwable cause = failure.getCause();
        for (int depth = 0; cause != null && depth < 10; depth++) {
            if (cause.getMessage() != null) {
                message = cause.getMessage();
            }
            cause = cause.getCause();
        }
        return message == null ? failure.getClass().getSimpleName() : message;
    }

    static void showError(Component owner, String title, Throwable failure) {
        JOptionPane.showMessageDialog(owner, rootMessage(failure), title, JOptionPane.ERROR_MESSAGE);
    }

    /** Runs work on the event dispatch thread and rethrows what it fails with on the calling thread. */
    static void onEventQueue(Runnable work) {
        try {
            SwingUtilities.invokeAndWait(work);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException(cause);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** Runs work off the event dispatch thread; onSettled runs on that thread after success or failure. */
    static <T> void runAsync(Component owner, String errorTitle, Supplier<T> work, Consumer<T> onSuccess,
                             Runnable onSettled) {
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() {
                return work.get();
            }

            @Override
            protected void done() {
                onSettled.run();
                try {
                    onSuccess.accept(get());
                } catch (Exception failure) {
                    showError(owner, errorTitle, failure);
                }
            }
        }.execute();
    }
}

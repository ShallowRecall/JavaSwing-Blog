package com.zyproject.ui;

import org.junit.jupiter.api.Test;

import java.net.ConnectException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StartupErrorTest {
    @Test
    void aRefusedConnectionSaysToStartTheDatabaseAndKeepsWhatWasReported() {
        // What the pool throws when nothing answers at the address: its own exception around the driver's own.
        SQLException link = new SQLNonTransientConnectionException("Communications link failure", "08S01", 0,
                new ConnectException("Connection refused (connect failed)"));
        RuntimeException pool = new IllegalStateException("Failed to initialize pool", link);

        String message = StartupError.message(pool);

        // The title above already says that the application did not start, so the text under it does not.
        assertTrue(message.startsWith("连不上数据库。MySQL 可能没有启动"), message);
        assertTrue(message.endsWith("\n\nConnection refused (connect failed)"), message);
    }

    @Test
    void theConfigurationIsAskedForOnlyWhenTheDatabaseFailed() {
        SQLException unknown = new SQLException("Table 'db_blog.article' doesn't exist", "42S02");

        assertEquals("数据库出了问题，请检查数据库配置（BLOG_DB_URL、BLOG_DB_USER、BLOG_DB_PASSWORD）。"
                        + "\n\nTable 'db_blog.article' doesn't exist",
                StartupError.message(new RuntimeException(unknown)));
        assertEquals("程序遇到了没有预料到的问题，下面是它报告的信息。\n\nboom",
                StartupError.message(new IllegalStateException("boom")));
        assertFalse(UiSupport.isDatabaseFailure(new IllegalStateException("boom")));
    }

    @Test
    void aTakenNameIsSaidToBeTaken() {
        SQLException duplicate = new SQLException(
                "Duplicate entry 'admin' for key 'uq_users_username'", "23000");

        assertEquals("这个用户名已经有人用了，请换一个。\n\nDuplicate entry 'admin' for key "
                + "'uq_users_username'", StartupError.message(new RuntimeException(duplicate)));
    }
}

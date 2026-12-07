package com.zyproject.ui;

import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.ReviewDecision;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLException;
import javax.swing.UIManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiSupportTest {
    @Test
    void installsAnUsableLookAndFeel() {
        new DefaultThemeProvider("flatlaf-dark").install();

        assertNotNull(UIManager.getLookAndFeel());
    }

    @Test
    void missingResourceReturnsNullWithoutThrowing() {
        assertNull(ResourceLoader.icon("assets/does-not-exist.png"));
    }

    @Test
    void htmlEscapesMarkupAndKeepsLineBreaks() {
        assertEquals("a &lt;b&gt; &amp; c<br>next", UiSupport.html("a <b> & c\nnext"));
    }

    @Test
    void rootMessageReachesTheDeepestCause() {
        RuntimeException wrapped = new RuntimeException("wrapper",
                new IllegalStateException("Table 'articles' doesn't exist"));

        assertEquals("Table 'articles' doesn't exist", UiSupport.rootMessage(wrapped));
        assertEquals("IllegalStateException", UiSupport.rootMessage(new IllegalStateException()));
    }

    @Test
    void aRefusedConnectionIsExplainedWhereverItIsWrapped() {
        SQLException link = new SQLNonTransientConnectionException("Communications link failure", "08S01", 0,
                new ConnectException("Connection refused (connect failed)"));
        RuntimeException pool = new IllegalStateException("Failed to initialize pool", link);

        assertTrue(UiSupport.explain(pool).startsWith("连不上数据库"));
    }

    @Test
    void whatIsSaidPreciselyWinsOverTheBrokenLinkReportedWithIt() {
        // MySQL answers a login it does not take the way of with state 08001, which also says the link failed.
        SQLException login = new SQLNonTransientConnectionException("Public Key Retrieval is not allowed", "08001");

        assertTrue(UiSupport.explain(new RuntimeException(login)).startsWith("MySQL 拒绝了这种登录方式"));
    }

    @Test
    void theOtherCausesAPersonCanSetRightAreNamed() {
        SQLException denied = new SQLException("Access denied for user 'blog'@'localhost' (using password: YES)",
                "28000");

        assertTrue(UiSupport.explain(new RuntimeException("Failed to initialize pool", denied))
                .startsWith("数据库拒绝了连接"));
        assertTrue(UiSupport.explain(new RuntimeException(new SQLException("Unknown database 'db_blgo'", "42000")))
                .startsWith("配置里的数据库不存在"));
        assertTrue(UiSupport.explain(new RuntimeException(new UnknownHostException("db.example")))
                .startsWith("找不到数据库的主机"));
        assertTrue(UiSupport.explain(new RuntimeException("Validate failed: Migrations have failed validation"))
                .startsWith("数据库的迁移记录和程序对不上"));
    }

    @Test
    void anyOtherFailureIsLeftToItsOwnMessage() {
        assertNull(UiSupport.explain(null));
        assertNull(UiSupport.explain(new IllegalStateException("Table 'articles' doesn't exist")));
    }

    @Test
    @Timeout(5)
    void aCauseThatPointsBackAtAnEarlierOneIsNotFollowedForever() {
        RuntimeException first = new IllegalStateException("first");
        RuntimeException second = new IllegalStateException("second");
        first.initCause(second);
        second.initCause(first);

        assertNull(UiSupport.explain(first));
    }

    @Test
    void workflowLabelsAreReadableChinese() {
        assertEquals("待审核", UiSupport.statusLabel(ArticleStatus.PENDING_REVIEW));
        assertEquals("已驳回", UiSupport.decisionLabel(ReviewDecision.REJECTED));
    }
}

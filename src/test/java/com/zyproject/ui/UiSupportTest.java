package com.zyproject.ui;

import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.ReviewDecision;
import org.junit.jupiter.api.Test;

import javax.swing.UIManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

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
    void workflowLabelsAreReadableChinese() {
        assertEquals("待审核", UiSupport.statusLabel(ArticleStatus.PENDING_REVIEW));
        assertEquals("已驳回", UiSupport.decisionLabel(ReviewDecision.REJECTED));
    }
}

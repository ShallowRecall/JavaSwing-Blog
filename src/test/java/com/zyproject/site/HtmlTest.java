package com.zyproject.site;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HtmlTest {
    @Test
    void markupAndQuotesAreEscaped() {
        assertEquals("&lt;b a=&quot;1&quot;&gt; &amp; &#39;x&#39;", Html.esc("<b a=\"1\"> & 'x'"));
        assertEquals("", Html.esc(null));
    }

    @Test
    void bodyKeepsLineBreaksAndSetsIndentedLinesApartAsCode() {
        assertEquals("<p>第一行\n第二行</p><pre><code>int x = 1;\n    int y = 2;</code></pre><p>结尾 &lt;b&gt;</p>",
                Html.body("第一行\r\n第二行\n\n    int x = 1;\n        int y = 2;\n\n\n结尾 <b>\n"));
        assertEquals("<pre><code>one();\ntwo();</code></pre>", Html.body("    one();\n\ttwo();"));
        assertEquals("", Html.body("  \n\n"));
    }

    @Test
    void excerptIsOneLineAndEndsWithAnEllipsisWhereItWasCut() {
        assertEquals("一句话", Html.excerpt("  一句话\n\n", 10));
        assertEquals("一二三四六…", Html.excerpt("一二三四六七八", 5));
        assertEquals("一二三🌍…", Html.excerpt("一二三🌍六七八", 5));
    }

    @Test
    void pathSegmentsKeepPlainCharactersAndEncodeTheRest() {
        assertEquals("%E5%AD%A6%E4%B9%A0%20java%2Bx%2Fy", Html.segment("学习 java+x/y"));
        assertEquals("a-b._~", Html.segment("a-b._~"));
        assertEquals("a+b%2Bc", Html.query("a b+c"));
    }

    @Test
    void readingTimeIsRoundedAndNeverBelowAMinute() {
        assertEquals(1, Html.minutes("  短 "));
        assertEquals(1, Html.minutes("字".repeat(599)));
        assertEquals(3, Html.minutes("字".repeat(1000)));
    }
}

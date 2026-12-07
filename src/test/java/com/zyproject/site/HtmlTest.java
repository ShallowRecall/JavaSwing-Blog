package com.zyproject.site;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HtmlTest {
    @Test
    void markupAndQuotesAreEscaped() {
        assertEquals("&lt;b a=&quot;1&quot;&gt; &amp; &#39;x&#39;", Html.esc("<b a=\"1\"> & 'x'"));
        assertEquals("", Html.esc(null));
    }

    @Test
    void bodyKeepsLineBreaksAndSetsIndentedLinesApartAsCode() {
        assertEquals("<p>第一行<br>第二行</p>\n<pre><code>int x = 1;\n    int y = 2;\n</code></pre>\n"
                + "<p>结尾 &lt;b&gt;</p>\n",
                Html.body("第一行\r\n第二行\n\n    int x = 1;\n        int y = 2;\n\n\n结尾 <b>\n"));
        assertEquals("<pre><code>one();\ntwo();\n</code></pre>\n", Html.body("    one();\n\ttwo();"));
        assertEquals("", Html.body("  \n\n"));
    }

    @Test
    void bodyKeepsPlainTextAsParagraphsAndEscapesWhatLooksLikeMarkup() {
        assertEquals("<p>第一段</p>\n<p>第二段</p>\n", Html.body("第一段\n\n第二段"));
        assertEquals("<p>甲 &amp; 乙 &lt; 丙<br>丁 &gt; 戊</p>\n", Html.body("甲 & 乙 < 丙\r\n丁 > 戊"));
        assertEquals("<p>x&lt;y&gt;z 与 1&lt;2</p>\n", Html.body("x<y>z 与 1<2"));
    }

    @Test
    void bodyShowsHtmlAsText() {
        assertEquals("<p>&lt;script&gt;alert(1)&lt;/script&gt; &lt;img src=x onerror=alert(1)&gt;</p>\n",
                Html.body("<script>alert(1)</script> <img src=x onerror=alert(1)>"));
        assertEquals("<p>&lt;script&gt;\nalert(1)\n&lt;/script&gt;</p>\n", Html.body("<script>\nalert(1)\n</script>"));
        assertEquals("<p>&lt;b a=&quot;1&quot;&gt; &amp; 'x'&lt;/b&gt;</p>\n", Html.body("<b a=\"1\"> & 'x'</b>"));
        assertEquals("<p>之前 &lt;!-- 注释 --&gt; 之后</p>\n", Html.body("之前 <!-- 注释 --> 之后"));
    }

    @Test
    void bodyRendersHeadingsListsQuotationsRulesAndLineBreaks() {
        assertEquals("""
                <h1>一级</h1>
                <h2>二级</h2>
                <h6>六级</h6>
                <p>#没有空格不是标题</p>
                """, Html.body("# 一级\n\n## 二级\n\n###### 六级\n#没有空格不是标题"));
        assertEquals("""
                <ul>
                <li>包含 <em>斜体</em> 和 <strong>粗体</strong></li>
                <li>第二项
                <ul>
                <li>子项</li>
                </ul>
                </li>
                <li>第三项</li>
                </ul>
                <ol start="3">
                <li>丙</li>
                </ol>
                """, Html.body("* 包含 *斜体* 和 **粗体**\n* 第二项\n  * 子项\n* 第三项\n\n3. 丙"));
        assertEquals("""
                <blockquote>
                <p>引用<br>第二行</p>
                </blockquote>
                <p>普通段落</p>
                """, Html.body("> 引用\n> 第二行\n\n普通段落"));
        assertEquals("<p>上<br />\n下<br />\n末</p>\n<hr />\n<p>分隔线之后</p>\n",
                Html.body("上  \n下\\\n末\n\n---\n\n分隔线之后"));
    }

    @Test
    void bodyRendersCodeBlocksAndInlineCode() {
        assertEquals("""
                <pre><code class="language-java">int x = 1;
                    int y = 2;
                </code></pre>
                <p>行内代码 <code>a &lt; b &amp;&amp; c</code> 保留尖括号</p>
                """, Html.body("```java\nint x = 1;\n    int y = 2;\n```\n\n行内代码 `a < b && c` 保留尖括号"));
        assertEquals("<pre><code>没有写语言\n</code></pre>\n", Html.body("~~~\n没有写语言\n~~~"));
    }

    @Test
    void bodyRendersTables() {
        assertEquals("""
                <table>
                <thead>
                <tr>
                <th>名称</th>
                <th align="center">说明</th>
                <th align="right">代码</th>
                </tr>
                </thead>
                <tbody>
                <tr>
                <td><strong>a</strong></td>
                <td align="center"><code>b</code></td>
                <td align="right">c</td>
                </tr>
                <tr>
                <td>d</td>
                <td align="center">e</td>
                <td align="right">f</td>
                </tr>
                </tbody>
                </table>
                """, Html.body("| 名称 | 说明 | 代码 |\n| --- | :-: | ---: |\n| **a** | `b` | c |\n| d | e | f |"));
    }

    @Test
    void bodyDropsAnAddressThatIsNotAWebPageAnEmailOrAPathOnThisSite() {
        for (String address : List.of("javascript:alert(1)", "JaVaScRiPt:alert(1)", "vbscript:msgbox(1)",
                "file:///etc/passwd", "data:text/html,<script>alert(1)</script>", "data:image/svg+xml,<svg/>")) {
            assertEquals("<p><a rel=\"nofollow\" href=\"\">点我</a></p>\n", Html.body("[点我](" + address + ")"),
                    address);
            assertEquals("<p><img src=\"\" alt=\"图\" /></p>\n", Html.body("![图](" + address + ")"), address);
        }
        for (String text : List.of("[x](&#106;avascript:alert(1))", "[x]\n\n[x]: javascript:alert(1)")) {
            assertEquals("<p><a rel=\"nofollow\" href=\"\">x</a></p>\n", Html.body(text), text);
        }
        assertEquals("<p><a rel=\"nofollow\" href=\"\">javascript:alert(1)</a></p>\n",
                Html.body("<javascript:alert(1)>"));
    }

    @Test
    void bodyKeepsWebMailAndSiteAddresses() {
        assertEquals("<p><a rel=\"nofollow\" href=\"https://example.com/a?b=1&amp;c=2\">链接</a></p>\n",
                Html.body("[链接](https://example.com/a?b=1&c=2)"));
        assertEquals("<p><a rel=\"nofollow\" href=\"/article/3\">站内</a></p>\n", Html.body("[站内](/article/3)"));
        assertEquals("<p><a rel=\"nofollow\" href=\"mailto:me@example.com\">写信</a></p>\n",
                Html.body("[写信](mailto:me@example.com)"));
        assertEquals("<p><img src=\"/favicon.svg\" alt=\"图标\" /></p>\n", Html.body("![图标](/favicon.svg)"));
        assertEquals("<p><a rel=\"nofollow\" href=\"https://example.com\">"
                + "<img src=\"/favicon.svg\" alt=\"图标\" /></a></p>\n",
                Html.body("[![图标](/favicon.svg)](https://example.com)"));
    }

    @Test
    void bodyKeepsQuotesInsideAttributes() {
        assertEquals("<p><a rel=\"nofollow\" href=\"https://example.com/a&quot;onmouseover=&quot;alert(1)\">x</a></p>\n",
                Html.body("[x](https://example.com/a\"onmouseover=\"alert(1))"));
        assertEquals("<p><a rel=\"nofollow\" href=\"https://example.com\" title=\"说 &quot;你好&quot;\">x</a></p>\n",
                Html.body("[x](https://example.com \"说 \\\"你好\\\"\")"));
        assertEquals("<p><img src=\"/favicon.svg\" alt=\"图标&quot;引号&quot;\" title=\"标题\" /></p>\n",
                Html.body("![图标\"引号\"](/favicon.svg \"标题\")"));
        assertEquals("<pre><code class=\"language-java&quot;\">int x;\n</code></pre>\n",
                Html.body("```java\" onmouseover=\"alert(1)\nint x;\n```"));
    }

    @Test
    void excerptIsOneLineAndEndsWithAnEllipsisWhereItWasCut() {
        assertEquals("一句话", Html.excerpt("  一句话\n\n", 10));
        assertEquals("一二三四六…", Html.excerpt("一二三四六七八", 5));
        assertEquals("一二三🌍…", Html.excerpt("一二三🌍六七八", 5));
    }

    @Test
    void excerptHoldsTheWordsWithoutTheMarksThatFormatThem() {
        assertEquals("标题 第一项 第二项 粗体、行内代码 与 链接 图", Html.excerpt("""
                # 标题

                - 第一项
                - 第二项

                **粗体**、`行内代码` 与 [链接](https://example.com "标题")

                ![图](javascript:alert(1))
                """, 200));
        assertEquals("甲 乙 1 2", Html.excerpt("| 甲 | 乙 |\n| --- | --- |\n| 1 | 2 |", 200));
        assertEquals("int x; <b>粗</b> 和 一二", Html.excerpt("```\nint x;\n```\n\n<b>粗</b> 和\n一二", 200));
        assertEquals("标题 第一项…", Html.excerpt("# 标题\n\n第一项第二项", 6));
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

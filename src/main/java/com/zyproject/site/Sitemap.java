package com.zyproject.site;

import java.time.Instant;

/** The sitemap, in the format of sitemaps.org, which names every page a search engine may list. */
final class Sitemap {
    static final String TYPE = "application/xml; charset=utf-8";
    /** A sitemap may name 50,000 addresses, and a page of articles holds 100. */
    static final int PAGES = 500;

    private final String siteUrl;
    private final StringBuilder out = new StringBuilder("""
            <?xml version="1.0" encoding="UTF-8"?>
            <urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
            """);

    /** siteUrl is where the site is, as the request names it, without a slash at the end. */
    Sitemap(String siteUrl) {
        this.siteUrl = siteUrl;
    }

    /** Adds the page at the path of this site. lastModified is when it last changed, when that is known. */
    void add(String path, Instant lastModified) {
        out.append("<url><loc>").append(Html.xml(siteUrl + path)).append("</loc>");
        if (lastModified != null) {
            out.append("<lastmod>").append(Html.date(lastModified)).append("</lastmod>");
        }
        out.append("</url>\n");
    }

    String xml() {
        return out.append("</urlset>\n").toString();
    }
}

package com.zyproject.site;

/** A reply sent instead of the page that was asked for, with the words the visitor reads. */
final class HttpException extends RuntimeException {
    private final int status;
    private final String title;
    private final String text;

    private HttpException(int status, String title, String text) {
        super(title);
        this.status = status;
        this.title = title;
        this.text = text;
    }

    static HttpException notFound(String title, String text) {
        return new HttpException(404, title, text);
    }

    static HttpException noPage() {
        return notFound("没有找到这个页面", "地址可能写错了，或者内容已经移动。");
    }

    static HttpException noArticle() {
        return notFound("没有找到这篇文章", "它可能已经下线，或者地址写错了。");
    }

    static HttpException methodNotAllowed() {
        return new HttpException(405, "不支持这个请求", "这个网站只接受打开页面的请求。");
    }

    int status() {
        return status;
    }

    String title() {
        return title;
    }

    String text() {
        return text;
    }
}

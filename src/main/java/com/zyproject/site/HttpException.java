package com.zyproject.site;

/** A reply sent instead of what was asked for, with the words the visitor reads. */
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

    /** The body holds a form of this site but one escape in it cannot be read. */
    static HttpException unreadableForm() {
        return new HttpException(400, "表单没有读出来", "请回到刚才的页面，刷新后再试一次。");
    }

    /** The body is not in the format every form of this site sends. */
    static HttpException wrongFormKind() {
        return new HttpException(415, "只接受表单", "这个地址只接收网站页面里的表单。");
    }

    /** The form does not repeat the secret of the page it says it was opened from. */
    static HttpException untrustedForm() {
        return new HttpException(403, "页面已过期", "请回到刚才的页面，刷新后再试一次。");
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

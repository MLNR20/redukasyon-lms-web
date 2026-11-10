package com.mycompany.lms_redukasyon.security;

import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;

/**
 * Cleans rich-text HTML from the editor so it can be stored and rendered without
 * escaping: anything outside the allow-list (scripts, event handlers, iframes,
 * javascript: links, ...) is removed. Never trust the browser to do this.
 */
public final class HtmlSanitizer {

    /** What the editor can produce, and nothing more. */
    private static final Safelist ALLOWED = Safelist.none()
            .addTags("p", "br", "strong", "em", "u", "s", "blockquote", "pre", "code",
                    "h1", "h2", "h3", "ul", "ol", "li", "a", "span")
            .addAttributes("a", "href")
            // class carries editor formatting (ql-indent-1, ql-align-center, ql-syntax)
            .addAttributes("p", "class")
            .addAttributes("li", "class")
            .addAttributes("h1", "class")
            .addAttributes("h2", "class")
            .addAttributes("h3", "class")
            .addAttributes("pre", "class")
            .addAttributes("blockquote", "class")
            .addProtocols("a", "href", "http", "https", "mailto")
            .addEnforcedAttribute("a", "rel", "noopener noreferrer")
            .addEnforcedAttribute("a", "target", "_blank");

    private HtmlSanitizer() {
    }

    /** The visible text of some HTML (tags removed), e.g. for list excerpts. Never null. */
    public static String plainText(String html) {
        return html == null ? "" : Jsoup.parse(html).text();
    }

    /**
     * @return cleaned HTML, or null if the input is null or has no visible text
     *         (the editor's "empty" value is {@code <p><br></p>}).
     */
    public static String clean(String html) {
        if (html == null || html.trim().isEmpty()) {
            return null;
        }
        String cleaned = Jsoup.clean(html, ALLOWED);
        return Jsoup.parse(cleaned).text().trim().isEmpty() ? null : cleaned;
    }
}

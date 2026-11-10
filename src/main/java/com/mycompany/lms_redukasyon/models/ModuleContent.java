package com.mycompany.lms_redukasyon.models;

import com.mycompany.lms_redukasyon.security.HtmlSanitizer;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * One piece of learning material inside a {@link Module}: a text lesson, a video or a link.
 * Many contents belong to one module; this side owns the foreign key ({@code module_id}).
 */
@Entity
@Table(name = "module_contents")
public class ModuleContent extends BaseEntity {

    @ManyToOne(optional = false)
    @JoinColumn(name = "module_id", nullable = false)
    private Module module;

    @Column(nullable = false, length = 200)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "content_type", nullable = false, length = 20)
    private ContentType type = ContentType.TEXT;

    /** Rich text (HTML from the editor) for TEXT items, always cleaned by {@link HtmlSanitizer}. */
    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String body;

    /** Address for VIDEO and LINK items (http/https only; checked by the servlet). */
    @Column(length = 1000)
    private String url;

    /** Order inside the module, starting at 1. Lower comes first. */
    @Column(nullable = false)
    private int position = 1;

    public ModuleContent() {
    }

    public Module getModule() {
        return module;
    }

    public void setModule(Module module) {
        this.module = module;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public ContentType getType() {
        return type;
    }

    public void setType(ContentType type) {
        this.type = type == null ? ContentType.TEXT : type;
    }

    public String getBody() {
        return body;
    }

    /** Sanitizes the HTML before storing it; null/blank becomes null. */
    public void setBody(String html) {
        this.body = HtmlSanitizer.clean(html);
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    @Override
    public String toString() {
        return "ModuleContent{id=" + getId() + ", title=" + title + ", type=" + type + "}";
    }
}

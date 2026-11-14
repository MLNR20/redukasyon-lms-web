package com.mycompany.lms_redukasyon.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * A badge students can earn. Automatic awards ({@link AwardCriteria} other than MANUAL) are granted when a
 * student's progress reaches {@code threshold}; manual ones are granted by hand. Retiring an award is a
 * soft delete: students keep nothing visible for it, but the history is not lost.
 */
@Entity
@Table(name = "awards")
public class Award extends BaseEntity {

    /** Stable identifier, e.g. {@code FIRST_STEPS}. Unique across all rows, retired ones included. */
    @Column(nullable = false, unique = true, length = 60)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 255)
    private String description;

    /** A Lucide icon name, e.g. {@code trophy}. The page falls back to a default for unknown names. */
    @Column(nullable = false, length = 40)
    private String icon = "award";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private AwardCriteria criteria = AwardCriteria.MANUAL;

    /** How much of the criterion is needed (ignored for MANUAL awards). */
    @Column(name = "threshold_value", nullable = false)
    private int threshold;

    public Award() {
    }

    public Award(String code, String name, String description, String icon, AwardCriteria criteria, int threshold) {
        this.code = code;
        this.name = name;
        this.description = description;
        this.icon = icon;
        this.criteria = criteria;
        this.threshold = threshold;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getIcon() {
        return icon;
    }

    public void setIcon(String icon) {
        this.icon = icon;
    }

    public AwardCriteria getCriteria() {
        return criteria;
    }

    public void setCriteria(AwardCriteria criteria) {
        this.criteria = criteria;
    }

    public int getThreshold() {
        return threshold;
    }

    public void setThreshold(int threshold) {
        this.threshold = threshold;
    }

    public boolean isManual() {
        return criteria == AwardCriteria.MANUAL;
    }

    @Override
    public String toString() {
        return "Award{" + code + "}";
    }
}

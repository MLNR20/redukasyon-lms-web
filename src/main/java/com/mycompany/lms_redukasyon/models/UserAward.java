package com.mycompany.lms_redukasyon.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** One {@link Award} earned by one {@link User}. A user can earn each award once. */
@Entity
@Table(name = "user_awards",
        uniqueConstraints = @UniqueConstraint(name = "uq_user_award", columnNames = {"user_id", "award_id"}))
public class UserAward extends BaseEntity {

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(optional = false)
    @JoinColumn(name = "award_id", nullable = false)
    private Award award;

    /** Who granted it by hand; null when the system granted it automatically. */
    @ManyToOne
    @JoinColumn(name = "awarded_by_id")
    private User awardedBy;

    @Column(length = 255)
    private String note;

    public UserAward() {
    }

    public UserAward(User user, Award award, User awardedBy, String note) {
        this.user = user;
        this.award = award;
        this.awardedBy = awardedBy;
        this.note = note;
    }

    public User getUser() {
        return user;
    }

    public Award getAward() {
        return award;
    }

    public User getAwardedBy() {
        return awardedBy;
    }

    public String getNote() {
        return note;
    }
}

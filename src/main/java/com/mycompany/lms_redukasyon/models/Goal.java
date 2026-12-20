package com.mycompany.lms_redukasyon.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * A goal the whole LMS is working towards. Only one goal is active at a time; the name is unique among
 * goals that have not been deleted. Both rules live in {@code LiveRowRules}, so write goals through
 * {@code GoalRepository}.
 */
@Entity
@Table(name = "goals")
public class Goal extends BaseEntity implements Activatable {

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 500)
    private String description;

    @Column(name = "is_active", nullable = false)
    private boolean active = false;

    public Goal() {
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

    @Override
    public boolean isActive() {
        return active;
    }

    @Override
    public void setActive(boolean active) {
        this.active = active;
    }

    @Override
    public String toString() {
        return "Goal{id=" + getId() + ", active=" + active + "}";
    }
}

package com.mycompany.lms_redukasyon.models;

/** An entity of which at most one live row may be active (see {@code LiveRowRules.activateOnly}). */
public interface Activatable {

    boolean isActive();

    void setActive(boolean active);
}

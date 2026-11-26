package com.carecircle.circle;

import com.carecircle.auth.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

/** One user's membership in one circle: their role and place in the escalation chain. */
@Entity
@Table(name = "memberships")
public class Membership {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "circle_id")
    private CareCircle circle;

    // Stored as the text 'ADMIN' / 'CAREGIVER' / 'VIEWER'. Never use EnumType.ORDINAL:
    // reordering the enum would silently change everyone's role.
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    /** 1 = contacted first when a dose is missed. Null for members not in the chain (viewers). */
    private Integer escalationOrder;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected Membership() {
    }

    public Membership(User user, CareCircle circle, Role role, Integer escalationOrder, Instant createdAt) {
        this.user = user;
        this.circle = circle;
        this.role = role;
        this.escalationOrder = escalationOrder;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public CareCircle getCircle() {
        return circle;
    }

    public Role getRole() {
        return role;
    }

    public Integer getEscalationOrder() {
        return escalationOrder;
    }

    public boolean can(CirclePermission permission) {
        return role.can(permission);
    }

    // Package-private: only services in this package change memberships, and they keep the
    // escalation chain consistent while doing so.
    void changeRole(Role newRole) {
        this.role = newRole;
    }

    void setEscalationOrder(Integer escalationOrder) {
        this.escalationOrder = escalationOrder;
    }
}

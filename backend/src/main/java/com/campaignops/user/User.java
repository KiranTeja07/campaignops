package com.campaignops.user;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

import com.campaignops.common.StringSetConverter;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String username;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(nullable = false, length = 150)
    private String email;

    @Convert(converter = StringSetConverter.class)
    @Column(name = "roles", nullable = false, length = 200)
    private Set<String> roles = new LinkedHashSet<>();

    @Convert(converter = StringSetConverter.class)
    @Column(name = "approver_groups", length = 200)
    private Set<String> approverGroups = new LinkedHashSet<>();

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected User() {
    }

    public User(String username, String passwordHash, String displayName, String email,
                Set<Role> roles, Set<String> approverGroups) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.email = email;
        this.roles = roles.stream().map(Enum::name).collect(Collectors.toCollection(LinkedHashSet::new));
        this.approverGroups = new LinkedHashSet<>(approverGroups);
    }

    public boolean hasRole(Role role) {
        return roles.contains(role.name());
    }

    public boolean isApproverFor(String group) {
        return hasRole(Role.APPROVER) && approverGroups.contains(group);
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getEmail() {
        return email;
    }

    public Set<String> getRoles() {
        return Set.copyOf(roles);
    }

    public Set<String> getApproverGroups() {
        return Set.copyOf(approverGroups);
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

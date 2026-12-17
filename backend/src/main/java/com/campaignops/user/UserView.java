package com.campaignops.user;

import java.util.Set;
import java.util.TreeSet;

public record UserView(Long id, String username, String displayName, String email,
                       Set<String> roles, Set<String> approverGroups) {

    public static UserView of(User u) {
        return new UserView(u.getId(), u.getUsername(), u.getDisplayName(), u.getEmail(),
                new TreeSet<>(u.getRoles()), new TreeSet<>(u.getApproverGroups()));
    }
}

package com.campaignops.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import com.campaignops.common.NotFoundException;
import com.campaignops.user.User;
import com.campaignops.user.UserRepository;

/** Loads the authenticated user fresh from the database, so role and group changes apply immediately. */
@Component
public class CurrentUser {

    private final UserRepository users;

    public CurrentUser(UserRepository users) {
        this.users = users;
    }

    public User get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new IllegalStateException("No authenticated user");
        }
        return users.findByUsername(auth.getName()).orElseThrow(() -> new NotFoundException("User", auth.getName()));
    }
}

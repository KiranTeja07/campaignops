package com.campaignops.user;

import java.util.List;
import java.util.TreeSet;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserRepository users;

    public UserController(UserRepository users) {
        this.users = users;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public List<UserView> list() {
        return users.findAllByActiveTrueOrderByDisplayName().stream().map(UserView::of).toList();
    }

    /** Approver groups that currently have at least one active approver (used by the rule editor). */
    @GetMapping("/approver-groups")
    public List<String> approverGroups() {
        TreeSet<String> groups = new TreeSet<>();
        users.findAllByActiveTrueOrderByDisplayName().stream()
                .filter(u -> u.hasRole(Role.APPROVER))
                .forEach(u -> groups.addAll(u.getApproverGroups()));
        return List.copyOf(groups);
    }
}

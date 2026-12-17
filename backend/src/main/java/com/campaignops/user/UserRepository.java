package com.campaignops.user;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUsername(String username);

    List<User> findByUsernameIn(Collection<String> usernames);

    List<User> findAllByActiveTrueOrderByDisplayName();

    /** Active approvers belonging to any of the given groups. Group sets are tiny, so this filters in memory. */
    default List<User> findApproversInGroups(Collection<String> groups) {
        if (groups.isEmpty()) {
            return List.of();
        }
        return findAllByActiveTrueOrderByDisplayName().stream()
                .filter(u -> groups.stream().anyMatch(u::isApproverFor))
                .toList();
    }
}

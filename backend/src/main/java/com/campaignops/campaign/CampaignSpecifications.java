package com.campaignops.campaign;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

import org.springframework.data.jpa.domain.Specification;

import jakarta.persistence.criteria.Predicate;

public final class CampaignSpecifications {

    private CampaignSpecifications() {
    }

    public static Specification<Campaign> matching(CampaignFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (notEmpty(filter.statuses())) {
                predicates.add(root.get("status").in(filter.statuses()));
            }
            if (hasText(filter.typeCode())) {
                predicates.add(cb.equal(root.get("typeCode"), filter.typeCode()));
            }
            if (filter.region() != null) {
                predicates.add(cb.equal(root.get("region"), filter.region()));
            }
            if (hasText(filter.owner())) {
                predicates.add(cb.equal(root.get("owner").get("username"), filter.owner()));
            }
            if (hasText(filter.query())) {
                String like = "%" + filter.query().trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), like),
                        cb.like(cb.lower(root.get("reference")), like)));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private static boolean notEmpty(Collection<?> c) {
        return c != null && !c.isEmpty();
    }

    public record CampaignFilter(List<CampaignStatus> statuses, String typeCode, Region region, String owner,
                                 String query) {
    }
}

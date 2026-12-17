package com.campaignops.campaign;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface CampaignRepository extends JpaRepository<Campaign, Long>, JpaSpecificationExecutor<Campaign> {

    @Override
    @EntityGraph(attributePaths = "owner")
    Page<Campaign> findAll(Specification<Campaign> spec, Pageable pageable);

    @EntityGraph(attributePaths = "owner")
    Optional<Campaign> findWithOwnerById(Long id);

    /** Row lock that serialises workflow transitions on one campaign (e.g. two approvers deciding at once). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Campaign c join fetch c.owner where c.id = :id")
    Optional<Campaign> findForUpdate(@Param("id") Long id);

    @Query("select c.status as status, count(c) as total from Campaign c group by c.status")
    List<StatusCount> countByStatus();

    interface StatusCount {
        CampaignStatus getStatus();

        long getTotal();
    }
}

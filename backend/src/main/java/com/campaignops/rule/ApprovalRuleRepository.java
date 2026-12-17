package com.campaignops.rule;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ApprovalRuleRepository extends JpaRepository<ApprovalRule, Long> {

    List<ApprovalRule> findAllByOrderByStepOrderAscNameAsc();

    List<ApprovalRule> findByActiveTrue();
}

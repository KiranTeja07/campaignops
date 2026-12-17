package com.campaignops.workflow;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ApprovalTaskRepository extends JpaRepository<ApprovalTask, Long> {

    List<ApprovalTask> findByCampaignIdAndRoundOrderByStepOrderAscIdAsc(Long campaignId, int round);

    List<ApprovalTask> findByCampaignIdOrderByRoundAscStepOrderAscIdAsc(Long campaignId);

    /** Pending tasks of the current round for campaigns still awaiting approval. */
    @Query("""
            select t from ApprovalTask t
              join fetch t.campaign c
              join fetch c.owner
             where t.status = com.campaignops.workflow.TaskStatus.PENDING
               and t.round = c.submissionRound
               and c.status = com.campaignops.campaign.CampaignStatus.SUBMITTED
               and t.approverGroup in :groups
            """)
    List<ApprovalTask> findOpenForGroups(@Param("groups") Collection<String> groups);

    @Query("""
            select t from ApprovalTask t
             where t.campaign.id in :campaignIds
               and t.round = t.campaign.submissionRound
               and t.status = com.campaignops.workflow.TaskStatus.PENDING
            """)
    List<ApprovalTask> findPendingForCampaigns(@Param("campaignIds") Collection<Long> campaignIds);
}

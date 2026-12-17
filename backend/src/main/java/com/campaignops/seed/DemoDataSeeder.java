package com.campaignops.seed;

import static com.campaignops.workflow.WorkflowAction.APPROVE;
import static com.campaignops.workflow.WorkflowAction.CANCEL;
import static com.campaignops.workflow.WorkflowAction.COMPLETE;
import static com.campaignops.workflow.WorkflowAction.REJECT;
import static com.campaignops.workflow.WorkflowAction.START;
import static com.campaignops.workflow.WorkflowAction.SUBMIT;
import static com.campaignops.workflow.WorkflowAction.UPDATE_PROGRESS;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.campaignops.campaign.Campaign;
import com.campaignops.campaign.CampaignDtos.CampaignRequest;
import com.campaignops.campaign.CampaignService;
import com.campaignops.campaign.Priority;
import com.campaignops.campaign.Region;
import com.campaignops.form.FieldType;
import com.campaignops.form.FormField;
import com.campaignops.form.FormTemplate;
import com.campaignops.form.FormTemplateRepository;
import com.campaignops.rule.ApprovalRule;
import com.campaignops.rule.ApprovalRuleRepository;
import com.campaignops.user.Role;
import com.campaignops.user.User;
import com.campaignops.user.UserRepository;
import com.campaignops.workflow.WorkflowAction;
import com.campaignops.workflow.WorkflowService;

/**
 * Seeds demo users, campaign types, approval rules and sample campaigns on an empty database.
 * Sample campaigns are driven through {@link WorkflowService}, so their audit trails and
 * notifications are real rather than inserted by hand.
 */
@Component
@Order(1)
@ConditionalOnProperty(prefix = "app.seed", name = "enabled", havingValue = "true", matchIfMissing = true)
public class DemoDataSeeder implements ApplicationRunner {

    public static final String DEMO_PASSWORD = "password123";

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final UserRepository users;
    private final FormTemplateRepository templates;
    private final ApprovalRuleRepository rules;
    private final CampaignService campaigns;
    private final WorkflowService workflow;
    private final PasswordEncoder passwordEncoder;

    public DemoDataSeeder(UserRepository users, FormTemplateRepository templates, ApprovalRuleRepository rules,
                          CampaignService campaigns, WorkflowService workflow, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.templates = templates;
        this.rules = rules;
        this.campaigns = campaigns;
        this.workflow = workflow;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (users.count() > 0) {
            return;
        }
        try {
            seedUsers();
        } catch (DataIntegrityViolationException e) {
            // Several replicas starting on an empty database: the unique username constraint picks one seeder.
            log.info("Demo data is being seeded by another instance; skipping");
            return;
        }
        seedTemplates();
        seedRules();
        seedCampaigns();
        log.info("Seeded demo data: {} users, {} campaign types, {} rules", users.count(), templates.count(), rules.count());
    }

    private void seedUsers() {
        String hash = passwordEncoder.encode(DEMO_PASSWORD);
        users.saveAll(List.of(
                new User("admin", hash, "Asha Admin", "admin@campaignops.dev", Set.of(Role.ADMIN, Role.REQUESTER), Set.of()),
                new User("alice", hash, "Alice Fernandes", "alice@campaignops.dev", Set.of(Role.REQUESTER), Set.of()),
                new User("ravi", hash, "Ravi Kumar", "ravi@campaignops.dev", Set.of(Role.REQUESTER), Set.of()),
                new User("bob", hash, "Bob Mathews", "bob@campaignops.dev", Set.of(Role.REQUESTER, Role.APPROVER), Set.of("MARKETING")),
                new User("maria", hash, "Maria Lopez", "maria@campaignops.dev", Set.of(Role.APPROVER), Set.of("MARKETING")),
                new User("carol", hash, "Carol Chen", "carol@campaignops.dev", Set.of(Role.APPROVER), Set.of("FINANCE")),
                new User("dave", hash, "Dave Wilson", "dave@campaignops.dev", Set.of(Role.APPROVER), Set.of("LEGAL")),
                new User("erin", hash, "Erin Okafor", "erin@campaignops.dev", Set.of(Role.APPROVER), Set.of("EXECUTIVE"))));
    }

    private void seedTemplates() {
        templates.saveAll(List.of(
                new FormTemplate("EMAIL", "Email campaign", "Newsletters, drips and one-off email blasts", List.of(
                        select("audienceSegment", "Audience segment", true,
                                List.of("All customers", "New customers", "Loyalty members", "Churn risk")),
                        text("subjectLine", "Subject line", true, 120, null, "Your spring rewards are here"),
                        number("sendVolume", "Planned send volume", true, 1000d, 5_000_000d),
                        email("senderEmail", "Sender address", true),
                        checkbox("abTest", "Run an A/B subject-line test"))),
                new FormTemplate("SOCIAL_MEDIA", "Social media campaign", "Organic and paid social, including influencer work", List.of(
                        multiselect("platforms", "Platforms", true,
                                List.of("Facebook", "Instagram", "LinkedIn", "X", "YouTube", "TikTok")),
                        number("postCount", "Number of posts", true, 1d, 500d),
                        text("hashtag", "Campaign hashtag", false, 40, "^#[A-Za-z0-9_]+$", "#SpringDeals"),
                        checkbox("influencerInvolved", "Involves paid influencers"))),
                new FormTemplate("EVENT", "Event", "Conferences, webinars, pop-ups and partner events", List.of(
                        text("venue", "Venue or platform", true, 150, null, "Pune Convention Centre"),
                        select("format", "Format", true, List.of("In-person", "Virtual", "Hybrid")),
                        number("expectedAttendees", "Expected attendees", true, 10d, 100_000d),
                        date("eventDate", "Event date", true),
                        checkbox("cateringRequired", "Catering required"))),
                new FormTemplate("PROMOTION", "Promotion / coupon", "Discounts, coupon codes and limited-time offers", List.of(
                        select("discountType", "Discount type", true, List.of("Percentage", "Flat amount", "Buy one get one")),
                        number("discountValue", "Discount value", true, 1d, 1000d),
                        text("couponCode", "Coupon code", true, 16, "^[A-Z0-9]{4,16}$", "SPRING25"),
                        number("redemptionLimit", "Redemption limit", false, 1d, 10_000_000d),
                        new FormField("terms", "Terms and conditions", FieldType.TEXTAREA, true, null, null, null,
                                2000, null, null, "Shown to customers at checkout")))));
    }

    private void seedRules() {
        rules.saveAll(List.of(
                rule("Marketing lead review", "Every campaign is reviewed by marketing leadership", 1, "MARKETING",
                        Set.of(), Set.of(), Set.of(), null),
                rule("Finance review for budgets of 50k+", "Budget at or above 50,000", 2, "FINANCE",
                        Set.of(), Set.of(), Set.of(), new BigDecimal("50000")),
                rule("Legal review for EU campaigns", "GDPR and consumer-law review", 2, "LEGAL",
                        Set.of(), Set.of("EU"), Set.of(), null),
                rule("Legal review for promotions", "Coupon terms and pricing claims", 2, "LEGAL",
                        Set.of("PROMOTION"), Set.of(), Set.of(), null),
                rule("Executive sign-off for budgets of 250k+", "Budget at or above 250,000", 3, "EXECUTIVE",
                        Set.of(), Set.of(), Set.of(), new BigDecimal("250000")),
                rule("Executive sign-off for critical campaigns", "Any campaign marked CRITICAL", 3, "EXECUTIVE",
                        Set.of(), Set.of(), Set.of("CRITICAL"), null)));
    }

    private void seedCampaigns() {
        LocalDate today = LocalDate.now();

        Campaign springEmail = create("alice", "Spring Loyalty Email Blast", "EMAIL", 15_000, Region.NA, Priority.MEDIUM,
                today.minusDays(40), today.minusDays(10), emailForm("Loyalty members", "Your spring rewards are here", 250_000));
        act(springEmail, "alice", SUBMIT, null);
        act(springEmail, "bob", APPROVE, "Looks good, go ahead.");
        act(springEmail, "alice", START, null);
        progress(springEmail, "alice", 60);
        act(springEmail, "alice", COMPLETE, "Open rate 38%, CTR 6.1%.");

        Campaign blackFriday = create("ravi", "Black Friday Mega Promo", "PROMOTION", 120_000, Region.NA, Priority.HIGH,
                today.plusDays(20), today.plusDays(27), promoForm("Percentage", 30, "BFRIDAY30"));
        act(blackFriday, "ravi", SUBMIT, null);
        act(blackFriday, "maria", APPROVE, "Strong offer. Finance and legal to confirm.");

        Campaign webinar = create("alice", "EU Product Launch Webinar", "EVENT", 40_000, Region.EU, Priority.HIGH,
                today.minusDays(5), today.plusDays(25), eventForm("Zoom Webinars", "Virtual", 1500, today.plusDays(14)));
        act(webinar, "alice", SUBMIT, null);
        act(webinar, "bob", APPROVE, null);
        act(webinar, "dave", APPROVE, "Consent wording reviewed for GDPR.");
        act(webinar, "alice", START, null);
        progress(webinar, "alice", 45);

        create("ravi", "Instagram Creator Collab", "SOCIAL_MEDIA", 8_000, Region.APAC, Priority.LOW,
                today.plusDays(30), today.plusDays(60),
                Map.of("platforms", List.of("Instagram", "TikTok"), "postCount", 24, "hashtag", "#CreatorCollab"));

        Campaign winBack = create("alice", "Q3 Win-back Email Series", "EMAIL", 22_000, Region.LATAM, Priority.MEDIUM,
                today.plusDays(10), today.plusDays(40), emailForm("Churn risk", "We miss you: 20% off your next plan", 80_000));
        act(winBack, "alice", SUBMIT, "Three-touch series; creative attached in the brief.");

        Campaign holidayCoupon = create("ravi", "Holiday Coupon Drop", "PROMOTION", 30_000, Region.EU, Priority.MEDIUM,
                today.plusDays(35), today.plusDays(45), promoForm("Flat amount", 15, "HOLIDAY15"));
        act(holidayCoupon, "ravi", SUBMIT, null);
        act(holidayCoupon, "bob", APPROVE, null);
        act(holidayCoupon, "dave", REJECT, "Coupon terms are missing the EU regional disclaimer and expiry date.");

        Campaign summit = create("alice", "Annual Partner Summit", "EVENT", 300_000, Region.NA, Priority.CRITICAL,
                today.plusDays(60), today.plusDays(62), eventForm("Austin Convention Center", "In-person", 2500, today.plusDays(60)));
        act(summit, "alice", SUBMIT, null);
        act(summit, "maria", APPROVE, null);
        act(summit, "carol", APPROVE, "Budget fits the FY envelope.");

        Campaign videoSeries = create("bob", "Brand Awareness Video Series", "SOCIAL_MEDIA", 60_000, Region.MEA, Priority.MEDIUM,
                today.plusDays(7), today.plusDays(90),
                Map.of("platforms", List.of("YouTube", "LinkedIn"), "postCount", 12, "influencerInvolved", true));
        act(videoSeries, "bob", SUBMIT, null);
        act(videoSeries, "maria", APPROVE, null);
        act(videoSeries, "carol", APPROVE, null);

        Campaign popUp = create("ravi", "Retail Pop-up Weekend", "EVENT", 25_000, Region.APAC, Priority.LOW,
                today.plusDays(15), today.plusDays(17), eventForm("Phoenix Mall, Pune", "In-person", 800, today.plusDays(15)));
        act(popUp, "ravi", CANCEL, "Venue no longer available.");
    }

    private Campaign create(String owner, String title, String type, long budget, Region region, Priority priority,
                            LocalDate start, LocalDate end, Map<String, Object> form) {
        return campaigns.create(new CampaignRequest(title, title + " — demo campaign seeded at startup.", type,
                BigDecimal.valueOf(budget), region, priority, start, end, form, null), user(owner));
    }

    private void act(Campaign c, String username, WorkflowAction action, String comment) {
        workflow.transition(c.getId(), action, comment, null, user(username));
    }

    private void progress(Campaign c, String username, int value) {
        workflow.transition(c.getId(), UPDATE_PROGRESS, null, value, user(username));
    }

    private User user(String username) {
        return users.findByUsername(username).orElseThrow();
    }

    private static Map<String, Object> emailForm(String segment, String subject, int volume) {
        return Map.of("audienceSegment", segment, "subjectLine", subject, "sendVolume", volume,
                "senderEmail", "news@campaignops.dev", "abTest", true);
    }

    private static Map<String, Object> promoForm(String discountType, int value, String code) {
        return Map.of("discountType", discountType, "discountValue", value, "couponCode", code,
                "redemptionLimit", 50_000, "terms", "One use per customer. Not combinable with other offers.");
    }

    private static Map<String, Object> eventForm(String venue, String format, int attendees, LocalDate date) {
        return Map.of("venue", venue, "format", format, "expectedAttendees", attendees,
                "eventDate", date.toString(), "cateringRequired", !"Virtual".equals(format));
    }

    private static ApprovalRule rule(String name, String description, int step, String group, Set<String> types,
                                     Set<String> regions, Set<String> priorities, BigDecimal minBudget) {
        return new ApprovalRule(name, step, group)
                .apply(name, description, step, group, types, regions, priorities, minBudget, null, true);
    }

    private static FormField text(String key, String label, boolean required, Integer maxLength, String pattern,
                                  String placeholder) {
        return new FormField(key, label, FieldType.TEXT, required, null, null, null, maxLength, pattern, placeholder, null);
    }

    private static FormField number(String key, String label, boolean required, Double min, Double max) {
        return new FormField(key, label, FieldType.NUMBER, required, null, min, max, null, null, null, null);
    }

    private static FormField email(String key, String label, boolean required) {
        return new FormField(key, label, FieldType.EMAIL, required, null, null, null, 150, null, "news@example.com", null);
    }

    private static FormField date(String key, String label, boolean required) {
        return new FormField(key, label, FieldType.DATE, required, null, null, null, null, null, null, null);
    }

    private static FormField checkbox(String key, String label) {
        return new FormField(key, label, FieldType.CHECKBOX, false, null, null, null, null, null, null, null);
    }

    private static FormField select(String key, String label, boolean required, List<String> options) {
        return new FormField(key, label, FieldType.SELECT, required, options, null, null, null, null, null, null);
    }

    private static FormField multiselect(String key, String label, boolean required, List<String> options) {
        return new FormField(key, label, FieldType.MULTISELECT, required, options, null, null, null, null, null, null);
    }
}

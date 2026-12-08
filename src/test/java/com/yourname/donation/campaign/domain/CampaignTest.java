package com.yourname.donation.campaign.domain;

import com.yourname.donation.campaign.CampaignStatus;
import com.yourname.donation.campaign.CampaignType;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CampaignTest {

    private static final LocalDate START = LocalDate.of(2035, 1, 1);

    private Campaign.Content content(CampaignType type, Long goal, LocalDate start, LocalDate end) {
        return new Campaign.Content("Xây trường", "Mô tả ngắn", "<p>Mô tả</p>", 1L, type, null, "Hà Giang", "Xã A",
                goal, "Trẻ em vùng cao", start, end);
    }

    private Campaign.Content valid() {
        return content(CampaignType.FUNDRAISING, 5_000_000L, START, START.plusDays(30));
    }

    private Campaign campaignIn(CampaignStatus status) {
        Campaign campaign = Campaign.create(10L, "xay-truong-abc123", valid());
        ReflectionTestUtils.setField(campaign, "status", status);
        return campaign;
    }

    private void assertCode(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    // ------------------------------------------------------------------ tạo (BR-CP-2, BR-CP-3)

    @Test
    void create_startsAsDraft() {
        Campaign campaign = Campaign.create(10L, "xay-truong-abc123", valid());
        assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.DRAFT);
        assertThat(campaign.getRaisedAmount()).isZero();
    }

    @Test
    void create_endNotAfterStart_isRejected() {
        assertCode(() -> Campaign.create(10L, "s", content(CampaignType.FUNDRAISING, 5_000_000L, START, START)),
                ErrorCode.INVALID_CAMPAIGN_SCHEDULE);
        assertCode(() -> Campaign.create(10L, "s", content(CampaignType.FUNDRAISING, 5_000_000L, START, START.minusDays(1))),
                ErrorCode.INVALID_CAMPAIGN_SCHEDULE);
    }

    @Test
    void create_durationIsAtMost180Days() {
        assertThat(Campaign.create(10L, "s", content(CampaignType.FUNDRAISING, 5_000_000L, START, START.plusDays(180))))
                .isNotNull();
        assertCode(() -> Campaign.create(10L, "s", content(CampaignType.FUNDRAISING, 5_000_000L, START, START.plusDays(181))),
                ErrorCode.INVALID_CAMPAIGN_SCHEDULE);
    }

    @Test
    void create_fundraisingGoalMustBeAtLeastOneMillion_withTheBoundaryAccepted() {
        assertThat(Campaign.create(10L, "s", content(CampaignType.FUNDRAISING, 1_000_000L, START, START.plusDays(5)))).isNotNull();
        assertCode(() -> Campaign.create(10L, "s", content(CampaignType.FUNDRAISING, 999_999L, START, START.plusDays(5))),
                ErrorCode.GOAL_TOO_LOW);
        assertCode(() -> Campaign.create(10L, "s", content(CampaignType.HYBRID, null, START, START.plusDays(5))),
                ErrorCode.GOAL_TOO_LOW);
    }

    @Test
    void create_volunteerCampaign_ignoresAnyGoal() {
        Campaign campaign = Campaign.create(10L, "s", content(CampaignType.VOLUNTEER, 5_000_000L, START, START.plusDays(5)));
        assertThat(campaign.getGoalAmount()).isNull();
    }

    // ------------------------------------------------------------------ sửa (BR-CP-4, BR-CP-5)

    @Test
    void edit_inDraft_changesEverything() {
        Campaign campaign = campaignIn(CampaignStatus.DRAFT);
        campaign.edit(new Campaign.Content("Tên mới", "ngắn", "<p>dài</p>", 2L, CampaignType.HYBRID, null, "Nghệ An", "x",
                2_000_000L, "b", START.plusDays(1), START.plusDays(40)));
        assertThat(campaign.getTitle()).isEqualTo("Tên mới");
        assertThat(campaign.getType()).isEqualTo(CampaignType.HYBRID);
    }

    @Test
    void edit_whilePendingReview_isRejected() {
        assertCode(() -> campaignIn(CampaignStatus.PENDING_REVIEW).edit(valid()), ErrorCode.CAMPAIGN_NOT_EDITABLE);
    }

    @Test
    void edit_whenEndedClosedOrSuspended_isRejected() {
        for (CampaignStatus status : new CampaignStatus[]{CampaignStatus.ENDED, CampaignStatus.CLOSED, CampaignStatus.SUSPENDED}) {
            assertCode(() -> campaignIn(status).edit(valid()), ErrorCode.CAMPAIGN_NOT_EDITABLE);
        }
    }

    @Test
    void edit_rejectedCampaign_movesBackToDraft() {
        Campaign campaign = campaignIn(CampaignStatus.REJECTED);
        campaign.edit(valid());
        assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.DRAFT);
    }

    @Test
    void edit_activeCampaign_mayChangeDescriptionAndRaiseTheGoal() {
        Campaign campaign = campaignIn(CampaignStatus.ACTIVE);
        Campaign.Content c = valid();
        campaign.edit(new Campaign.Content(c.title(), "ngắn mới", "<p>mô tả mới</p>", c.categoryId(), c.type(), null,
                c.province(), c.address(), 9_000_000L, c.beneficiaryInfo(), c.startDate(), c.endDate()));
        assertThat(campaign.getDescription()).isEqualTo("<p>mô tả mới</p>");
        assertThat(campaign.getGoalAmount()).isEqualTo(9_000_000L);
    }

    @Test
    void edit_activeCampaign_cannotLowerTheGoalBelowTheAmountAlreadyRaised() {
        Campaign campaign = campaignIn(CampaignStatus.ACTIVE);
        ReflectionTestUtils.setField(campaign, "raisedAmount", 3_000_000L);
        Campaign.Content c = valid();

        assertCode(() -> campaign.edit(new Campaign.Content(c.title(), c.shortDescription(), c.description(), c.categoryId(),
                c.type(), null, c.province(), c.address(), 2_999_999L, c.beneficiaryInfo(), c.startDate(), c.endDate())),
                ErrorCode.GOAL_BELOW_RAISED);
        campaign.edit(new Campaign.Content(c.title(), c.shortDescription(), c.description(), c.categoryId(),
                c.type(), null, c.province(), c.address(), 3_000_000L, c.beneficiaryInfo(), c.startDate(), c.endDate()));
        assertThat(campaign.getGoalAmount()).isEqualTo(3_000_000L);
    }

    @Test
    void edit_activeCampaign_cannotChangeTitleTypeCategoryOrDates() {
        Campaign campaign = campaignIn(CampaignStatus.ACTIVE);
        Campaign.Content c = valid();

        assertCode(() -> campaign.edit(new Campaign.Content("Tên khác", c.shortDescription(), c.description(),
                c.categoryId(), c.type(), null, c.province(), c.address(), c.goalAmount(), c.beneficiaryInfo(),
                c.startDate(), c.endDate())), ErrorCode.CAMPAIGN_NOT_EDITABLE);
        assertCode(() -> campaign.edit(new Campaign.Content(c.title(), c.shortDescription(), c.description(),
                c.categoryId(), c.type(), null, c.province(), c.address(), c.goalAmount(), c.beneficiaryInfo(),
                c.startDate(), c.endDate().plusDays(5))), ErrorCode.CAMPAIGN_NOT_EDITABLE);
        assertCode(() -> campaign.edit(new Campaign.Content(c.title(), c.shortDescription(), c.description(), 99L,
                c.type(), null, c.province(), c.address(), c.goalAmount(), c.beneficiaryInfo(), c.startDate(),
                c.endDate())), ErrorCode.CAMPAIGN_NOT_EDITABLE);
    }

    // ------------------------------------------------------------------ chuyển trạng thái

    @Test
    void happyPath_draftToClosed() {
        Campaign campaign = campaignIn(CampaignStatus.DRAFT);
        campaign.submit();
        campaign.approve();
        campaign.activate();
        campaign.pause();
        campaign.resume();
        campaign.end(LocalDate.of(2035, 2, 15));
        assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.ENDED);
        assertThat(campaign.getReportDeadline()).isEqualTo(LocalDate.of(2035, 3, 17));   // BR-CP-9: +30 ngày
        campaign.close();
        assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.CLOSED);
    }

    @Test
    void invalidTransitions_areRejectedWithAStateError() {
        assertCode(() -> campaignIn(CampaignStatus.DRAFT).approve(), ErrorCode.INVALID_STATE_TRANSITION);
        assertCode(() -> campaignIn(CampaignStatus.ACTIVE).submit(), ErrorCode.INVALID_STATE_TRANSITION);
        assertCode(() -> campaignIn(CampaignStatus.PENDING_REVIEW).activate(), ErrorCode.INVALID_STATE_TRANSITION);
        assertCode(() -> campaignIn(CampaignStatus.CLOSED).pause(), ErrorCode.INVALID_STATE_TRANSITION);
        assertCode(() -> campaignIn(CampaignStatus.ACTIVE).close(), ErrorCode.INVALID_STATE_TRANSITION);
    }

    @Test
    void requestChangesAndReject_returnToDraftOrRejected() {
        Campaign requested = campaignIn(CampaignStatus.PENDING_REVIEW);
        requested.requestChanges();
        assertThat(requested.getStatus()).isEqualTo(CampaignStatus.DRAFT);

        Campaign rejected = campaignIn(CampaignStatus.PENDING_REVIEW);
        rejected.reject();
        assertThat(rejected.getStatus()).isEqualTo(CampaignStatus.REJECTED);
    }

    @Test
    void campaignWithMoney_cannotBeDeleted_onlyClosed() {
        Campaign campaign = campaignIn(CampaignStatus.ACTIVE);
        ReflectionTestUtils.setField(campaign, "raisedAmount", 1L);
        assertCode(campaign::softDelete, ErrorCode.CAMPAIGN_NOT_EDITABLE);                 // BR-CP-8

        Campaign draft = campaignIn(CampaignStatus.DRAFT);
        draft.softDelete();
        assertThat(draft.getDeletedAt()).isNotNull();
    }
}

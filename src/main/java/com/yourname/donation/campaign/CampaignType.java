package com.yourname.donation.campaign;

public enum CampaignType {
    FUNDRAISING,
    VOLUNTEER,
    HYBRID;

    public boolean acceptsDonations() {
        return this == FUNDRAISING || this == HYBRID;
    }

    public boolean acceptsVolunteers() {
        return this == VOLUNTEER || this == HYBRID;
    }
}

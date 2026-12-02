package com.cityscape.geoszabaduloszobabackend.model.enums;

public enum NotificationType {
    ADVENTURE_LIKED,
    ADVENTURE_RATED,
    LIST_CREATED,
    ADVENTURE_PUBLISHED,
    USER_FOLLOWED,
    REPORT_CONFIRMED,
    REPORT_DISMISSED,
    REPORT_OBSOLETE;

    public boolean isReportOutcome() {
        return switch (this) {
            case REPORT_CONFIRMED, REPORT_DISMISSED, REPORT_OBSOLETE -> true;
            default -> false;
        };
    }
}

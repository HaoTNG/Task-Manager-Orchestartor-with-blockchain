package com.taskorchestrator.report;

import com.taskorchestrator.audit.AuditDtos.AuditEventResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ReportDtos {

    private ReportDtos() {
    }

    public record DashboardResponse(
            UUID projectId,
            long totalTasks,
            long openTasks,
            long overdueTasks,
            Map<String, Long> tasksByStatus,
            List<DashboardTask> todayTasks,
            List<AuditEventResponse> recentActivity) {
    }

    public record DashboardTask(UUID id, String title, String status, String priority, Instant deadline) {
    }

    public record ContributionReport(BigDecimal totalAwardedStoryPoints, List<MemberContribution> members) {
    }

    public record MemberContribution(
            UUID userId,
            String username,
            String fullname,
            String projectRole,
            BigDecimal awardedStoryPoints,
            long completedTasks) {
    }
}

package com.taskorchestrator.report;

import com.taskorchestrator.report.ReportDtos.ContributionReport;
import com.taskorchestrator.report.ReportDtos.DashboardResponse;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/projects/{projectId}")
public class ReportController {

    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @GetMapping("/dashboard")
    public DashboardResponse dashboard(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId) {
        return reports.dashboard(UUID.fromString(jwt.getSubject()), projectId);
    }

    @GetMapping("/contributions")
    public ContributionReport contributions(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId) {
        return reports.contributions(UUID.fromString(jwt.getSubject()), projectId);
    }
}

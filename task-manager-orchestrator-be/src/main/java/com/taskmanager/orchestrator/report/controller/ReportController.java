package com.taskmanager.orchestrator.report.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.taskmanager.orchestrator.report.service.ReportService;

@RestController
@RequestMapping("/api/v1/projects/{projectId}")
public class ReportController {
    private final ReportService reports;
    public ReportController(ReportService reports) { this.reports=reports; }
    private static UUID actor(JwtAuthenticationToken p) { return UUID.fromString(p.getToken().getSubject()); }
    @GetMapping("/dashboard") public Map<String,Object> dashboard(JwtAuthenticationToken p,@PathVariable UUID projectId) { return reports.dashboard(actor(p),projectId); }
    @GetMapping("/contributions") public List<Map<String,Object>> contributions(JwtAuthenticationToken p,@PathVariable UUID projectId) { return reports.contributions(actor(p),projectId); }
}

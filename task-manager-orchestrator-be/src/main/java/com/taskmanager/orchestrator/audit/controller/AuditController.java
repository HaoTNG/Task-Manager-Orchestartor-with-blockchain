package com.taskmanager.orchestrator.audit.controller;

import java.util.UUID;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.taskmanager.orchestrator.audit.repository.specification.AuditSpecification;
import com.taskmanager.orchestrator.audit.service.AuditService;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/audit-events")
public class AuditController {
	private final AuditService audit;
	public AuditController(AuditService audit) { this.audit=audit; }
	@GetMapping public Object list(JwtAuthenticationToken principal,@PathVariable UUID projectId,
			@RequestParam(required=false) UUID actorId,@RequestParam(required=false) String eventType,
			@RequestParam(required=false) java.time.Instant from,@RequestParam(required=false) java.time.Instant to,
			@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
		return audit.list(UUID.fromString(principal.getToken().getSubject()),projectId,new AuditSpecification(actorId,eventType,from,to),page,size);
	}
}

package com.taskmanager.orchestrator.audit.service.impl;

import java.util.UUID;
import org.springframework.stereotype.Service;
import com.taskmanager.orchestrator.audit.dto.response.AuditResponse;
import com.taskmanager.orchestrator.audit.repository.AuditRepository;
import com.taskmanager.orchestrator.audit.repository.specification.AuditSpecification;
import com.taskmanager.orchestrator.audit.service.AuditService;
import com.taskmanager.orchestrator.common.dto.PageResponse;
import com.taskmanager.orchestrator.project.service.ProjectService;

@Service
public class AuditServiceImpl implements AuditService {
	private final AuditRepository events;
	private final ProjectService projects;
	public AuditServiceImpl(AuditRepository events,ProjectService projects) { this.events=events;this.projects=projects; }
	@Override public PageResponse<AuditResponse> list(UUID actor,UUID project,AuditSpecification filter,int page,int size) {
		projects.requireMember(actor,project);
		if(page<0||size<1||size>100) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"Invalid pagination");
		if(filter.from()!=null&&filter.to()!=null&&filter.from().isAfter(filter.to())) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"from must not be after to");
		return events.find(project,filter,page,size);
	}
}

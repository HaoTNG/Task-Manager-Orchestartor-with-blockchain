package com.taskmanager.orchestrator.audit.service;

import java.util.UUID;
import com.taskmanager.orchestrator.audit.repository.specification.AuditSpecification;
import com.taskmanager.orchestrator.audit.dto.response.AuditResponse;
import com.taskmanager.orchestrator.common.dto.PageResponse;

public interface AuditService {
	PageResponse<AuditResponse> list(UUID actor,UUID project,AuditSpecification filter,int page,int size);
}

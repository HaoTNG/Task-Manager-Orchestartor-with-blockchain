package com.taskmanager.orchestrator.audit.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.taskmanager.orchestrator.audit.dto.response.AuditResponse;
import com.taskmanager.orchestrator.audit.repository.specification.AuditSpecification;
import com.taskmanager.orchestrator.common.dto.PageResponse;

@Repository
public class AuditRepository {
	private final JdbcTemplate jdbc;
	private final ObjectMapper mapper;
	public AuditRepository(JdbcTemplate jdbc,ObjectMapper mapper) { this.jdbc=jdbc; this.mapper=mapper; }
	public PageResponse<AuditResponse> find(UUID projectId,AuditSpecification filter,int page,int size) {
		StringBuilder where=new StringBuilder(" from audit_events e join users u on u.id=e.actor_id where e.project_id=?");
		List<Object> args=new ArrayList<>(); args.add(projectId);
		if(filter.actorId()!=null){where.append(" and e.actor_id=?");args.add(filter.actorId());}
		if(filter.eventType()!=null&&!filter.eventType().isBlank()){where.append(" and e.event_type=?");args.add(filter.eventType());}
		if(filter.from()!=null){where.append(" and e.occurred_at>=?");args.add(java.sql.Timestamp.from(filter.from()));}
		if(filter.to()!=null){where.append(" and e.occurred_at<=?");args.add(java.sql.Timestamp.from(filter.to()));}
		Long total=jdbc.queryForObject("select count(*)"+where,Long.class,args.toArray());
		args.add(size); args.add(page*size);
		List<AuditResponse> events=jdbc.query("select e.id,e.project_id,e.task_id,e.actor_id,u.username,e.event_type,e.description,e.metadata,e.occurred_at"+where+" order by e.occurred_at desc limit ? offset ?",(rs,n)->map(rs),args.toArray());
		return new PageResponse<>(events,page,size,total==null?0:total);
	}
	private AuditResponse map(ResultSet rs)throws SQLException {
		Map<String,Object> metadata;
		try { metadata=mapper.readValue(rs.getString("metadata"),new com.fasterxml.jackson.core.type.TypeReference<>(){}); }
		catch(Exception ignored) { metadata=Map.of(); }
		return new AuditResponse(rs.getObject("id",UUID.class),rs.getObject("project_id",UUID.class),rs.getObject("task_id",UUID.class),rs.getObject("actor_id",UUID.class),rs.getString("username"),rs.getString("event_type"),rs.getString("description"),metadata,rs.getTimestamp("occurred_at").toInstant());
	}
}

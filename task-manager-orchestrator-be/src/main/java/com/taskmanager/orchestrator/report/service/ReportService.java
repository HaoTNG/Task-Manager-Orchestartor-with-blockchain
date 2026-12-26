package com.taskmanager.orchestrator.report.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskmanager.orchestrator.project.service.ProjectService;

@Service
public class ReportService {
    private final JdbcTemplate jdbc;
    private final ProjectService projects;
    public ReportService(JdbcTemplate jdbc,ProjectService projects) { this.jdbc=jdbc;this.projects=projects; }

    @Transactional(readOnly=true)
    public Map<String,Object> dashboard(UUID actor,UUID projectId) {
        projects.requireMember(actor,projectId);
        Map<String,Object> counts=jdbc.queryForMap("select count(*) filter(where deleted_at is null) as \"totalTasks\",count(*) filter(where status='BACKLOG' and deleted_at is null) backlog,count(*) filter(where status='TODO' and deleted_at is null) todo,count(*) filter(where status='IN_PROGRESS' and deleted_at is null) as \"inProgress\",count(*) filter(where status='IN_REVIEW' and deleted_at is null) as \"inReview\",count(*) filter(where status='DONE' and deleted_at is null) done,count(*) filter(where status<>'DONE' and deleted_at is null) open,count(*) filter(where status<>'DONE' and deleted_at is null and deadline<now()) overdue,count(*) filter(where deleted_at is null and deadline >= date_trunc('day',now() at time zone 'UTC') at time zone 'UTC' and deadline < (date_trunc('day',now() at time zone 'UTC')+interval '1 day') at time zone 'UTC') as \"dueToday\" from tasks where project_id=?",projectId);
        List<Map<String,Object>> dueToday=jdbc.queryForList("select id,project_id as \"projectId\",parent_task_id as \"parentTaskId\",title,description,priority,status,deadline,story_point as \"storyPoint\" from tasks where project_id=? and deleted_at is null and deadline >= date_trunc('day',now() at time zone 'UTC') at time zone 'UTC' and deadline < (date_trunc('day',now() at time zone 'UTC')+interval '1 day') at time zone 'UTC' order by deadline limit 10",projectId);
        counts.put("dueTodayTasks",dueToday);
        List<Map<String,Object>> recent=jdbc.queryForList("select e.id,e.task_id as \"taskId\",e.actor_id as \"actorId\",u.username,e.event_type as \"eventType\",e.description,e.occurred_at as \"occurredAt\" from audit_events e join users u on u.id=e.actor_id where e.project_id=? order by e.occurred_at desc limit 10",projectId);
        counts.put("recentActivity",recent); return counts;
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> contributions(UUID actor,UUID projectId) {
        projects.requireMember(actor,projectId);
        return jdbc.queryForList("select u.id as \"userId\",u.username,u.fullname,coalesce(sum(a.awarded_story_points),0) as \"storyPoints\",count(distinct t.id) as \"completedTasks\" from memberships m join users u on u.id=m.user_id left join tasks t on t.project_id=m.project_id and t.status='DONE' and t.deleted_at is null left join task_submissions s on s.task_id=t.id and s.approval_status='APPROVED' left join submission_contribution_awards a on a.submission_id=s.id and a.user_id=u.id where m.project_id=? and m.membership_status='ACTIVE' group by u.id,u.username,u.fullname order by \"storyPoints\" desc,u.username",projectId);
    }
}

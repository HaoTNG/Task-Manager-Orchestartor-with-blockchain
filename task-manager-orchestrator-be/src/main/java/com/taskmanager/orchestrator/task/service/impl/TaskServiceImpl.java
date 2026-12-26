package com.taskmanager.orchestrator.task.service.impl;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskmanager.orchestrator.common.exception.ApiException;
import com.taskmanager.orchestrator.project.service.ProjectService;
import com.taskmanager.orchestrator.task.dto.request.*;
import com.taskmanager.orchestrator.task.dto.response.TaskResponse;
import com.taskmanager.orchestrator.task.service.TaskService;

@Service
public class TaskServiceImpl implements TaskService {
	private static final Set<Integer> STORY_POINTS = Set.of(1, 2, 3, 5, 8, 13, 21);
	private static final RowMapper<TaskResponse> TASK = (rs, n) -> task(rs);
	private final JdbcTemplate jdbc;
	private final ProjectService projects;

	public TaskServiceImpl(JdbcTemplate jdbc, ProjectService projects) { this.jdbc = jdbc; this.projects = projects; }

	@Override @Transactional
	public TaskResponse create(UUID actor, UUID projectId, TaskRequest request) {
		String role=projects.requireWritableMember(actor,projectId);
		if(request.parentTaskId()==null && !"LEADER".equals(role)) throw ApiException.forbidden("Only a leader may create a root task");
		if(request.parentTaskId()!=null) {
			TaskResponse parent=taskForProject(request.parentTaskId(),projectId);
			if(parent==null) throw ApiException.notFound("Parent task not found in project");
		}
		validatePoints(request.storyPoint());
		String priority=request.priority()==null?"MEDIUM":request.priority();
		TaskResponse result=jdbc.queryForObject("insert into tasks(project_id,parent_task_id,title,description,priority,deadline,story_point,created_by) values (?,?,?,?,?,?,?,?) returning id,project_id,parent_task_id,title,description,priority,status,deadline,story_point,created_by,created_at,updated_at",TASK,projectId,request.parentTaskId(),request.title().trim(),clean(request.description()),priority,timestamp(request.deadline()),request.storyPoint(),actor);
		audit(projectId,result.id(),actor,"TASK_CREATED","Task created");
		if(request.assigneeIds()!=null&&!request.assigneeIds().isEmpty()) assign(actor,result.id(),new TaskAssignmentRequest(request.assigneeIds()));
		return result;
	}

	@Override @Transactional(readOnly=true)
	public List<TaskResponse> list(UUID actor, UUID projectId,String status,String priority,UUID assigneeId,UUID labelId) {
		projects.requireMember(actor,projectId);
		StringBuilder sql=new StringBuilder("select distinct t.id,t.project_id,t.parent_task_id,t.title,t.description,t.priority,t.status,t.deadline,t.story_point,t.created_by,t.created_at,t.updated_at from tasks t left join task_assignments a on a.task_id=t.id and a.assignment_status='ACTIVE' where t.project_id=? and t.deleted_at is null");
		List<Object> args=new ArrayList<>(); args.add(projectId);
		if(status!=null){sql.append(" and t.status=?");args.add(status);}
		if(priority!=null){sql.append(" and t.priority=?");args.add(priority);}
		if(assigneeId!=null){sql.append(" and a.assigned_to=?");args.add(assigneeId);}
		if(labelId!=null){sql.append(" and exists(select 1 from task_labels tl where tl.task_id=t.id and tl.label_id=?)");args.add(labelId);}
		sql.append(" order by t.created_at desc");
		return jdbc.query(sql.toString(),TASK,args.toArray());
	}

	@Override @Transactional(readOnly=true)
	public Map<String,Object> get(UUID actor,UUID taskId) {
		TaskResponse task=task(taskId); projects.requireMember(actor,task.projectId());
		Map<String,Object> detail=new LinkedHashMap<>(); detail.put("task",task);
		detail.put("subTasks",jdbc.query("select id,project_id,parent_task_id,title,description,priority,status,deadline,story_point,created_by,created_at,updated_at from tasks where parent_task_id=? and deleted_at is null order by created_at",TASK,taskId));
		detail.put("assignments",jdbc.queryForList("select a.id,a.assigned_to as \"assignedTo\",u.username,u.fullname,a.acceptance_status as \"acceptanceStatus\",a.assignment_status as \"assignmentStatus\",a.assigned_at as \"assignedAt\",a.accepted_at as \"acceptedAt\" from task_assignments a join users u on u.id=a.assigned_to where a.task_id=? order by a.assigned_at",taskId));
		detail.put("labels",jdbc.queryForList("select l.id,l.name,l.color from labels l join task_labels tl on tl.label_id=l.id where tl.task_id=? order by l.name",taskId));
		detail.put("comments",jdbc.queryForList("select c.id,c.user_id as \"userId\",u.username,c.content,c.created_at as \"createdAt\" from task_comments c join users u on u.id=c.user_id where c.task_id=? order by c.created_at",taskId));
		detail.put("submissions",jdbc.queryForList("select id,submitted_by as \"submittedBy\",result_description as \"resultDescription\",approval_status as \"approvalStatus\",review_comment as \"reviewComment\",submitted_at as \"submittedAt\",reviewed_at as \"reviewedAt\" from task_submissions where task_id=? order by submitted_at desc",taskId));
		detail.put("attachments",jdbc.queryForList("select id,file_name as \"fileName\",content_type as \"contentType\",file_size as \"fileSize\",uploaded_by as \"uploadedBy\",uploaded_at as \"uploadedAt\" from attachments where task_id=?",taskId));
		return detail;
	}

	@Override @Transactional
	public TaskResponse update(UUID actor,UUID taskId,TaskRequest request) {
		TaskResponse old=task(taskId); projects.requireLeader(actor,old.projectId()); validatePoints(request.storyPoint());
		String priority=request.priority()==null?old.priority():request.priority();
		jdbc.update("update tasks set title=?,description=?,priority=?,deadline=?,story_point=?,updated_at=now(),version=version+1 where id=? and deleted_at is null",request.title().trim(),clean(request.description()),priority,timestamp(request.deadline()),request.storyPoint(),taskId);
		audit(old.projectId(),taskId,actor,"TASK_UPDATED","Task updated"); return task(taskId);
	}

	@Override @Transactional
	public void delete(UUID actor,UUID taskId) { TaskResponse t=task(taskId); projects.requireLeader(actor,t.projectId()); jdbc.update("update tasks set deleted_at=now(),updated_at=now(),version=version+1 where id=? and deleted_at is null",taskId); audit(t.projectId(),taskId,actor,"TASK_DELETED","Task soft-deleted"); }

	@Override @Transactional
	public void assign(UUID actor,UUID taskId,TaskAssignmentRequest request) {
		TaskResponse task=task(taskId); projects.requireLeader(actor,task.projectId());
		for(UUID userId:request.assigneeIds()) {
			if(!projects.isMember(userId,task.projectId())) throw ApiException.conflict("Every assignee must be an active project member");
			int added=jdbc.update("insert into task_assignments(task_id,assigned_by,assigned_to) values (?,?,?) on conflict do nothing",taskId,actor,userId);
			if(added>0) jdbc.update("insert into notifications(user_id,project_id,task_id,type,title,content,deduplication_key) values (?,?,?,'TASK_ASSIGNED','Task assigned',?,?) on conflict do nothing",userId,task.projectId(),taskId,task.title(),"assignment:"+taskId+":"+userId);
		}
		audit(task.projectId(),taskId,actor,"TASK_ASSIGNED","Task assignment updated");
	}

	@Override @Transactional
	public TaskResponse claim(UUID actor,UUID taskId) {
		TaskResponse before=task(taskId); projects.requireWritableMember(actor,before.projectId());
		TaskResponse claimed=jdbc.query("update tasks set status='TODO',updated_at=now(),version=version+1 where id=? and status='BACKLOG' and deleted_at is null returning id,project_id,parent_task_id,title,description,priority,status,deadline,story_point,created_by,created_at,updated_at",TASK,taskId).stream().findFirst().orElseThrow(()->ApiException.conflict("Task is no longer available to claim"));
		jdbc.update("insert into task_assignments(task_id,assigned_by,assigned_to,acceptance_status,accepted_at) values (?,null,?,'ACCEPTED',now())",taskId,actor);
		audit(claimed.projectId(),taskId,actor,"TASK_CLAIMED","Backlog task claimed"); return claimed;
	}

	@Override @Transactional
	public void accept(UUID actor,UUID taskId) {
		TaskResponse task=task(taskId); projects.requireWritableMember(actor,task.projectId());
		if(jdbc.update("update task_assignments set acceptance_status='ACCEPTED',accepted_at=now() where task_id=? and assigned_to=? and assignment_status='ACTIVE' and acceptance_status='PENDING'",taskId,actor)==0) throw ApiException.conflict("No pending assignment to accept");
		audit(task.projectId(),taskId,actor,"TASK_ACCEPTED","Assignment accepted");
	}

	@Override @Transactional
	public TaskResponse updateStatus(UUID actor,UUID taskId,TaskStatusRequest request) {
		TaskResponse task=task(taskId); String role=projects.requireWritableMember(actor,task.projectId()); String next=request.status();
		if("DONE".equals(next)) throw ApiException.conflict("Only an approved submission can complete a task");
		if(!nextAllowed(task.status(),next)) throw ApiException.conflict("Invalid task workflow transition");
		if(!"LEADER".equals(role)&&!acceptedAssignee(actor,taskId)) throw ApiException.forbidden("An accepted active assignment is required");
		if(!"LEADER".equals(role)&&!Set.of("IN_PROGRESS","IN_REVIEW").contains(next)) throw ApiException.forbidden("Members cannot set this task status");
		jdbc.update("update tasks set status=?,updated_at=now(),version=version+1 where id=?",next,taskId);
		audit(task.projectId(),taskId,actor,"TASK_STATUS_CHANGED","Task status changed to "+next); return task(taskId);
	}

	@Override @Transactional
	public Map<String,Object> comment(UUID actor,UUID taskId,TaskCommentRequest request) {
		TaskResponse t=task(taskId); projects.requireWritableMember(actor,t.projectId());
		Map<String,Object> result=jdbc.queryForMap("insert into task_comments(task_id,user_id,content) values (?,?,?) returning id,task_id as \"taskId\",user_id as \"userId\",content,created_at as \"createdAt\"",taskId,actor,request.content().trim());
		audit(t.projectId(),taskId,actor,"COMMENT_CREATED","Task comment added"); return result;
	}

	@Override @Transactional
	public Map<String,Object> submit(UUID actor,UUID taskId,SubmissionRequest request) {
		TaskResponse t=task(taskId); projects.requireWritableMember(actor,t.projectId());
		if(!"IN_REVIEW".equals(t.status())||!acceptedAssignee(actor,taskId)) throw ApiException.forbidden("Accepted assignee and IN_REVIEW status are required to submit");
		Map<String,Object> result=jdbc.queryForMap("insert into task_submissions(task_id,submitted_by,result_description) values (?,?,?) returning id,task_id as \"taskId\",submitted_by as \"submittedBy\",result_description as \"resultDescription\",approval_status as \"approvalStatus\",submitted_at as \"submittedAt\"",taskId,actor,clean(request.resultDescription()));
		audit(t.projectId(),taskId,actor,"SUBMISSION_CREATED","Task submission created");
		for(UUID leader:jdbc.query("select user_id from memberships where project_id=? and project_role='LEADER' and membership_status='ACTIVE'",(rs,n)->rs.getObject(1,UUID.class),t.projectId())) notify(leader,t,"SUBMISSION_PENDING","Submission awaiting review");
		return result;
	}

	@Override @Transactional
	public Map<String,Object> review(UUID actor,UUID submissionId,ReviewSubmissionRequest request) {
		SubmissionReview submission=jdbc.query("select s.id,s.task_id,s.approval_status,t.project_id,t.story_point,t.title from task_submissions s join tasks t on t.id=s.task_id where s.id=? for update of s,t",(rs,n)->new SubmissionReview(rs.getObject("id",UUID.class),rs.getObject("task_id",UUID.class),rs.getString("approval_status"),rs.getObject("project_id",UUID.class),(Integer)rs.getObject("story_point"),rs.getString("title")),submissionId).stream().findFirst().orElseThrow(()->ApiException.notFound("Submission not found"));
		UUID taskId=submission.taskId(), projectId=submission.projectId(); projects.requireLeader(actor,projectId);
		if(!"PENDING".equals(submission.status())) throw ApiException.conflict("Submission has already been reviewed");
		if(!request.approved()&&(request.comment()==null||request.comment().isBlank())) throw new ApiException(HttpStatus.BAD_REQUEST,"Rejection requires a reason");
		String status=request.approved()?"APPROVED":"REJECTED";
		jdbc.update("update task_submissions set approval_status=?,reviewed_by=?,review_comment=?,reviewed_at=now() where id=?",status,actor,clean(request.comment()),submissionId);
		if(request.approved()) {
			jdbc.update("update tasks set status='DONE',completed_at=now(),updated_at=now(),version=version+1 where id=?",taskId);
			List<UUID> accepted=jdbc.query("select assigned_to from task_assignments where task_id=? and assignment_status='ACTIVE' and acceptance_status='ACCEPTED' order by assigned_to",(rs,n)->rs.getObject(1,UUID.class),taskId);
			if(!accepted.isEmpty()&&submission.points()!=null) {
				java.math.BigDecimal total=java.math.BigDecimal.valueOf(submission.points()).setScale(2);
				java.math.BigDecimal[] split=total.multiply(java.math.BigDecimal.valueOf(100)).divideAndRemainder(java.math.BigDecimal.valueOf(accepted.size()));
				for(int i=0;i<accepted.size();i++) {
					java.math.BigDecimal cents=split[0].add(i<split[1].intValueExact()?java.math.BigDecimal.ONE:java.math.BigDecimal.ZERO);
					jdbc.update("insert into submission_contribution_awards(submission_id,user_id,awarded_story_points) values (?,?,?) on conflict do nothing",submissionId,accepted.get(i),cents.movePointLeft(2));
				}
			}
		} else jdbc.update("update tasks set status='IN_PROGRESS',completed_at=null,updated_at=now(),version=version+1 where id=?",taskId);
		audit(projectId,taskId,actor,"SUBMISSION_"+status,"Submission reviewed");
		UUID submitter=jdbc.queryForObject("select submitted_by from task_submissions where id=?",UUID.class,submissionId);
		notify(submitter,task(taskId),"SUBMISSION_"+status,"Submission "+status.toLowerCase());
		return jdbc.queryForMap("select id,task_id as \"taskId\",submitted_by as \"submittedBy\",result_description as \"resultDescription\",approval_status as \"approvalStatus\",reviewed_by as \"reviewedBy\",review_comment as \"reviewComment\",submitted_at as \"submittedAt\",reviewed_at as \"reviewedAt\" from task_submissions where id=?",submissionId);
	}

	@Override @Transactional public Map<String,Object> createLabel(UUID actor,UUID projectId,String name,String color) {
		projects.requireWritableMember(actor,projectId);
		try { Map<String,Object> label=jdbc.queryForMap("insert into labels(project_id,name,color) values (?,?,?) returning id,project_id as \"projectId\",name,color",projectId,name.trim(),clean(color)); audit(projectId,null,actor,"LABEL_CREATED","Project label created"); return label; }
		catch(org.springframework.dao.DataIntegrityViolationException e) { throw ApiException.conflict("Label already exists"); }
	}
	@Override @Transactional(readOnly=true) public List<Map<String,Object>> labels(UUID actor,UUID projectId) { projects.requireMember(actor,projectId); return jdbc.queryForList("select id,project_id as \"projectId\",name,color from labels where project_id=? order by name",projectId); }
	@Override @Transactional public void addLabel(UUID actor,UUID taskId,UUID labelId) { TaskResponse t=task(taskId); projects.requireWritableMember(actor,t.projectId()); if(!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from labels where id=? and project_id=?)",Boolean.class,labelId,t.projectId()))) throw ApiException.notFound("Project label not found"); jdbc.update("insert into task_labels(task_id,label_id) values (?,?) on conflict do nothing",taskId,labelId); audit(t.projectId(),taskId,actor,"LABEL_ATTACHED","Label attached to task"); }
	@Override @Transactional public void removeLabel(UUID actor,UUID taskId,UUID labelId) { TaskResponse t=task(taskId); projects.requireWritableMember(actor,t.projectId()); jdbc.update("delete from task_labels where task_id=? and label_id=?",taskId,labelId); audit(t.projectId(),taskId,actor,"LABEL_REMOVED","Label removed from task"); }

	private boolean acceptedAssignee(UUID user,UUID task) { return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from task_assignments where task_id=? and assigned_to=? and assignment_status='ACTIVE' and acceptance_status='ACCEPTED')",Boolean.class,task,user)); }
	private TaskResponse task(UUID id) { return jdbc.query("select id,project_id,parent_task_id,title,description,priority,status,deadline,story_point,created_by,created_at,updated_at from tasks where id=? and deleted_at is null",TASK,id).stream().findFirst().orElseThrow(()->ApiException.notFound("Task not found")); }
	private TaskResponse taskForProject(UUID id,UUID project) { return jdbc.query("select id,project_id,parent_task_id,title,description,priority,status,deadline,story_point,created_by,created_at,updated_at from tasks where id=? and project_id=? and deleted_at is null",TASK,id,project).stream().findFirst().orElse(null); }
	private static TaskResponse task(ResultSet r) throws SQLException { return new TaskResponse(r.getObject("id",UUID.class),r.getObject("project_id",UUID.class),r.getObject("parent_task_id",UUID.class),r.getString("title"),r.getString("description"),r.getString("priority"),r.getString("status"),r.getTimestamp("deadline")==null?null:r.getTimestamp("deadline").toInstant(),(Integer)r.getObject("story_point"),r.getObject("created_by",UUID.class),r.getTimestamp("created_at").toInstant(),r.getTimestamp("updated_at").toInstant()); }
	private static boolean nextAllowed(String old,String next) { return switch(old) { case "BACKLOG" -> "TODO".equals(next); case "TODO" -> "IN_PROGRESS".equals(next); case "IN_PROGRESS" -> "IN_REVIEW".equals(next); default -> false; }; }
	private static void validatePoints(Integer points) { if(points!=null&&!STORY_POINTS.contains(points)) throw new ApiException(HttpStatus.BAD_REQUEST,"Story point must be one of 1,2,3,5,8,13,21"); }
	private void audit(UUID project,UUID task,UUID actor,String type,String description) { jdbc.update("insert into audit_events(project_id,task_id,actor_id,event_type,description) values (?,?,?,?,?)",project,task,actor,type,description); }
	private void notify(UUID user,TaskResponse task,String type,String title) { jdbc.update("insert into notifications(user_id,project_id,task_id,type,title,content) values (?,?,?,?,?,?)",user,task.projectId(),task.id(),type,title,task.title()); }
	private static String clean(String value) { return value==null||value.isBlank()?null:value.trim(); }
	private static java.sql.Timestamp timestamp(java.time.Instant value) { return value==null?null:java.sql.Timestamp.from(value); }
	private record SubmissionReview(UUID id,UUID taskId,String status,UUID projectId,Integer points,String title) { }
}

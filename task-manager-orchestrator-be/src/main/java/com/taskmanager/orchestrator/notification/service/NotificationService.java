package com.taskmanager.orchestrator.notification.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskmanager.orchestrator.common.dto.PageResponse;
import com.taskmanager.orchestrator.common.exception.ApiException;

@Service
public class NotificationService {
    private final JdbcTemplate jdbc;
    private final long scanInterval;
    public NotificationService(JdbcTemplate jdbc,@Value("${app.notifications.reminder-scan-interval-ms:60000}") long scanInterval) { this.jdbc=jdbc;this.scanInterval=scanInterval; }

    @Transactional(readOnly=true)
    public PageResponse<Map<String,Object>> list(UUID user,int page,int size,boolean unreadOnly) {
        validatePage(page,size);
        String filter=unreadOnly?" and is_read=false":"";
        long total=jdbc.queryForObject("select count(*) from notifications where user_id=?"+filter,Long.class,user);
        List<Map<String,Object>> rows=jdbc.queryForList("select id,user_id as \"userId\",project_id as \"projectId\",task_id as \"taskId\",type,title,content,is_read as \"isRead\",created_at as \"createdAt\",read_at as \"readAt\" from notifications where user_id=?"+filter+" order by created_at desc limit ? offset ?",user,size,page*size);
        return new PageResponse<>(rows,page,size,total);
    }
    @Transactional public void markRead(UUID user,UUID notification) {
        if(jdbc.update("update notifications set is_read=true,read_at=coalesce(read_at,now()) where id=? and user_id=?",notification,user)==0
                && !Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from notifications where id=? and user_id=?)",Boolean.class,notification,user))) throw ApiException.notFound("Notification not found");
    }
    @Transactional public int markAllRead(UUID user) { return jdbc.update("update notifications set is_read=true,read_at=now() where user_id=? and is_read=false",user); }

    @Scheduled(fixedDelayString="${app.notifications.reminder-scan-interval-ms:60000}")
    @Transactional
    public void processDeadlineReminders() {
        List<Reminder> due=jdbc.query("select t.id task_id,t.project_id,t.title,t.deadline,a.assigned_to user_id from tasks t join task_assignments a on a.task_id=t.id and a.assignment_status='ACTIVE' and a.acceptance_status='ACCEPTED' where t.deleted_at is null and t.status not in ('DONE') and t.deadline between now()+interval '24 hours' and now()+interval '24 hours'+(? * interval '1 millisecond')",(rs,n)->new Reminder(rs.getObject("task_id",UUID.class),rs.getObject("project_id",UUID.class),rs.getString("title"),rs.getTimestamp("deadline").toInstant(),rs.getObject("user_id",UUID.class)),scanInterval);
        for(Reminder r:due) {
            int inserted=jdbc.update("insert into task_deadline_reminders(task_id,user_id,deadline_at,reminder_at,sent_at) values (?,?,?,now(),now()) on conflict(task_id,user_id,deadline_at) do nothing",r.task(),r.user(),java.sql.Timestamp.from(r.deadline()));
            if(inserted>0) jdbc.update("insert into notifications(user_id,project_id,task_id,type,title,content,deduplication_key) values (?,?,?,'DEADLINE_REMINDER','Task deadline approaching',?,?) on conflict(deduplication_key) do nothing",r.user(),r.project(),r.task(),r.title(),"deadline:"+r.task()+":"+r.user()+":"+r.deadline());
        }
    }
    private static void validatePage(int page,int size) { if(page<0||size<1||size>100) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"Invalid pagination"); }
    private record Reminder(UUID task,UUID project,String title,java.time.Instant deadline,UUID user) { }
}

package com.taskmanager.orchestrator.storage;

import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.taskmanager.orchestrator.common.exception.ApiException;
import com.taskmanager.orchestrator.project.service.ProjectService;

@Service
public class AttachmentService {
    private final JdbcTemplate jdbc;
    private final ProjectService projects;
    private final StorageService storage;
    public AttachmentService(JdbcTemplate jdbc,ProjectService projects,StorageService storage) { this.jdbc=jdbc;this.projects=projects;this.storage=storage; }

    @Transactional
    public Map<String,Object> uploadTask(UUID actor,UUID taskId,MultipartFile file) {
        UUID project=jdbc.query("select project_id from tasks where id=? and deleted_at is null",(rs,n)->rs.getObject(1,UUID.class),taskId).stream().findFirst().orElseThrow(()->ApiException.notFound("Task not found"));
        projects.requireWritableMember(actor,project); String key=store(file);
        try {
            String name=safeName(file.getOriginalFilename()); String type=contentType(file);
            Map<String,Object> result=jdbc.queryForMap("insert into attachments(task_id,file_name,content_type,file_size,storage_key,uploaded_by) values (?,?,?,?,?,?) returning id,task_id as \"taskId\",file_name as \"fileName\",content_type as \"contentType\",file_size as \"fileSize\",uploaded_by as \"uploadedBy\",uploaded_at as \"uploadedAt\"",taskId,name,type,file.getSize(),key,actor);
            jdbc.update("insert into audit_events(project_id,task_id,actor_id,event_type,description) values (?, ?, ?, 'ATTACHMENT_UPLOADED','Task attachment uploaded')",project,taskId,actor);
            return result;
        } catch(RuntimeException ex) { deleteQuietly(key); throw ex; }
    }

    @Transactional
    public Map<String,Object> uploadSubmission(UUID actor,UUID submissionId,MultipartFile file) {
        Map<String,Object> submission=jdbc.query("select s.task_id,s.submitted_by,t.project_id from task_submissions s join tasks t on t.id=s.task_id where s.id=?",(rs,n)->Map.<String,Object>of("task",rs.getObject("task_id"),"owner",rs.getObject("submitted_by"),"project",rs.getObject("project_id")),submissionId).stream().findFirst().orElseThrow(()->ApiException.notFound("Submission not found"));
        if(!actor.equals(submission.get("owner"))) throw ApiException.forbidden("Only the submission author can attach files");
        UUID project=(UUID)submission.get("project"); projects.requireWritableMember(actor,project); String key=store(file);
        try {
            Map<String,Object> result=jdbc.queryForMap("insert into attachments(submission_id,file_name,content_type,file_size,storage_key,uploaded_by) values (?,?,?,?,?,?) returning id,submission_id as \"submissionId\",file_name as \"fileName\",content_type as \"contentType\",file_size as \"fileSize\",uploaded_by as \"uploadedBy\",uploaded_at as \"uploadedAt\"",submissionId,safeName(file.getOriginalFilename()),contentType(file),file.getSize(),key,actor);
            jdbc.update("insert into audit_events(project_id,task_id,actor_id,event_type,description) values (?,?,?,'SUBMISSION_ATTACHMENT_UPLOADED','Submission attachment uploaded')",project,submission.get("task"),actor);
            return result;
        } catch(RuntimeException ex) { deleteQuietly(key); throw ex; }
    }

    @Transactional(readOnly=true)
    public Download download(UUID actor,UUID id) {
        var metadata=jdbc.query("select a.storage_key,a.file_name,a.content_type,a.task_id,s.task_id submission_task from attachments a left join task_submissions s on s.id=a.submission_id where a.id=?",(rs,n)->new Object[]{rs.getString("storage_key"),rs.getString("file_name"),rs.getString("content_type"),rs.getObject("task_id",UUID.class),rs.getObject("submission_task",UUID.class)},id).stream().findFirst().orElseThrow(()->ApiException.notFound("Attachment not found"));
        UUID task=(UUID)(metadata[3]!=null?metadata[3]:metadata[4]);
        UUID project=jdbc.queryForObject("select project_id from tasks where id=?",UUID.class,task); projects.requireMember(actor,project);
        return new Download(storage.resolve((String)metadata[0]),(String)metadata[1],(String)metadata[2]);
    }

    private String store(MultipartFile file) {
        if(file==null||file.isEmpty()||file.getSize()>25L*1024*1024) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"File must be between 1 byte and 25 MiB");
        try { return storage.store(file); } catch(java.io.IOException e) { throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"Could not store attachment",e); }
    }
    private void deleteQuietly(String key) { try { storage.delete(key); } catch(java.io.IOException ignored) { } }
    private static String safeName(String name) { if(name==null||name.isBlank()) return "attachment"; String safe=Path.of(name.replace('\\','/')).getFileName().toString().replaceAll("[\\p{Cntrl}]", "_"); return safe.length()>255?safe.substring(safe.length()-255):safe; }
    private static String contentType(MultipartFile file) { return file.getContentType()==null?"application/octet-stream":file.getContentType(); }
    public record Download(Path path,String fileName,String contentType) { }
}

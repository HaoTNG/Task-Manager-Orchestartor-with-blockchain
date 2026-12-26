package com.taskmanager.orchestrator.project.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.taskmanager.orchestrator.project.dto.response.ProjectResponse;

@Repository
public class ProjectRepository {
    private static final RowMapper<ProjectResponse> MAPPER = (rs, row) -> map(rs);
    private final JdbcTemplate jdbc;
    public ProjectRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public ProjectResponse create(UUID actor, String name, String description) {
        return jdbc.queryForObject("insert into projects(project_name,description,created_by) values (?,?,?) returning id,project_name,description,status,created_by,created_at,archived_at",
                MAPPER, name, description, actor);
    }
    public Optional<ProjectResponse> find(UUID id) {
        return jdbc.query("select id,project_name,description,status,created_by,created_at,archived_at from projects where id=?", MAPPER, id).stream().findFirst();
    }
    public List<ProjectResponse> listFor(UUID userId) {
        return jdbc.query("select p.id,p.project_name,p.description,p.status,p.created_by,p.created_at,p.archived_at from projects p join memberships m on m.project_id=p.id where m.user_id=? and m.membership_status='ACTIVE' order by p.created_at desc", MAPPER, userId);
    }
    public void update(UUID id, String name, String description) {
        jdbc.update("update projects set project_name=?,description=?,updated_at=now() where id=? and status='ACTIVE'", name, description, id);
    }
    public void archive(UUID id) { jdbc.update("update projects set status='ARCHIVED',archived_at=now(),updated_at=now() where id=? and status='ACTIVE'", id); }
    public boolean existsActiveMember(UUID userId, UUID projectId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from memberships where user_id=? and project_id=? and membership_status='ACTIVE')", Boolean.class, userId, projectId));
    }
    public Optional<String> role(UUID userId, UUID projectId) {
        return jdbc.query("select project_role from memberships where user_id=? and project_id=? and membership_status='ACTIVE'", (rs, n) -> rs.getString(1), userId, projectId).stream().findFirst();
    }
    private static ProjectResponse map(ResultSet rs) throws SQLException {
        return new ProjectResponse(rs.getObject("id", UUID.class), rs.getString("project_name"), rs.getString("description"), rs.getString("status"),
                rs.getObject("created_by", UUID.class), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("archived_at") == null ? null : rs.getTimestamp("archived_at").toInstant());
    }
}

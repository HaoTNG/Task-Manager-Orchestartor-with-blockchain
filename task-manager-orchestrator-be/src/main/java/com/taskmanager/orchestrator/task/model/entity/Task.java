package com.taskmanager.orchestrator.task.model.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "tasks")
public class Task {
	@Id private UUID id;
	@Column(name = "project_id", nullable = false) private UUID projectId;
	@Column(name = "parent_task_id") private UUID parentTaskId;
	@Column(nullable = false, length = 200) private String title;
	private String description;
	@Column(nullable = false) private String priority;
	@Column(nullable = false) private String status;
	private Instant deadline;
	@Column(name = "story_point") private Integer storyPoint;
	@Column(name = "created_by", nullable = false) private UUID createdBy;
	@Column(name = "created_at", nullable = false) private Instant createdAt;
	@Column(name = "updated_at", nullable = false) private Instant updatedAt;
	@Column(name = "completed_at") private Instant completedAt;
	@Column(name = "deleted_at") private Instant deletedAt;
	@Version private long version;
	protected Task() { }
	public UUID getId() { return id; }
	public String getTitle() { return title; }
	public String getStatus() { return status; }
}

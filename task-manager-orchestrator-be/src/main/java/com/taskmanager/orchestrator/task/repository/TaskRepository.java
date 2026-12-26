package com.taskmanager.orchestrator.task.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import com.taskmanager.orchestrator.task.model.entity.Task;

public interface TaskRepository extends JpaRepository<Task, UUID> {
	List<Task> findByProjectIdAndDeletedAtIsNullOrderByCreatedAtDesc(UUID projectId);
	List<Task> findByParentTaskIdAndDeletedAtIsNullOrderByCreatedAtAsc(UUID parentTaskId);
}

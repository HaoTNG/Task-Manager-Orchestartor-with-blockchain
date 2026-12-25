-- Initial PostgreSQL schema for the approved off-chain MVP.
-- Blockchain, Web3, IPFS, snapshots, and calendar entities are intentionally excluded.

CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    username VARCHAR(50) NOT NULL,
    email VARCHAR(254) NOT NULL,
    fullname VARCHAR(150) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    phone_number VARCHAR(32),
    address TEXT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    deactivated_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT users_deactivation_consistency CHECK (
        (is_active AND deactivated_at IS NULL)
        OR (NOT is_active AND deactivated_at IS NOT NULL)
    )
);

CREATE UNIQUE INDEX users_username_lower_uq ON users (lower(username));
CREATE UNIQUE INDEX users_email_lower_uq ON users (lower(email));

CREATE TABLE projects (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_name VARCHAR(160) NOT NULL,
    description TEXT,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    archived_at TIMESTAMPTZ,
    CONSTRAINT projects_status_check CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    CONSTRAINT projects_archive_consistency CHECK (
        (status = 'ACTIVE' AND archived_at IS NULL)
        OR (status = 'ARCHIVED' AND archived_at IS NOT NULL)
    )
);

CREATE TABLE memberships (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE RESTRICT,
    project_role VARCHAR(16) NOT NULL,
    membership_status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    joined_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, project_id),
    CONSTRAINT memberships_role_check CHECK (project_role IN ('LEADER', 'MEMBER')),
    CONSTRAINT memberships_status_check CHECK (
        membership_status IN ('INVITED', 'ACTIVE', 'DECLINED', 'REMOVED')
    ),
    CONSTRAINT memberships_joined_at_check CHECK (
        (membership_status = 'ACTIVE' AND joined_at IS NOT NULL)
        OR (membership_status <> 'ACTIVE')
    )
);

CREATE INDEX memberships_project_status_idx ON memberships (project_id, membership_status, project_role);
CREATE INDEX memberships_user_status_idx ON memberships (user_id, membership_status);

CREATE TABLE project_invitations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE RESTRICT,
    invited_email VARCHAR(254) NOT NULL,
    invited_role VARCHAR(16) NOT NULL DEFAULT 'MEMBER',
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    invited_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    accepted_by UUID REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL,
    responded_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    CONSTRAINT project_invitations_role_check CHECK (invited_role IN ('LEADER', 'MEMBER')),
    CONSTRAINT project_invitations_status_check CHECK (
        status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'REVOKED', 'EXPIRED')
    ),
    CONSTRAINT project_invitations_expiry_check CHECK (expires_at > created_at),
    CONSTRAINT project_invitations_response_check CHECK (
        (status = 'PENDING' AND responded_at IS NULL AND revoked_at IS NULL)
        OR (status = 'ACCEPTED' AND responded_at IS NOT NULL AND accepted_by IS NOT NULL AND revoked_at IS NULL)
        OR (status = 'DECLINED' AND responded_at IS NOT NULL AND revoked_at IS NULL)
        OR (status = 'REVOKED' AND revoked_at IS NOT NULL AND responded_at IS NULL)
        OR (status = 'EXPIRED' AND responded_at IS NULL AND revoked_at IS NULL)
    )
);

CREATE UNIQUE INDEX project_invitations_pending_email_uq
    ON project_invitations (project_id, lower(invited_email))
    WHERE status = 'PENDING';
CREATE INDEX project_invitations_expiry_idx ON project_invitations (expires_at)
    WHERE status = 'PENDING';

CREATE TABLE tasks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE RESTRICT,
    parent_task_id UUID REFERENCES tasks(id) ON DELETE RESTRICT,
    title VARCHAR(200) NOT NULL,
    description TEXT,
    priority VARCHAR(16) NOT NULL DEFAULT 'MEDIUM',
    status VARCHAR(20) NOT NULL DEFAULT 'BACKLOG',
    deadline TIMESTAMPTZ,
    story_point INTEGER,
    created_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at TIMESTAMPTZ,
    deleted_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT tasks_priority_check CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT')),
    CONSTRAINT tasks_status_check CHECK (
        status IN ('BACKLOG', 'TODO', 'IN_PROGRESS', 'IN_REVIEW', 'DONE')
    ),
    CONSTRAINT tasks_story_point_check CHECK (
        story_point IS NULL OR story_point IN (1, 2, 3, 5, 8, 13, 21)
    ),
    CONSTRAINT tasks_not_own_parent_check CHECK (parent_task_id IS NULL OR parent_task_id <> id),
    CONSTRAINT tasks_completed_at_check CHECK (
        (status = 'DONE' AND completed_at IS NOT NULL)
        OR (status <> 'DONE' AND completed_at IS NULL)
    )
);

CREATE INDEX tasks_project_status_idx ON tasks (project_id, status) WHERE deleted_at IS NULL;
CREATE INDEX tasks_project_deadline_idx ON tasks (project_id, deadline) WHERE deleted_at IS NULL;
CREATE INDEX tasks_parent_task_idx ON tasks (parent_task_id) WHERE parent_task_id IS NOT NULL;

CREATE TABLE task_assignments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES tasks(id) ON DELETE RESTRICT,
    assigned_by UUID REFERENCES users(id) ON DELETE RESTRICT,
    assigned_to UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    acceptance_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    assignment_status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    accepted_at TIMESTAMPTZ,
    removed_at TIMESTAMPTZ,
    CONSTRAINT task_assignments_acceptance_check CHECK (
        acceptance_status IN ('PENDING', 'ACCEPTED')
    ),
    CONSTRAINT task_assignments_status_check CHECK (assignment_status IN ('ACTIVE', 'REMOVED')),
    CONSTRAINT task_assignments_acceptance_time_check CHECK (
        (acceptance_status = 'PENDING' AND accepted_at IS NULL)
        OR (acceptance_status = 'ACCEPTED' AND accepted_at IS NOT NULL)
    ),
    CONSTRAINT task_assignments_removal_time_check CHECK (
        (assignment_status = 'ACTIVE' AND removed_at IS NULL)
        OR (assignment_status = 'REMOVED' AND removed_at IS NOT NULL)
    )
);

CREATE UNIQUE INDEX task_assignments_active_user_uq
    ON task_assignments (task_id, assigned_to)
    WHERE assignment_status = 'ACTIVE';
CREATE INDEX task_assignments_assignee_idx
    ON task_assignments (assigned_to, assignment_status, acceptance_status);

CREATE TABLE task_submissions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES tasks(id) ON DELETE RESTRICT,
    submitted_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    result_description TEXT,
    approval_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    reviewed_by UUID REFERENCES users(id) ON DELETE RESTRICT,
    review_comment TEXT,
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    reviewed_at TIMESTAMPTZ,
    CONSTRAINT task_submissions_status_check CHECK (
        approval_status IN ('PENDING', 'APPROVED', 'REJECTED')
    ),
    CONSTRAINT task_submissions_review_check CHECK (
        (approval_status = 'PENDING' AND reviewed_by IS NULL AND reviewed_at IS NULL)
        OR (approval_status IN ('APPROVED', 'REJECTED') AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL)
    ),
    CONSTRAINT task_submissions_rejection_reason_check CHECK (
        approval_status <> 'REJECTED' OR (review_comment IS NOT NULL AND length(trim(review_comment)) > 0)
    )
);

CREATE UNIQUE INDEX task_submissions_one_pending_per_task_uq
    ON task_submissions (task_id)
    WHERE approval_status = 'PENDING';
CREATE INDEX task_submissions_task_history_idx ON task_submissions (task_id, submitted_at DESC);

CREATE TABLE submission_contribution_awards (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    submission_id UUID NOT NULL REFERENCES task_submissions(id) ON DELETE RESTRICT,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    awarded_story_points NUMERIC(7, 2) NOT NULL,
    awarded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT submission_contribution_awards_nonnegative_check CHECK (awarded_story_points >= 0),
    CONSTRAINT submission_contribution_awards_user_uq UNIQUE (submission_id, user_id)
);

CREATE INDEX submission_contribution_awards_user_idx
    ON submission_contribution_awards (user_id, awarded_at DESC);

CREATE TABLE attachments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID REFERENCES tasks(id) ON DELETE RESTRICT,
    submission_id UUID REFERENCES task_submissions(id) ON DELETE RESTRICT,
    file_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(255) NOT NULL,
    file_size BIGINT NOT NULL,
    storage_key VARCHAR(512) NOT NULL UNIQUE,
    uploaded_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT attachments_exactly_one_parent_check CHECK (
        (task_id IS NOT NULL) <> (submission_id IS NOT NULL)
    ),
    CONSTRAINT attachments_file_size_check CHECK (file_size > 0 AND file_size <= 26214400)
);

CREATE INDEX attachments_task_idx ON attachments (task_id) WHERE task_id IS NOT NULL;
CREATE INDEX attachments_submission_idx ON attachments (submission_id) WHERE submission_id IS NOT NULL;

CREATE TABLE task_comments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES tasks(id) ON DELETE RESTRICT,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    content TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT task_comments_content_check CHECK (length(trim(content)) > 0)
);

CREATE INDEX task_comments_task_created_idx ON task_comments (task_id, created_at);

CREATE TABLE labels (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE RESTRICT,
    name VARCHAR(60) NOT NULL,
    color VARCHAR(16),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT labels_name_not_empty_check CHECK (length(trim(name)) > 0)
);

CREATE UNIQUE INDEX labels_project_name_lower_uq ON labels (project_id, lower(name));

CREATE TABLE task_labels (
    task_id UUID NOT NULL REFERENCES tasks(id) ON DELETE RESTRICT,
    label_id UUID NOT NULL REFERENCES labels(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (task_id, label_id)
);

CREATE INDEX task_labels_label_idx ON task_labels (label_id);

CREATE TABLE audit_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE RESTRICT,
    task_id UUID REFERENCES tasks(id) ON DELETE RESTRICT,
    actor_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    event_type VARCHAR(80) NOT NULL,
    description TEXT,
    metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT audit_events_type_not_empty_check CHECK (length(trim(event_type)) > 0)
);

CREATE INDEX audit_events_project_time_idx ON audit_events (project_id, occurred_at DESC);
CREATE INDEX audit_events_actor_time_idx ON audit_events (actor_id, occurred_at DESC);
CREATE INDEX audit_events_task_time_idx ON audit_events (task_id, occurred_at DESC)
    WHERE task_id IS NOT NULL;

CREATE TABLE notifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    project_id UUID REFERENCES projects(id) ON DELETE RESTRICT,
    task_id UUID REFERENCES tasks(id) ON DELETE RESTRICT,
    type VARCHAR(80) NOT NULL,
    title VARCHAR(200) NOT NULL,
    content TEXT,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    deduplication_key VARCHAR(200) UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    read_at TIMESTAMPTZ,
    CONSTRAINT notifications_type_not_empty_check CHECK (length(trim(type)) > 0),
    CONSTRAINT notifications_title_not_empty_check CHECK (length(trim(title)) > 0),
    CONSTRAINT notifications_read_time_check CHECK (
        (is_read AND read_at IS NOT NULL) OR (NOT is_read AND read_at IS NULL)
    )
);

CREATE INDEX notifications_user_unread_idx ON notifications (user_id, created_at DESC)
    WHERE is_read = FALSE;

CREATE TABLE task_deadline_reminders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES tasks(id) ON DELETE RESTRICT,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    deadline_at TIMESTAMPTZ NOT NULL,
    reminder_at TIMESTAMPTZ NOT NULL,
    sent_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT task_deadline_reminders_task_user_deadline_uq UNIQUE (task_id, user_id, deadline_at)
);

CREATE INDEX task_deadline_reminders_pending_idx ON task_deadline_reminders (reminder_at)
    WHERE sent_at IS NULL;
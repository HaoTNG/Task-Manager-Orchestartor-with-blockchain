CREATE EXTENSION IF NOT EXISTS pgcrypto;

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
    CHECK ((is_active AND deactivated_at IS NULL) OR (NOT is_active AND deactivated_at IS NOT NULL))
);
CREATE UNIQUE INDEX users_username_lower_uq ON users (lower(username));
CREATE UNIQUE INDEX users_email_lower_uq ON users (lower(email));

CREATE TABLE projects (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_name VARCHAR(160) NOT NULL,
    description TEXT,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    archived_at TIMESTAMPTZ,
    CHECK ((status = 'ACTIVE' AND archived_at IS NULL) OR (status = 'ARCHIVED' AND archived_at IS NOT NULL))
);

CREATE TABLE memberships (
    user_id UUID NOT NULL REFERENCES users(id),
    project_id UUID NOT NULL REFERENCES projects(id),
    project_role VARCHAR(16) NOT NULL CHECK (project_role IN ('LEADER', 'MEMBER')),
    membership_status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK (membership_status IN ('INVITED', 'ACTIVE', 'DECLINED', 'REMOVED')),
    joined_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, project_id)
);
CREATE INDEX memberships_project_status_idx ON memberships(project_id, membership_status, project_role);
CREATE INDEX memberships_user_status_idx ON memberships(user_id, membership_status);

CREATE TABLE project_invitations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL REFERENCES projects(id),
    invited_email VARCHAR(254) NOT NULL,
    invited_role VARCHAR(16) NOT NULL DEFAULT 'MEMBER' CHECK (invited_role IN ('LEADER', 'MEMBER')),
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'REVOKED', 'EXPIRED')),
    invited_by UUID NOT NULL REFERENCES users(id),
    accepted_by UUID REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL,
    responded_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ
);
CREATE UNIQUE INDEX project_invitations_pending_email_uq ON project_invitations(project_id, lower(invited_email)) WHERE status = 'PENDING';

CREATE TABLE tasks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL REFERENCES projects(id),
    parent_task_id UUID REFERENCES tasks(id),
    title VARCHAR(200) NOT NULL,
    description TEXT,
    priority VARCHAR(16) NOT NULL DEFAULT 'MEDIUM' CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT')),
    status VARCHAR(20) NOT NULL DEFAULT 'BACKLOG' CHECK (status IN ('BACKLOG', 'TODO', 'IN_PROGRESS', 'IN_REVIEW', 'DONE')),
    deadline TIMESTAMPTZ,
    story_point INTEGER CHECK (story_point IS NULL OR story_point IN (1, 2, 3, 5, 8, 13, 21)),
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at TIMESTAMPTZ,
    deleted_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0,
    CHECK (parent_task_id IS NULL OR parent_task_id <> id),
    CHECK ((status = 'DONE' AND completed_at IS NOT NULL) OR (status <> 'DONE' AND completed_at IS NULL))
);
CREATE INDEX tasks_project_status_idx ON tasks(project_id, status) WHERE deleted_at IS NULL;
CREATE INDEX tasks_project_deadline_idx ON tasks(project_id, deadline) WHERE deleted_at IS NULL;

CREATE TABLE task_assignments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES tasks(id),
    assigned_by UUID REFERENCES users(id),
    assigned_to UUID NOT NULL REFERENCES users(id),
    acceptance_status VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (acceptance_status IN ('PENDING', 'ACCEPTED')),
    assignment_status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK (assignment_status IN ('ACTIVE', 'REMOVED')),
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    accepted_at TIMESTAMPTZ,
    removed_at TIMESTAMPTZ
);
CREATE UNIQUE INDEX task_assignments_active_user_uq ON task_assignments(task_id, assigned_to) WHERE assignment_status = 'ACTIVE';
CREATE INDEX task_assignments_assignee_idx ON task_assignments(assigned_to, assignment_status, acceptance_status);

CREATE TABLE task_submissions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES tasks(id),
    submitted_by UUID NOT NULL REFERENCES users(id),
    result_description TEXT,
    approval_status VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (approval_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    reviewed_by UUID REFERENCES users(id),
    review_comment TEXT,
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    reviewed_at TIMESTAMPTZ,
    CHECK (approval_status <> 'REJECTED' OR length(trim(review_comment)) > 0)
);
CREATE UNIQUE INDEX task_submissions_one_pending_per_task_uq ON task_submissions(task_id) WHERE approval_status = 'PENDING';
CREATE INDEX task_submissions_history_idx ON task_submissions(task_id, submitted_at DESC);

CREATE TABLE submission_contribution_awards (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    submission_id UUID NOT NULL REFERENCES task_submissions(id),
    user_id UUID NOT NULL REFERENCES users(id),
    awarded_story_points NUMERIC(7,2) NOT NULL CHECK (awarded_story_points >= 0),
    awarded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (submission_id, user_id)
);

CREATE TABLE attachments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID REFERENCES tasks(id),
    submission_id UUID REFERENCES task_submissions(id),
    file_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(255) NOT NULL,
    file_size BIGINT NOT NULL CHECK (file_size > 0 AND file_size <= 26214400),
    storage_key VARCHAR(512) NOT NULL UNIQUE,
    uploaded_by UUID NOT NULL REFERENCES users(id),
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((task_id IS NOT NULL) <> (submission_id IS NOT NULL))
);

CREATE TABLE task_comments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES tasks(id),
    user_id UUID NOT NULL REFERENCES users(id),
    content TEXT NOT NULL CHECK (length(trim(content)) > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE labels (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL REFERENCES projects(id),
    name VARCHAR(60) NOT NULL CHECK (length(trim(name)) > 0),
    color VARCHAR(16),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX labels_project_name_lower_uq ON labels(project_id, lower(name));
CREATE TABLE task_labels (
    task_id UUID NOT NULL REFERENCES tasks(id),
    label_id UUID NOT NULL REFERENCES labels(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (task_id, label_id)
);

CREATE TABLE audit_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL REFERENCES projects(id),
    task_id UUID REFERENCES tasks(id),
    actor_id UUID NOT NULL REFERENCES users(id),
    event_type VARCHAR(80) NOT NULL,
    description TEXT,
    metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX audit_events_project_time_idx ON audit_events(project_id, occurred_at DESC);
CREATE INDEX audit_events_actor_time_idx ON audit_events(actor_id, occurred_at DESC);

CREATE TABLE notifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id),
    project_id UUID REFERENCES projects(id),
    task_id UUID REFERENCES tasks(id),
    type VARCHAR(80) NOT NULL,
    title VARCHAR(200) NOT NULL,
    content TEXT,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    deduplication_key VARCHAR(200) UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    read_at TIMESTAMPTZ
);

CREATE TABLE task_deadline_reminders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES tasks(id),
    user_id UUID NOT NULL REFERENCES users(id),
    deadline_at TIMESTAMPTZ NOT NULL,
    reminder_at TIMESTAMPTZ NOT NULL,
    sent_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (task_id, user_id, deadline_at)
);

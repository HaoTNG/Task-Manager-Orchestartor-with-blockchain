import { useCallback, useEffect, useMemo, useState, type FormEvent, type ReactNode } from 'react';
import { api, jsonBody } from './api/client';

type User = { id: string; username: string; email: string; fullname: string; phoneNumber?: string | null; address?: string | null };
type Project = { id: string; projectName: string; description?: string | null; status: string };
type Member = { id: string; username: string; email: string; fullname: string; role: 'LEADER' | 'MEMBER' };
type Task = { id: string; projectId: string; parentTaskId?: string | null; title: string; description?: string | null; priority: string; status: string; deadline?: string | null; storyPoint?: number | null };
type Label = { id: string; name: string; color?: string | null };
type Comment = { id: string; username: string; content: string; createdAt: string };
type Submission = { id: string; submittedBy: string; resultDescription?: string | null; approvalStatus: string; reviewComment?: string | null };
type Attachment = { id: string; fileName: string; contentType: string; fileSize: number };
type TaskDetail = { task: Task; subTasks: Task[]; assignments: Array<{ assignedTo: string; username: string; acceptanceStatus: string; assignmentStatus: string }>; labels: Label[]; comments: Comment[]; submissions: Submission[]; attachments: Attachment[] };
type Notice = { id: string; title: string; content: string; isRead: boolean; createdAt: string };
type AuditEvent = { id: string; eventType: string; description: string; createdAt: string; actorUsername?: string };
type Page<T> = { content: T[]; totalElements: number; page: number; size: number };
type Contribution = { username: string; storyPoints: number; completedTasks: number };
type NavItem = 'Overview' | 'Projects' | 'Tasks' | 'Activity' | 'Notifications' | 'Profile';

const navItems: NavItem[] = ['Overview', 'Projects', 'Tasks', 'Activity', 'Notifications', 'Profile'];
const stages = ['BACKLOG', 'TODO', 'IN_PROGRESS', 'IN_REVIEW', 'DONE'];
const stageNames: Record<string, string> = { BACKLOG: 'Backlog', TODO: 'To do', IN_PROGRESS: 'In progress', IN_REVIEW: 'In review', DONE: 'Done' };
const API_BASE = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080/api/v1';

export default function App() {
  const [token, setToken] = useState(() => localStorage.getItem('tmo-token') ?? '');
  const [user, setUser] = useState<User | null>(null);
  const [projects, setProjects] = useState<Project[]>([]);
  const [projectId, setProjectId] = useState(() => localStorage.getItem('tmo-project') ?? '');
  const [members, setMembers] = useState<Member[]>([]);
  const [tasks, setTasks] = useState<Task[]>([]);
  const [labels, setLabels] = useState<Label[]>([]);
  const [dashboard, setDashboard] = useState<Record<string, unknown>>({});
  const [contributions, setContributions] = useState<Contribution[]>([]);
  const [audit, setAudit] = useState<Page<AuditEvent> | null>(null);
  const [notices, setNotices] = useState<Page<Notice> | null>(null);
  const [page, setPage] = useState<NavItem>('Overview');
  const [selectedTask, setSelectedTask] = useState<TaskDetail | null>(null);
  const [authMode, setAuthMode] = useState<'login' | 'register'>('login');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [success, setSuccess] = useState('');
  const [createdInviteToken, setCreatedInviteToken] = useState('');

  const currentProject = useMemo(() => projects.find((item) => item.id === projectId) ?? null, [projects, projectId]);
  const isLeader = members.some((member) => member.id === user?.id && member.role === 'LEADER');
  const unreadCount = notices?.content.filter((notice) => !notice.isRead).length ?? 0;

  const refreshCore = useCallback(async (authToken: string) => {
    const [profile, projectList, notificationPage] = await Promise.all([
      api<User>('/users/me', {}, authToken),
      api<Project[]>('/projects', {}, authToken),
      api<Page<Notice>>('/notifications?page=0&size=50', {}, authToken),
    ]);
    setUser(profile); setProjects(projectList); setNotices(notificationPage);
    setProjectId((current) => {
      const next = projectList.some((item) => item.id === current) ? current : projectList[0]?.id ?? '';
      localStorage.setItem('tmo-project', next); return next;
    });
  }, []);

  const refreshProject = useCallback(async (authToken: string, id: string) => {
    if (!id) { setMembers([]); setTasks([]); setLabels([]); setDashboard({}); setContributions([]); setAudit(null); return; }
    const [memberList, taskList, labelList, board, points, events] = await Promise.all([
      api<Member[]>(`/projects/${id}/members`, {}, authToken), api<Task[]>(`/projects/${id}/tasks`, {}, authToken),
      api<Label[]>(`/projects/${id}/labels`, {}, authToken), api<Record<string, unknown>>(`/projects/${id}/dashboard`, {}, authToken),
      api<Contribution[]>(`/projects/${id}/contributions`, {}, authToken), api<Page<AuditEvent>>(`/projects/${id}/audit-events?page=0&size=30`, {}, authToken),
    ]);
    setMembers(memberList); setTasks(taskList); setLabels(labelList); setDashboard(board); setContributions(points); setAudit(events);
  }, []);

  useEffect(() => {
    if (!token) return;
    let alive = true;
    refreshCore(token).catch((cause: Error & { status?: number }) => {
      if (!alive) return;
      setError(cause.message);
      if (cause.status === 401) logout();
    });
    return () => { alive = false; };
  }, [token, refreshCore]);

  useEffect(() => {
    if (token && projectId) refreshProject(token, projectId).catch((cause: Error) => setError(cause.message));
  }, [token, projectId, refreshProject]);

  function logout() {
    if (token) void api<void>('/auth/logout', { method: 'POST' }, token).catch(() => undefined);
    localStorage.removeItem('tmo-token'); localStorage.removeItem('tmo-project');
    setToken(''); setUser(null); setProjects([]); setProjectId(''); setSelectedTask(null);
  }

  async function refreshEverything() {
    if (!token) return;
    await refreshCore(token);
    if (projectId) await refreshProject(token, projectId);
  }

  async function runAction(action: () => Promise<unknown>, message: string, refreshTask = false): Promise<void> {
    setBusy(true); setError(''); setSuccess('');
    try {
      await action(); setSuccess(message); await refreshEverything();
      if (refreshTask && selectedTask) await openTask(selectedTask.task.id);
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'The request could not be completed.'); }
    finally { setBusy(false); }
  }

  async function openTask(id: string) { setSelectedTask(await api<TaskDetail>(`/tasks/${id}`, {}, token)); }

  async function authenticate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setBusy(true); setError(''); const form = new FormData(event.currentTarget);
    try {
      if (authMode === 'register') await api<User>('/auth/register', { method: 'POST', body: jsonBody({ username: form.get('username'), email: form.get('email'), fullname: form.get('fullname'), password: form.get('password') }) });
      const auth = await api<{ accessToken: string }>('/auth/login', { method: 'POST', body: jsonBody({ identifier: authMode === 'register' ? form.get('email') : form.get('identifier'), password: form.get('password') }) });
      localStorage.setItem('tmo-token', auth.accessToken); setToken(auth.accessToken); setSuccess('Signed in successfully.');
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Unable to sign in.'); }
    finally { setBusy(false); }
  }

  async function createProject(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); const form = new FormData(event.currentTarget);
    await runAction(async () => {
      const project = await api<Project>('/projects', { method: 'POST', body: jsonBody({ projectName: form.get('projectName'), description: form.get('description') }) }, token);
      setProjectId(project.id); localStorage.setItem('tmo-project', project.id); setPage('Overview');
    }, 'Project created.'); event.currentTarget.reset();
  }

  async function createTask(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); const form = new FormData(event.currentTarget);
    const parent = form.get('parentTaskId');
    await runAction(() => api<Task>(`/projects/${projectId}/tasks`, { method: 'POST', body: jsonBody({
      title: form.get('title'), description: form.get('description'), priority: form.get('priority'),
      storyPoint: form.get('storyPoint') ? Number(form.get('storyPoint')) : null,
      deadline: form.get('deadline') ? new Date(String(form.get('deadline'))).toISOString() : null,
      parentTaskId: parent || null,
    }) }, token), 'Task created.'); event.currentTarget.reset();
  }

  async function downloadAttachment(file: Attachment) {
    try {
      const response = await fetch(`${API_BASE}/attachments/${file.id}/download`, { headers: { Authorization: `Bearer ${token}` } });
      if (!response.ok) throw new Error(`Download failed (${response.status})`);
      const url = URL.createObjectURL(await response.blob()); const link = document.createElement('a');
      link.href = url; link.download = file.fileName; link.click(); URL.revokeObjectURL(url);
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Download failed.'); }
  }

  async function uploadFile(event: FormEvent<HTMLFormElement>, path: string, message: string) {
    event.preventDefault(); const form = event.currentTarget;
    await runAction(() => api(path, { method: 'POST', body: new FormData(form) }, token), message, true); form.reset();
  }

  if (!token || !user) return <AuthScreen mode={authMode} setMode={setAuthMode} onSubmit={authenticate} busy={busy} error={error}/>;
  const dueToday = Array.isArray(dashboard.dueTodayTasks) ? dashboard.dueTodayTasks as Task[] : [];
  return <div className="app-shell">
    <aside className="sidebar">
      <a className="brand" href="#home" onClick={(event) => { event.preventDefault(); setPage('Overview'); }}><span className="brand-mark">T</span><span>Taskflow<span className="brand-sub">ORCHESTRATOR</span></span></a>
      <div className="workspace-label">WORKSPACE</div><label className="project-picker-label" htmlFor="project-picker">Current project</label>
      <select id="project-picker" className="project-picker" value={projectId} onChange={(event) => { setProjectId(event.target.value); localStorage.setItem('tmo-project', event.target.value); }}>
        {!projects.length && <option value="">No projects yet</option>}{projects.map((item) => <option key={item.id} value={item.id}>{item.projectName}</option>)}
      </select>
      <nav className="main-nav" aria-label="Main navigation">{navItems.map((item, index) => <button key={item} className={`nav-item ${page === item ? 'active' : ''}`} onClick={() => { setPage(item); setSelectedTask(null); }}><span className="nav-icon">{['◫','▦','☷','◷','♧','◎'][index]}</span>{item}{item === 'Notifications' && unreadCount > 0 && <span className="nav-count">{unreadCount}</span>}</button>)}</nav>
      <div className="sidebar-bottom"><div className="profile-chip"><span className="avatar">{user.fullname.slice(0,1).toUpperCase()}</span><span><strong>{user.fullname}</strong><small>{isLeader ? 'Project leader' : 'Team member'}</small></span></div><button className="quiet-button signout" onClick={logout}>Sign out <span>↗</span></button></div>
    </aside>
    <main className="main-content"><header className="topbar"><div className="breadcrumb">Workspace <span>/</span> {currentProject?.projectName ?? 'Projects'} <span>/</span> <strong>{page}</strong></div><div className="topbar-actions"><span className="status-dot">Connected</span><button className="icon-button" aria-label="Refresh" onClick={() => void refreshEverything()}>↻</button></div></header>
      <div className="page-wrap">{(error || success) && <div role="status" className={`toast ${error ? 'toast-error' : 'toast-success'}`}><span>{error || success}</span><button onClick={() => { setError(''); setSuccess(''); }} aria-label="Dismiss">×</button></div>}
        {!projectId && page !== 'Profile' ? <EmptyProjects onCreate={createProject} busy={busy}/> : <>
          {page === 'Overview' && <OverviewPage project={currentProject} dashboard={dashboard} contributions={contributions} dueToday={dueToday} tasks={tasks} onOpen={(id) => void openTask(id)}/>}
          {page === 'Projects' && <ProjectsPage project={currentProject} projects={projects} members={members} isLeader={isLeader} busy={busy} inviteToken={createdInviteToken}
            onCreate={createProject} onSelect={(id) => { setProjectId(id); localStorage.setItem('tmo-project', id); setPage('Overview'); }}
            onUpdate={(data) => runAction(() => api(`/projects/${projectId}`, { method: 'PATCH', body: jsonBody(data) }, token), 'Project updated.')}
            onAddMember={(data) => runAction(() => api(`/projects/${projectId}/members`, { method: 'POST', body: jsonBody(data) }, token), 'Member added.')}
            onInvite={async (data) => { const result = await api<{ token: string }>(`/projects/${projectId}/invitations`, { method: 'POST', body: jsonBody(data) }, token); setCreatedInviteToken(result.token); setSuccess('Invitation created. Copy and securely share the one-time token.'); await refreshProject(token, projectId); }}
            onRedeem={(targetProjectId, data, accept) => runAction(() => api(`/projects/${targetProjectId}/invitations/${accept ? 'accept' : 'decline'}`, { method: 'POST', body: jsonBody(data) }, token), accept ? 'Invitation accepted.' : 'Invitation declined.')}
            onRole={(id, role) => runAction(() => api(`/projects/${projectId}/members/${id}/role`, { method: 'PATCH', body: jsonBody({ role }) }, token), 'Member role updated.')}
            onArchive={() => runAction(() => api(`/projects/${projectId}/archive`, { method: 'POST' }, token), 'Project archived.')}/ >}
          {page === 'Tasks' && <TasksPage projectId={projectId} token={token} tasks={tasks} labels={labels} members={members} isLeader={isLeader} onCreate={createTask} onOpen={(id) => void openTask(id)} onClaim={(id) => runAction(() => api(`/tasks/${id}/claim`, { method: 'POST' }, token), 'Task claimed.')}
            onCreateLabel={(name, color) => runAction(() => api(`/projects/${projectId}/labels`, { method: 'POST', body: jsonBody({ name, color }) }, token), 'Label created.')}/ >}
          {page === 'Activity' && <ActivityPage audit={audit} contributions={contributions}/>}
          {page === 'Notifications' && <NotificationsPage notices={notices} onRead={(id) => runAction(() => api(`/notifications/${id}/read`, { method: 'PATCH' }, token), 'Notification marked read.')} onReadAll={() => runAction(() => api('/notifications/read-all', { method: 'POST' }, token), 'All notifications marked read.')}/ >}
          {page === 'Profile' && <ProfilePage user={user} onSave={(data) => runAction(() => api('/users/me', { method: 'PATCH', body: jsonBody(data) }, token), 'Profile updated.')}
            onPassword={(data) => runAction(() => api('/users/me/change-password', { method: 'POST', body: jsonBody(data) }, token), 'Password changed.')}
            onDeactivate={() => void runAction(() => api('/users/me', { method: 'DELETE' }, token), 'Account deactivated.').then(logout)}/ >}
        </>}
      </div>
    </main>
    {selectedTask && <TaskDrawer detail={selectedTask} labels={labels} members={members} userId={user.id} isLeader={isLeader} token={token} busy={busy} onClose={() => setSelectedTask(null)}
      onAction={(action, message) => runAction(action, message, true)} onUpload={uploadFile} onDownload={(file) => void downloadAttachment(file)} onCreateSubtask={(event) => {
        event.preventDefault(); const form = event.currentTarget; const title = new FormData(form).get('title');
        void runAction(() => api(`/projects/${projectId}/tasks`, { method: 'POST', body: jsonBody({ title, parentTaskId: selectedTask.task.id }) }, token), 'Subtask created.'); form.reset();
      }}/ >}
  </div>;
}

function AuthScreen({ mode, setMode, onSubmit, busy, error }: { mode: 'login' | 'register'; setMode: (mode: 'login' | 'register') => void; onSubmit: (event: FormEvent<HTMLFormElement>) => void; busy: boolean; error: string }) {
  return <main className="auth-screen"><section className="auth-aside"><Brand light/><div className="auth-pitch"><p className="eyebrow">TEAMWORK, IN FLOW</p><h1>Make meaningful work move forward.</h1><p>One calm place to plan projects, collaborate on tasks, and celebrate progress.</p><div className="auth-decoration"><span>BACKLOG</span><b>→</b><span>IN PROGRESS</span><b>→</b><span>DONE</span></div></div><p className="auth-footer">Simple, focused project orchestration.</p></section><section className="auth-panel"><div className="auth-card"><span className="eyebrow">WELCOME {mode === 'login' ? 'BACK' : 'ABOARD'}</span><h2>{mode === 'login' ? 'Sign in to your workspace' : 'Create your account'}</h2><p className="muted">{mode === 'login' ? 'Pick up where your team left off.' : 'Start organizing your team’s work today.'}</p>{error && <div className="inline-error">{error}</div>}<form className="stack-form" onSubmit={onSubmit}>{mode === 'register' && <><Field label="Username" name="username" required autoComplete="username"/><Field label="Full name" name="fullname" required autoComplete="name"/><Field label="Email" name="email" type="email" required autoComplete="email"/></>}{mode === 'login' && <Field label="Email or username" name="identifier" required autoComplete="username"/>}<Field label="Password" name="password" type="password" required minLength={8} autoComplete={mode === 'login' ? 'current-password' : 'new-password'}/><button className="primary-button wide-button" disabled={busy}>{busy ? 'Please wait…' : mode === 'login' ? 'Sign in' : 'Create account'}<span>→</span></button></form><p className="auth-switch">{mode === 'login' ? 'New to Taskflow?' : 'Already have an account?'} <button onClick={() => setMode(mode === 'login' ? 'register' : 'login')}>{mode === 'login' ? 'Create an account' : 'Sign in'}</button></p></div></section></main>;
}

function Brand({ light = false }: { light?: boolean }) { return <a className={`brand ${light ? 'brand-light' : ''}`} href="#home"><span className="brand-mark">T</span><span>Taskflow<span className="brand-sub">ORCHESTRATOR</span></span></a>; }
function PageHeading({ eyebrow, title, description, action }: { eyebrow: string; title: string; description: string; action?: ReactNode }) { return <div className="page-heading"><div><span className="eyebrow">{eyebrow}</span><h1>{title}</h1><p>{description}</p></div>{action}</div>; }
function Field({ label, name, type = 'text', required = false, defaultValue, autoComplete, minLength, maxLength }: { label: string; name: string; type?: string; required?: boolean; defaultValue?: string; autoComplete?: string; minLength?: number; maxLength?: number }) { return <label className="field"><span>{label}</span><input name={name} type={type} required={required} defaultValue={defaultValue} autoComplete={autoComplete} minLength={minLength} maxLength={maxLength}/></label>; }
function EmptyState({ title, text }: { title: string; text: string }) { return <div className="empty-state"><span>✳</span><strong>{title}</strong><p>{text}</p></div>; }
function Metric({ label, value, note, icon, tone }: { label: string; value: string; note: string; icon: string; tone: string }) { return <article className="metric-card"><span className={`metric-icon ${tone}`}>{icon}</span><span className="metric-label">{label}</span><strong>{value}</strong><small>{note}</small></article>; }

function OverviewPage({ project, dashboard, contributions, dueToday, tasks, onOpen }: { project: Project | null; dashboard: Record<string, unknown>; contributions: Contribution[]; dueToday: Task[]; tasks: Task[]; onOpen: (id: string) => void }) {
  const earned = contributions.reduce((sum, person) => sum + Number(person.storyPoints || 0), 0);
  const value = (key: string, fallback: number) => String(dashboard[key] ?? fallback);
  return <><PageHeading eyebrow="PROJECT OVERVIEW" title={project?.projectName ?? 'Your workspace'} description="A clear view of what your team is moving forward."/><div className="metric-grid"><Metric label="Total tasks" value={value('totalTasks', tasks.length)} note="Across this project" icon="▤" tone="blue"/><Metric label="In progress" value={value('inProgress', tasks.filter((task) => task.status === 'IN_PROGRESS').length)} note="Work happening now" icon="◷" tone="violet"/><Metric label="Completed" value={value('done', tasks.filter((task) => task.status === 'DONE').length)} note="Ready and approved" icon="✓" tone="green"/><Metric label="Story points" value={String(earned)} note="Earned by the team" icon="✳" tone="amber"/></div>
    <div className="overview-grid"><section className="surface"><div className="section-heading"><div><span className="eyebrow">TODAY</span><h3>Due soon</h3></div><span className="soft-count">{dueToday.length}</span></div>{dueToday.length ? dueToday.map((task) => <button className="compact-task" key={task.id} onClick={() => onOpen(task.id)}><span className="task-dot"/><span><strong>{task.title}</strong><small>{stageNames[task.status] ?? task.status}</small></span><span className="priority">{task.priority}</span></button>) : <EmptyState title="Nothing due today" text="A little breathing room for your team."/>}</section><section className="surface"><div className="section-heading"><div><span className="eyebrow">TEAM IMPACT</span><h3>Contributions</h3></div><span className="soft-count">{contributions.length}</span></div>{contributions.length ? contributions.slice(0,5).map((person) => <div className="contribution-row" key={person.username}><span className="avatar avatar-small">{person.username.slice(0,1).toUpperCase()}</span><span className="contribution-name"><strong>{person.username}</strong><small>{person.completedTasks} tasks completed</small></span><strong className="points">{person.storyPoints} SP</strong></div>) : <EmptyState title="No contributions yet" text="Approved work will appear here."/>}</section></div>
    <section className="surface workflow-surface"><div className="section-heading"><div><span className="eyebrow">WORKFLOW</span><h3>Project progress</h3></div><span className="muted">{tasks.length} tasks total</span></div><div className="workflow-track">{stages.map((stage) => { const count = tasks.filter((task) => task.status === stage).length; return <div className="workflow-stage" key={stage}><div className="workflow-stage-top"><span>{stageNames[stage]}</span><b>{count}</b></div><div className="progress-track"><span style={{ width: `${tasks.length ? Math.max(count / tasks.length * 100, count ? 8 : 0) : 0}%` }}/></div></div>; })}</div></section>
  </>;
}

function ProjectsPage({ project, projects, members, isLeader, busy, inviteToken, onCreate, onSelect, onUpdate, onAddMember, onInvite, onRedeem, onRole, onArchive }: {
  project: Project | null; projects: Project[]; members: Member[]; isLeader: boolean; busy: boolean; inviteToken: string;
  onCreate: (event: FormEvent<HTMLFormElement>) => void; onSelect: (id: string) => void; onUpdate: (data: object) => void; onAddMember: (data: object) => void;
  onInvite: (data: object) => Promise<void>; onRedeem: (projectId: string, data: object, accept: boolean) => void; onRole: (id: string, role: string) => void; onArchive: () => void;
}) {
  const [inviteError, setInviteError] = useState('');
  return <><PageHeading eyebrow="PROJECTS & PEOPLE" title="Your projects" description="Set up a project, invite collaborators, and manage team access."/><div className="project-layout"><section className="surface project-list-panel"><div className="section-heading"><div><span className="eyebrow">WORKSPACE</span><h3>Project list</h3></div><span className="soft-count">{projects.length}</span></div>{projects.map((item) => <button className={`project-row ${item.id === project?.id ? 'selected' : ''}`} key={item.id} onClick={() => onSelect(item.id)}><span className="project-symbol">{item.projectName.slice(0,1).toUpperCase()}</span><span><strong>{item.projectName}</strong><small>{item.status} · {item.description || 'No description'}</small></span><span>›</span></button>)}<form className="create-project-form" onSubmit={onCreate}><h4>Create a project</h4><Field label="Project name" name="projectName" required/><Field label="Description" name="description"/><button className="primary-button" disabled={busy}>Create project <span>＋</span></button></form></section>
    <section className="surface people-panel"><div className="section-heading"><div><span className="eyebrow">TEAM</span><h3>{project?.projectName ?? 'Select a project'}</h3></div>{project && <span className="status-pill">{project.status}</span>}</div>{project && <>
      <form className="inline-form" onSubmit={(event) => { event.preventDefault(); const data = new FormData(event.currentTarget); onUpdate({ projectName: data.get('projectName'), description: data.get('description') }); }}><Field label="Project name" name="projectName" defaultValue={project.projectName} required/><Field label="Description" name="description" defaultValue={project.description ?? ''}/><button className="secondary-button">Save details</button></form>
      <div className="section-heading member-heading"><div><span className="eyebrow">MEMBERS</span><h3>People on this project</h3></div><span className="soft-count">{members.length}</span></div><div className="member-list">{members.map((member) => <div className="member-row" key={member.id}><span className="avatar avatar-small">{member.fullname.slice(0,1).toUpperCase()}</span><span className="member-name"><strong>{member.fullname}</strong><small>{member.email}</small></span>{isLeader ? <select aria-label={`Role for ${member.username}`} value={member.role} onChange={(event) => onRole(member.id, event.target.value)}><option>LEADER</option><option>MEMBER</option></select> : <span className="role-tag">{member.role}</span>}</div>)}</div>
      {isLeader && <div className="project-actions-grid"><form className="tool-card" onSubmit={(event) => { event.preventDefault(); const form = event.currentTarget; const email = new FormData(form).get('email'); onAddMember({ email }); form.reset(); }}><h4>Add an existing user</h4><Field label="Member email" name="email" type="email" required/><button className="secondary-button">Add member</button></form><form className="tool-card" onSubmit={(event) => { event.preventDefault(); const form = event.currentTarget; const data = new FormData(form); void onInvite({ email: data.get('email'), role: data.get('role') }).catch((cause: Error) => setInviteError(cause.message)); form.reset(); }}><h4>Invite someone</h4><Field label="Email address" name="email" type="email" required/><label className="field"><span>Project role</span><select name="role"><option value="MEMBER">Member</option><option value="LEADER">Leader</option></select></label><button className="secondary-button">Create invitation</button>{inviteToken && <p className="token-preview"><strong>One-time token (copy now):</strong><code>{inviteToken}</code></p>}{inviteError && <p className="inline-error">{inviteError}</p>}</form></div>}
      <form className="tool-card redeem-card" onSubmit={(event) => { event.preventDefault(); const data = new FormData(event.currentTarget); onRedeem(String(data.get('projectId')), { token: data.get('token') }, data.get('decision') === 'accept'); }}><h4>Respond to an invitation</h4><p className="muted">Enter the invitation’s project ID and one-time token.</p><Field label="Project ID" name="projectId" required/><Field label="Invitation token" name="token" required/><div className="decision-row"><label><input type="radio" name="decision" value="accept" defaultChecked/> Accept</label><label><input type="radio" name="decision" value="decline"/> Decline</label><button className="secondary-button">Submit response</button></div></form>
      {isLeader && <button className="danger-button archive-button" disabled={busy || project.status !== 'ACTIVE'} onClick={onArchive}>Archive project</button>}
    </>}</section></div></>;
}

function TasksPage({ projectId, token, tasks, labels, members, isLeader, onCreate, onOpen, onClaim, onCreateLabel }: { projectId: string; token: string; tasks: Task[]; labels: Label[]; members: Member[]; isLeader: boolean; onCreate: (event: FormEvent<HTMLFormElement>) => void; onOpen: (id: string) => void; onClaim: (id: string) => void; onCreateLabel: (name: string, color: string) => void }) {
  const [status, setStatus] = useState('ALL'); const [labelFilter, setLabelFilter] = useState(''); const [priorityFilter, setPriorityFilter] = useState(''); const [assigneeFilter, setAssigneeFilter] = useState(''); const [filtered, setFiltered] = useState<Task[]>(tasks);
  useEffect(() => {
    const query = new URLSearchParams();
    if (labelFilter) query.set('labelId', labelFilter);
    if (priorityFilter) query.set('priority', priorityFilter);
    if (assigneeFilter) query.set('assigneeId', assigneeFilter);
    if (status !== 'ALL') query.set('status', status);
    if (!query.size) { setFiltered(tasks); return; }
    api<Task[]>(`/projects/${projectId}/tasks?${query.toString()}`, {}, token).then(setFiltered).catch(() => setFiltered([]));
  }, [assigneeFilter, labelFilter, priorityFilter, projectId, status, tasks, token]);
  const visible = filtered.filter((task) => status === 'ALL' || task.status === status);
  return <><PageHeading eyebrow="TASK BOARD" title="Work in motion" description="Move tasks through a focused workflow, from backlog to done." action={isLeader && <button className="primary-button" onClick={() => document.getElementById('new-task')?.scrollIntoView({ behavior: 'smooth' })}>New task <span>＋</span></button>}/><div className="task-toolbar"><div className="filter-tabs"><button className={status === 'ALL' ? 'selected' : ''} onClick={() => setStatus('ALL')}>All tasks <span>{visible.length}</span></button>{stages.map((stage) => <button key={stage} className={status === stage ? 'selected' : ''} onClick={() => setStatus(stage)}>{stageNames[stage]}</button>)}</div><div className="filter-selects"><label className="label-filter">Priority <select value={priorityFilter} onChange={(event) => setPriorityFilter(event.target.value)}><option value="">Any</option>{['LOW','MEDIUM','HIGH','URGENT'].map((value) => <option key={value}>{value}</option>)}</select></label><label className="label-filter">Assignee <select value={assigneeFilter} onChange={(event) => setAssigneeFilter(event.target.value)}><option value="">Anyone</option>{members.map((member) => <option key={member.id} value={member.id}>{member.fullname}</option>)}</select></label><label className="label-filter">Label <select value={labelFilter} onChange={(event) => setLabelFilter(event.target.value)}><option value="">All labels</option>{labels.map((label) => <option key={label.id} value={label.id}>{label.name}</option>)}</select></label></div></div><div className="board-grid">{stages.map((stage) => { const column = visible.filter((task) => task.status === stage); return <section className="board-column" key={stage}><div className="column-heading"><span className={`stage-indicator stage-${stage.toLowerCase()}`}/><h3>{stageNames[stage]}</h3><span className="soft-count">{column.length}</span></div><div className="column-cards">{column.map((task) => <article className="task-card" key={task.id}><button className="task-card-open" onClick={() => onOpen(task.id)}><div className="task-card-meta"><span className={`priority-tag priority-${task.priority.toLowerCase()}`}>{task.priority}</span>{task.storyPoint && <span className="story-points">{task.storyPoint} SP</span>}</div><h4>{task.title}</h4><p>{task.description || 'No description provided.'}</p><div className="task-card-bottom"><span>{task.deadline ? new Date(task.deadline).toLocaleDateString() : 'No due date'}</span><span>↗</span></div></button>{stage === 'BACKLOG' && <button className="claim-button" onClick={() => onClaim(task.id)}>Claim task</button>}</article>)}{!column.length && <div className="column-empty">No tasks in this stage</div>}</div></section>; })}</div>
    {isLeader && <section className="surface new-task-panel" id="new-task"><div className="section-heading"><div><span className="eyebrow">ADD TO BACKLOG</span><h3>Create a task</h3></div></div><form className="task-create-grid" onSubmit={onCreate}><Field label="Task title" name="title" required/><Field label="Description" name="description"/><label className="field"><span>Priority</span><select name="priority" defaultValue="MEDIUM"><option>LOW</option><option>MEDIUM</option><option>HIGH</option><option>URGENT</option></select></label><label className="field"><span>Story points</span><select name="storyPoint" defaultValue=""><option value="">Not set</option>{[1,2,3,5,8,13,21].map((point) => <option key={point}>{point}</option>)}</select></label><Field label="Deadline" name="deadline" type="datetime-local"/><button className="primary-button">Create task <span>＋</span></button></form><form className="inline-form create-label-form" onSubmit={(event) => { event.preventDefault(); const form = event.currentTarget; const data = new FormData(form); onCreateLabel(String(data.get('name')), String(data.get('color'))); form.reset(); }}><Field label="New project label" name="name" required/><Field label="Color" name="color" defaultValue="#64748b"/><button className="secondary-button">Create label</button></form></section>}
  </>;
}

function TaskDrawer({ detail, labels, members, userId, isLeader, token, busy, onClose, onAction, onUpload, onDownload, onCreateSubtask }: { detail: TaskDetail; labels: Label[]; members: Member[]; userId: string; isLeader: boolean; token: string; busy: boolean; onClose: () => void; onAction: (action: () => Promise<unknown>, message: string) => void; onUpload: (event: FormEvent<HTMLFormElement>, path: string, message: string) => void; onDownload: (file: Attachment) => void; onCreateSubtask: (event: FormEvent<HTMLFormElement>) => void }) {
  const task = detail.task; const assignment = detail.assignments.find((item) => item.assignedTo === userId && item.assignmentStatus === 'ACTIVE'); const pending = detail.submissions.find((item) => item.approvalStatus === 'PENDING');
  return <div className="drawer-backdrop" onMouseDown={(event) => { if (event.target === event.currentTarget) onClose(); }}><aside className="task-drawer" aria-label="Task details"><div className="drawer-top"><span className={`priority-tag priority-${task.priority.toLowerCase()}`}>{task.priority}</span><button className="icon-button" onClick={onClose} aria-label="Close task details">×</button></div><span className="eyebrow">{stageNames[task.status] ?? task.status}{task.storyPoint ? ` · ${task.storyPoint} STORY POINTS` : ''}</span><h2>{task.title}</h2><p className="drawer-description">{task.description || 'No description added.'}</p><div className="drawer-controls">
    {task.status === 'BACKLOG' && <button className="secondary-button" disabled={busy} onClick={() => onAction(() => api(`/tasks/${task.id}/claim`, { method: 'POST' }, token), 'Task claimed.')}>Claim task</button>}
    {assignment?.acceptanceStatus === 'PENDING' && <button className="secondary-button" disabled={busy} onClick={() => onAction(() => api(`/tasks/${task.id}/accept`, { method: 'POST' }, token), 'Assignment accepted.')}>Accept assignment</button>}
    {isLeader && task.status === 'BACKLOG' && <button className="secondary-button" disabled={busy} onClick={() => onAction(() => api(`/tasks/${task.id}/status`, { method: 'PATCH', body: jsonBody({ status: 'TODO' }) }, token), 'Task moved to To do.')}>Move to To do</button>}
    {!isLeader && assignment?.acceptanceStatus === 'ACCEPTED' && task.status === 'TODO' && <button className="secondary-button" disabled={busy} onClick={() => onAction(() => api(`/tasks/${task.id}/status`, { method: 'PATCH', body: jsonBody({ status: 'IN_PROGRESS' }) }, token), 'Task started.')}>Start task</button>}
    {!isLeader && assignment?.acceptanceStatus === 'ACCEPTED' && task.status === 'IN_PROGRESS' && <button className="primary-button" disabled={busy} onClick={() => onAction(() => api(`/tasks/${task.id}/status`, { method: 'PATCH', body: jsonBody({ status: 'IN_REVIEW' }) }, token), 'Task sent for review.')}>Send for review <span>→</span></button>}
    {isLeader && pending && <><button className="primary-button" disabled={busy} onClick={() => onAction(() => api(`/submissions/${pending.id}/review`, { method: 'POST', body: jsonBody({ approved: true, comment: 'Approved' }) }, token), 'Submission approved.')}>Approve submission</button><form className="reject-form" onSubmit={(event) => { event.preventDefault(); const form = event.currentTarget; const reason = new FormData(form).get('reason'); onAction(() => api(`/submissions/${pending.id}/review`, { method: 'POST', body: jsonBody({ approved: false, comment: reason }) }, token), 'Submission returned for revision.'); form.reset(); }}><Field label="Reason for revision" name="reason" required/><button className="danger-button" disabled={busy}>Request revision</button></form></>}
    </div><div className="drawer-section"><h3>People</h3>{detail.assignments.map((item) => <div className="assignment-item" key={item.assignedTo}><span className="avatar avatar-small">{item.username.slice(0,1).toUpperCase()}</span><span>{item.username}</span><span className="role-tag">{item.acceptanceStatus.toLowerCase()}</span></div>)}{!detail.assignments.length && <p className="muted">No assignees yet.</p>}{isLeader && task.status !== 'DONE' && <form className="assign-form" onSubmit={(event) => { event.preventDefault(); const ids = Array.from(event.currentTarget.querySelectorAll<HTMLSelectElement>('select[name="assignees"] option:checked')).map((option) => option.value); onAction(() => api(`/tasks/${task.id}/assignments`, { method: 'POST', body: jsonBody({ assigneeIds: ids }) }, token), 'Assignees updated.'); }}><label className="field"><span>Assign members</span><select name="assignees" multiple size={Math.min(Math.max(members.length,2),5)}>{members.map((member) => <option key={member.id} value={member.id}>{member.fullname} · {member.role}</option>)}</select></label><button className="secondary-button" disabled={busy}>Assign selected</button></form>}</div>
    <div className="drawer-section"><h3>Labels</h3><div className="label-chips">{detail.labels.map((label) => <span className="label-chip" key={label.id} style={{ borderColor: label.color ?? undefined }}>{label.name}<button aria-label={`Remove ${label.name}`} onClick={() => onAction(() => api(`/tasks/${task.id}/labels/${label.id}`, { method: 'DELETE' }, token), 'Label removed.')}>×</button></span>)}{!detail.labels.length && <span className="muted">No labels attached.</span>}</div>{labels.length > 0 && <form className="attach-label-form" onSubmit={(event) => { event.preventDefault(); const id = new FormData(event.currentTarget).get('labelId'); if (id) onAction(() => api(`/tasks/${task.id}/labels/${id}`, { method: 'POST' }, token), 'Label attached.'); }}><select name="labelId" aria-label="Choose a label">{labels.map((label) => <option key={label.id} value={label.id}>{label.name}</option>)}</select><button className="secondary-button">Add label</button></form>}</div>
    <div className="drawer-section"><h3>Attachments</h3>{detail.attachments.map((file) => <button className="attachment-row" key={file.id} onClick={() => onDownload(file)}><span>↧</span><span>{file.fileName}</span><small>{Math.ceil(file.fileSize / 1024)} KB</small></button>)}{task.status !== 'DONE' && <form className="upload-form" onSubmit={(event) => onUpload(event, `/tasks/${task.id}/attachments`, 'File uploaded.')}><label className="file-picker">＋ Add reference file<input type="file" name="file" required/></label><button className="secondary-button" disabled={busy}>Upload</button></form>}</div>
    <div className="drawer-section"><h3>Submissions</h3>{detail.submissions.map((submission) => <div className="submission-card" key={submission.id}><div><strong>{submission.resultDescription || 'Submission'}</strong><span className={`status-pill ${submission.approvalStatus.toLowerCase()}`}>{submission.approvalStatus}</span></div>{submission.reviewComment && <p>{submission.reviewComment}</p>}</div>)}{!detail.submissions.length && <p className="muted">No submissions yet.</p>}{!isLeader && assignment?.acceptanceStatus === 'ACCEPTED' && task.status === 'IN_REVIEW' && <form className="stack-form compact-form" onSubmit={(event) => { event.preventDefault(); const form = event.currentTarget; const description = new FormData(form).get('resultDescription'); onAction(() => api(`/tasks/${task.id}/submissions`, { method: 'POST', body: jsonBody({ resultDescription: description }) }, token), 'Submission sent for review.'); form.reset(); }}><Field label="Delivery summary" name="resultDescription"/><button className="primary-button">Submit work <span>→</span></button></form>}{!isLeader && pending?.submittedBy === userId && <form className="upload-form" onSubmit={(event) => onUpload(event, `/submissions/${pending.id}/attachments`, 'Deliverable uploaded.')}><label className="file-picker">＋ Attach deliverable<input type="file" name="file" required/></label><button className="secondary-button" disabled={busy}>Upload</button></form>}</div>
    <div className="drawer-section"><h3>Subtasks</h3>{detail.subTasks.map((item) => <div className="subtask-row" key={item.id}><span>{item.title}</span><span>{stageNames[item.status]}</span></div>)}<form className="inline-form" onSubmit={onCreateSubtask}><Field label="Add subtask" name="title" required/><button className="secondary-button">Create</button></form></div>
    <div className="drawer-section"><h3>Conversation</h3><div className="comments-list">{detail.comments.map((comment) => <div className="comment-item" key={comment.id}><span className="avatar avatar-small">{comment.username.slice(0,1).toUpperCase()}</span><div><strong>{comment.username}</strong><p>{comment.content}</p></div></div>)}{!detail.comments.length && <p className="muted">Start the conversation.</p>}</div><form className="comment-form" onSubmit={(event) => { event.preventDefault(); const form = event.currentTarget; const content = new FormData(form).get('content'); onAction(() => api(`/tasks/${task.id}/comments`, { method: 'POST', body: jsonBody({ content }) }, token), 'Comment added.'); form.reset(); }}><input name="content" placeholder="Write a comment…" required/><button aria-label="Send comment" disabled={busy}>↑</button></form></div>
  </aside></div>;
}

function ActivityPage({ audit, contributions }: { audit: Page<AuditEvent> | null; contributions: Contribution[] }) { return <><PageHeading eyebrow="PROJECT HISTORY" title="Activity & impact" description="A transparent record of work completed and contributions earned."/><div className="overview-grid"><section className="surface"><div className="section-heading"><div><span className="eyebrow">AUDIT TRAIL</span><h3>Recent activity</h3></div></div><div className="activity-list">{audit?.content.map((event) => <div className="activity-item" key={event.id}><span className="activity-line-dot"/><div><strong>{event.eventType.replace(/_/g,' ')}</strong><p>{event.description}</p><small>{event.actorUsername ?? 'Team member'} · {new Date(event.createdAt).toLocaleString()}</small></div></div>)}{!audit?.content.length && <EmptyState title="No activity yet" text="Project events will appear here."/>}</div></section><section className="surface"><div className="section-heading"><div><span className="eyebrow">CONTRIBUTIONS</span><h3>Story points earned</h3></div></div>{contributions.map((person) => <div className="contribution-row" key={person.username}><span className="avatar avatar-small">{person.username.slice(0,1).toUpperCase()}</span><span className="contribution-name"><strong>{person.username}</strong><small>{person.completedTasks} approved tasks</small></span><strong className="points">{person.storyPoints} SP</strong></div>)}</section></div></>; }
function NotificationsPage({ notices, onRead, onReadAll }: { notices: Page<Notice> | null; onRead: (id: string) => void; onReadAll: () => void }) { return <><PageHeading eyebrow="IN-APP UPDATES" title="Notifications" description="Assignments, reviews, and deadline reminders for you." action={!!notices?.content.some((item) => !item.isRead) && <button className="secondary-button" onClick={onReadAll}>Mark all read</button>}/><section className="surface notification-list">{notices?.content.map((notice) => <article className={`notification-row ${notice.isRead ? 'read' : ''}`} key={notice.id}><span className="notification-icon">{notice.title.toLowerCase().includes('deadline') ? '◷' : '✳'}</span><div className="notification-copy"><strong>{notice.title}</strong><p>{notice.content}</p><small>{new Date(notice.createdAt).toLocaleString()}</small></div>{!notice.isRead && <button className="secondary-button" onClick={() => onRead(notice.id)}>Mark read</button>}</article>)}{!notices?.content.length && <EmptyState title="You’re all caught up" text="New project updates will show up here."/>}</section></>; }
function ProfilePage({ user, onSave, onPassword, onDeactivate }: { user: User; onSave: (data: object) => void; onPassword: (data: object) => void; onDeactivate: () => void }) { return <><PageHeading eyebrow="YOUR ACCOUNT" title="Profile & security" description="Keep your personal details current and protect your account."/><div className="profile-layout"><section className="surface"><div className="profile-hero"><span className="avatar avatar-large">{user.fullname.slice(0,1).toUpperCase()}</span><div><h3>{user.fullname}</h3><p>{user.email} · @{user.username}</p></div></div><form className="stack-form" onSubmit={(event) => { event.preventDefault(); const data = new FormData(event.currentTarget); onSave({ fullname: data.get('fullname'), phoneNumber: data.get('phoneNumber'), address: data.get('address') }); }}><Field label="Full name" name="fullname" defaultValue={user.fullname} required/><Field label="Phone number" name="phoneNumber" defaultValue={user.phoneNumber ?? ''}/><label className="field"><span>Address</span><textarea name="address" defaultValue={user.address ?? ''} rows={3}/></label><button className="primary-button">Save profile <span>→</span></button></form></section><section className="surface"><span className="eyebrow">PASSWORD</span><h3>Change your password</h3><form className="stack-form" onSubmit={(event) => { event.preventDefault(); const data = new FormData(event.currentTarget); onPassword({ currentPassword: data.get('currentPassword'), newPassword: data.get('newPassword') }); }}><Field label="Current password" name="currentPassword" type="password" required/><Field label="New password" name="newPassword" type="password" minLength={8} required/><button className="secondary-button">Update password</button></form><hr className="soft-divider"/><div className="danger-zone"><h4>Deactivate account</h4><p>This disables sign-in and invalidates active tokens.</p><button className="danger-button" onClick={() => { if (window.confirm('Deactivate this account?')) onDeactivate(); }}>Deactivate account</button></div></section></div></>; }
function EmptyProjects({ onCreate, busy }: { onCreate: (event: FormEvent<HTMLFormElement>) => void; busy: boolean }) { return <section className="empty-projects"><span className="empty-illustration">▦</span><span className="eyebrow">A FRESH START</span><h1>Create your first project</h1><p>Projects bring your people, tasks, and progress into one shared space.</p><form className="empty-create-form" onSubmit={onCreate}><Field label="Project name" name="projectName" required/><Field label="Description" name="description"/><button className="primary-button" disabled={busy}>Create project <span>→</span></button></form></section>; }

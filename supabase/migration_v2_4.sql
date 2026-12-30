-- Event & Internship Radar V2.4 — Incremental Migration (Safe & Idempotent)
-- Paste into Supabase Dashboard -> SQL Editor and click Run.
-- Also check: Authentication -> Sign In / Providers -> disable "Allow new users to sign up".

create extension if not exists pgcrypto;

-- 1. P0 #1: Timestamp-based conflict resolution + P3 #17 skip reasons/notes
alter table public.events
  add column if not exists status_changed_at timestamptz not null default 'epoch',
  add column if not exists skip_reason text not null default '',
  add column if not exists user_notes text not null default '';

alter table public.internships
  add column if not exists status_changed_at timestamptz not null default 'epoch',
  add column if not exists skip_reason text not null default '',
  add column if not exists user_notes text not null default '';

-- 2. P1 #8: Scout run health telemetry
create table if not exists public.scout_runs (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null default auth.uid(),
  run_key text unique,
  started_at timestamptz,
  finished_at timestamptz not null default now(),
  events_added integer not null default 0,
  events_updated integer not null default 0,
  internships_added integer not null default 0,
  sources_checked integer not null default 0,
  email_status text not null default '',
  errors text not null default '',
  created_at timestamptz not null default now()
);

create index if not exists idx_scout_runs_finished_at on public.scout_runs (finished_at desc);

-- 3. P3 #19: Share-to-app inbox for scout scoring
create table if not exists public.inbox_links (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null default auth.uid(),
  url text not null,
  title text not null default '',
  note text not null default '',
  status text not null default 'Pending' check (status in ('Pending','Scored','Dismissed')),
  created_at timestamptz not null default now()
);

-- 4. P3 #17: Ensure feedback has optional item context
alter table public.feedback
  add column if not exists reason text not null default '',
  add column if not exists item_ref text not null default '';

-- 5. Enable RLS everywhere & enforce owner-only policies
alter table public.events enable row level security;
alter table public.internships enable row level security;
alter table public.sources enable row level security;
alter table public.connections enable row level security;
alter table public.runs enable row level security;
alter table public.feedback enable row level security;
alter table public.scout_runs enable row level security;
alter table public.inbox_links enable row level security;

drop policy if exists "owner_rw_scout_runs" on public.scout_runs;
create policy "owner_rw_scout_runs" on public.scout_runs
  for all to authenticated using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

drop policy if exists "owner_rw_inbox_links" on public.inbox_links;
create policy "owner_rw_inbox_links" on public.inbox_links
  for all to authenticated using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

-- Force non-null owner_id check on existing policies (idempotent recreate)
drop policy if exists "owner_rw_events" on public.events;
create policy "owner_rw_events" on public.events
  for all to authenticated using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

drop policy if exists "owner_rw_internships" on public.internships;
create policy "owner_rw_internships" on public.internships
  for all to authenticated using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

drop policy if exists "owner_rw_sources" on public.sources;
create policy "owner_rw_sources" on public.sources
  for all to authenticated using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

drop policy if exists "owner_rw_connections" on public.connections;
create policy "owner_rw_connections" on public.connections
  for all to authenticated using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

drop policy if exists "owner_rw_runs" on public.runs;
create policy "owner_rw_runs" on public.runs
  for all to authenticated using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

drop policy if exists "owner_rw_feedback" on public.feedback;
create policy "owner_rw_feedback" on public.feedback
  for all to authenticated using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

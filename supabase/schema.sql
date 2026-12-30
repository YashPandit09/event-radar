-- Event & Internship Radar V2.4 — Full Supabase Postgres Schema + RLS
-- Fresh install script. For existing databases, run migration_v2_4.sql instead.

create extension if not exists pgcrypto;

-- 1. Events
create table if not exists public.events (
  event_id text primary key,
  owner_id uuid default auth.uid(),
  name text not null,
  type text default '',
  organiser text default '',
  start_date date,
  end_date date,
  venue text default '',
  city text default '',
  route_from_thane text default '',
  travel_time text default '',
  ticket_price text default '',
  travel_cost text default '',
  registration_deadline text default '',
  eligibility text default '',
  score numeric(4,2),
  why_it_fits text default '',
  companies_people text default '',
  project_to_pitch text default '',
  opening_line text default '',
  official_link text default '',
  source text default '',
  first_seen date,
  last_verified date,
  event_status text default 'Open',
  my_status text default 'New' check (my_status in ('New','Interested','Registered','Attended','Skipped')),
  status_changed_at timestamptz not null default 'epoch',
  skip_reason text not null default '',
  user_notes text not null default '',
  updated_at timestamptz not null default now()
);

create index if not exists idx_events_start_date on public.events (start_date);
create index if not exists idx_events_my_status on public.events (my_status);

-- 2. Internships
create table if not exists public.internships (
  internship_id text primary key,
  owner_id uuid default auth.uid(),
  role text not null,
  company text not null,
  domain text default '',
  work_mode text default 'Unconfirmed',
  location text default '',
  stipend text default '',
  duration text default '',
  eligibility text default '',
  deadline date,
  score numeric(4,2),
  why_it_fits text default '',
  matching_project text default '',
  pitch_angle text default '',
  apply_link text default '',
  source text default '',
  first_seen date,
  last_verified date,
  listing_status text default 'Open',
  my_status text default 'New' check (my_status in ('New','Saved','Applied','Interviewing','Rejected','Offer','Skipped')),
  status_changed_at timestamptz not null default 'epoch',
  skip_reason text not null default '',
  user_notes text not null default '',
  updated_at timestamptz not null default now()
);

create index if not exists idx_internships_deadline on public.internships (deadline);
create index if not exists idx_internships_my_status on public.internships (my_status);

-- 3. Sources
create table if not exists public.sources (
  name text primary key,
  owner_id uuid default auth.uid(),
  url text default '',
  category text default '',
  last_checked text default '',
  events_found text default '',
  useful text default 'Untested',
  notes text default '',
  updated_at timestamptz not null default now()
);

-- 4. Connections (CRM)
create table if not exists public.connections (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid default auth.uid(),
  name text not null,
  company text default '',
  role text default '',
  event text default '',
  date_met date,
  contact text default '',
  follow_up_date date,
  notes text default '',
  updated_at timestamptz not null default now()
);

-- 5. Runs (legacy sheet log mirror)
create table if not exists public.runs (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid default auth.uid(),
  timestamp text not null,
  sources_checked text default '',
  new_events text default '',
  updated_events text default '',
  email_sent text default '',
  message_id text default '',
  errors text default '',
  created_at timestamptz not null default now()
);

-- 6. Scout Runs (P1 #8 health telemetry)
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

-- 7. Feedback (P3 #17)
create table if not exists public.feedback (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid default auth.uid(),
  date date,
  feedback text not null,
  reason text not null default '',
  item_ref text not null default '',
  applied text default 'No',
  created_at timestamptz not null default now()
);

-- 8. Inbox Links (P3 #19 share-to-app)
create table if not exists public.inbox_links (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null default auth.uid(),
  url text not null,
  title text not null default '',
  note text not null default '',
  status text not null default 'Pending' check (status in ('Pending','Scored','Dismissed')),
  created_at timestamptz not null default now()
);

-- Auto-update updated_at
create or replace function public.set_updated_at()
returns trigger language plpgsql as $$
begin
  new.updated_at = now();
  return new;
end;
$$;

drop trigger if exists trg_events_updated_at on public.events;
create trigger trg_events_updated_at before update on public.events
  for each row execute function public.set_updated_at();

drop trigger if exists trg_internships_updated_at on public.internships;
create trigger trg_internships_updated_at before update on public.internships
  for each row execute function public.set_updated_at();

-- Row Level Security: owner-only access on every table.
alter table public.events enable row level security;
alter table public.internships enable row level security;
alter table public.sources enable row level security;
alter table public.connections enable row level security;
alter table public.runs enable row level security;
alter table public.scout_runs enable row level security;
alter table public.feedback enable row level security;
alter table public.inbox_links enable row level security;

create policy "owner_rw_events" on public.events
  for all to authenticated using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

create policy "owner_rw_internships" on public.internships
  for all to authenticated using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

create policy "owner_rw_sources" on public.sources
  for all to authenticated using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

create policy "owner_rw_connections" on public.connections
  for all to authenticated using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

create policy "owner_rw_runs" on public.runs
  for all to authenticated using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

create policy "owner_rw_scout_runs" on public.scout_runs
  for all to authenticated using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

create policy "owner_rw_feedback" on public.feedback
  for all to authenticated using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

create policy "owner_rw_inbox_links" on public.inbox_links
  for all to authenticated using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

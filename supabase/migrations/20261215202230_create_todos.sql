create table if not exists public.todos (
  id bigint generated always as identity primary key,
  title text not null,
  created_at timestamptz not null default now()
);

alter table public.todos enable row level security;

create policy "Allow public read access to todos"
  on public.todos
  for select
  to anon, authenticated
  using (true);

insert into public.todos (title)
values ('Connected to Supabase!');

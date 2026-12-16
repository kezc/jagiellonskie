-- Core tables for the 2-person home management app:
-- recipes, recipe_ingredients, and realtime shopping_items.

create or replace function public.set_updated_at()
returns trigger
language plpgsql
as $$
begin
  new.updated_at = now();
  return new;
end;
$$;

-- 1. Recipes
create table if not exists public.recipes (
  id uuid primary key default gen_random_uuid(),
  title text not null,
  source_url text,
  notes text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

drop trigger if exists trg_recipes_updated_at on public.recipes;
create trigger trg_recipes_updated_at
  before update on public.recipes
  for each row
  execute function public.set_updated_at();

-- 2. Recipe ingredients
create table if not exists public.recipe_ingredients (
  id uuid primary key default gen_random_uuid(),
  recipe_id uuid not null references public.recipes(id) on delete cascade,
  name text not null,
  amount double precision,
  unit text,
  category text,
  sort_order integer not null default 0
);

create index if not exists idx_recipe_ingredients_recipe_sort
  on public.recipe_ingredients (recipe_id, sort_order);

-- 3. Shopping list items
create table if not exists public.shopping_items (
  id uuid primary key default gen_random_uuid(),
  name text not null,
  amount double precision,
  unit text,
  category text,
  is_checked boolean not null default false,
  source_recipe_id uuid references public.recipes(id) on delete set null,
  source_recipe_title text,
  added_by uuid references auth.users(id) on delete set null default auth.uid(),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_shopping_items_checked_created
  on public.shopping_items (is_checked, created_at desc);

drop trigger if exists trg_shopping_items_updated_at on public.shopping_items;
create trigger trg_shopping_items_updated_at
  before update on public.shopping_items
  for each row
  execute function public.set_updated_at();

-- 4. Permissions & Row Level Security (private 2-user household; signup disabled)
revoke all on table public.recipes from anon;
revoke all on table public.recipe_ingredients from anon;
revoke all on table public.shopping_items from anon;

grant select, insert, update, delete on table public.recipes to authenticated;
grant select, insert, update, delete on table public.recipe_ingredients to authenticated;
grant select, insert, update, delete on table public.shopping_items to authenticated;

alter table public.recipes enable row level security;
alter table public.recipe_ingredients enable row level security;
alter table public.shopping_items enable row level security;

drop policy if exists "Authenticated household full access to recipes" on public.recipes;
create policy "Authenticated household full access to recipes"
  on public.recipes
  for all
  to authenticated
  using (true)
  with check (true);

drop policy if exists "Authenticated household full access to recipe_ingredients" on public.recipe_ingredients;
create policy "Authenticated household full access to recipe_ingredients"
  on public.recipe_ingredients
  for all
  to authenticated
  using (true)
  with check (true);

drop policy if exists "Authenticated household full access to shopping_items" on public.shopping_items;
create policy "Authenticated household full access to shopping_items"
  on public.shopping_items
  for all
  to authenticated
  using (true)
  with check (true);

-- 5. Realtime publication & replica identity
alter table public.shopping_items replica identity full;
alter table public.recipes replica identity full;
alter table public.recipe_ingredients replica identity full;

do $$
begin
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime'
      and schemaname = 'public'
      and tablename = 'shopping_items'
  ) then
    alter publication supabase_realtime add table public.shopping_items;
  end if;

  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime'
      and schemaname = 'public'
      and tablename = 'recipes'
  ) then
    alter publication supabase_realtime add table public.recipes;
  end if;

  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime'
      and schemaname = 'public'
      and tablename = 'recipe_ingredients'
  ) then
    alter publication supabase_realtime add table public.recipe_ingredients;
  end if;
end $$;

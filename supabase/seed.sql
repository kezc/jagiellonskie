-- Optional sample data for local development (`supabase db reset`).
-- Create the 2 household accounts in Supabase Studio -> Authentication -> Users
-- (or via Auth Admin API), since public signup is disabled.

do $$
declare
  v_carbonara_id uuid := '11111111-1111-1111-1111-111111111111';
begin
  insert into public.recipes (id, title, source_url, notes)
  values (
    v_carbonara_id,
    'Spaghetti Carbonara',
    'https://www.youtube.com/watch?v=3AAdKl1UYZs',
    'Nie dodawać śmietany — sos robi się z żółtek, parmezanu i wody z makaronu.'
  )
  on conflict (id) do nothing;

  insert into public.recipe_ingredients (recipe_id, name, amount, unit, category, sort_order)
  select v_carbonara_id, v.name, v.amount, v.unit, v.category, v.sort_order
  from (
    values
      ('Makaron spaghetti', 400.0, 'g', 'pantry', 0),
      ('Guanciale lub boczek', 150.0, 'g', 'meat', 1),
      ('Jajka', 4.0, 'szt.', 'dairy', 2),
      ('Parmezan lub Pecorino', 100.0, 'g', 'dairy', 3)
  ) as v(name, amount, unit, category, sort_order)
  where not exists (
    select 1 from public.recipe_ingredients where recipe_id = v_carbonara_id
  );
end $$;

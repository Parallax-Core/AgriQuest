-- Makes the plants-per-account limit a setting instead of a fixed number.
-- Default stays 2. To raise it later (no app update needed), run:
--   update public.app_settings set int_value = 3 where key = 'max_plants_per_account';
-- Hardware note: one ESP32 board serves 2 plants (slots 1 and 2), so plants 3 and 4 need a second board.

create table if not exists public.app_settings (
    key text primary key,
    int_value integer not null,
    updated_at timestamptz not null default now()
);
alter table public.app_settings enable row level security;
-- Everyone signed in may read settings; nobody can change them from the app.
create policy app_settings_read on public.app_settings for select to authenticated using (true);
revoke insert, update, delete, truncate on public.app_settings from anon, authenticated;

insert into public.app_settings (key, int_value) values ('max_plants_per_account', 2)
on conflict (key) do nothing;

-- The limit the app shows ("+ Add plant") and the database enforces. Falls back to 2.
create or replace function public.max_plants_per_account()
returns integer language sql stable security definer set search_path = '' as $$
    select coalesce((select greatest(int_value, 1) from public.app_settings where key = 'max_plants_per_account'), 2);
$$;
revoke all on function public.max_plants_per_account() from public, anon;
grant execute on function public.max_plants_per_account() to authenticated;

create or replace function agriquest_private.limit_plants_per_owner()
returns trigger language plpgsql set search_path = '' as $$
declare
    v_limit integer := public.max_plants_per_account();
begin
    perform pg_advisory_xact_lock(hashtextextended(new.owner_id::text, 80294));
    if (select count(*) from public.plants where owner_id = new.owner_id) >= v_limit then
        raise exception 'An account can have at most % plants', v_limit using errcode = '23514';
    end if;
    return new;
end; $$;
revoke all on function agriquest_private.limit_plants_per_owner() from public, anon, authenticated;

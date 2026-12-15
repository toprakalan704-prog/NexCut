begin;
create table public.user_preferences (
    user_id uuid primary key references auth.users(id) on delete cascade,
    schema_version smallint not null default 1 check (schema_version = 1),
    preferences jsonb not null default '{}'::jsonb check (
        jsonb_typeof(preferences) = 'object'
        and octet_length(preferences::text) <= 512
        and preferences - 'theme' - 'resolution' = '{}'::jsonb
        and (not (preferences ? 'theme') or preferences->'theme' in ('"dark"','"light"','"system"'))
        and (not (preferences ? 'resolution') or preferences->'resolution' in ('480','720','1080','1440','2160'))
    ),
    updated_at timestamptz not null default now()
);
create function public.touch_preferences() returns trigger language plpgsql
security invoker set search_path = '' as $$
begin
    new.updated_at = now();
    return new;
end $$;
revoke all on function public.touch_preferences() from public, anon, authenticated;
create trigger touch_preferences before update on public.user_preferences
for each row execute function public.touch_preferences();
alter table public.user_preferences enable row level security;
revoke all on public.user_preferences from public, anon, authenticated;
grant select, delete, insert(user_id, preferences, schema_version), update(preferences)
on public.user_preferences to authenticated;
create policy own_read on public.user_preferences for select to authenticated
using ((select auth.uid()) = user_id);
create policy own_add on public.user_preferences for insert to authenticated
with check ((select auth.uid()) = user_id);
create policy own_edit on public.user_preferences for update to authenticated
using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy own_remove on public.user_preferences for delete to authenticated
using ((select auth.uid()) = user_id);
commit;

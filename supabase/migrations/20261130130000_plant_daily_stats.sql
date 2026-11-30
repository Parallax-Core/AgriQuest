-- Daily summary of one plant's sensor readings, for the app's statistics export.
-- Readings arrive every ~15 s, so the app asks for one row per day instead of downloading every reading.
-- The care ranges come from the app (CropProfile), so the "% in range" columns match what the player sees.
-- Only the plant's owner can read it (checked against auth.uid()).

create or replace function public.plant_daily_stats(
    p_plant_id uuid,
    p_from timestamptz,
    p_to timestamptz,
    p_tz text default 'UTC',
    p_soil_min real default 22, p_soil_max real default 30,
    p_temp_min real default 21, p_temp_max real default 28,
    p_humidity_min real default 50, p_humidity_max real default 70,
    p_light_min real default 10000
)
returns table (
    day date,
    readings bigint,
    soil_avg real, soil_min real, soil_max real, soil_in_range_pct real,
    temp_avg real, temp_min real, temp_max real, temp_in_range_pct real,
    humidity_avg real, humidity_min real, humidity_max real, humidity_in_range_pct real,
    light_avg real, light_max real, bright_light_pct real,
    water_level_avg real, water_level_min real
)
language plpgsql stable security definer set search_path = '' as $$
begin
    if auth.uid() is null then raise exception 'Login required' using errcode = '42501'; end if;
    if not exists (select 1 from public.plants where id = p_plant_id and owner_id = auth.uid()) then
        raise exception 'Plant not found' using errcode = 'P0002';
    end if;
    if p_to <= p_from or p_to - p_from > interval '400 days' then
        raise exception 'Choose a period of up to 400 days' using errcode = '22023';
    end if;
    return query
    select (r.recorded_at at time zone p_tz)::date as day,
        count(*) as readings,
        avg(r.soil_moisture)::real, min(r.soil_moisture), max(r.soil_moisture),
        (100.0 * count(*) filter (where r.soil_moisture between p_soil_min and p_soil_max)
            / nullif(count(r.soil_moisture), 0))::real,
        avg(r.air_temp)::real, min(r.air_temp), max(r.air_temp),
        (100.0 * count(*) filter (where r.air_temp between p_temp_min and p_temp_max)
            / nullif(count(r.air_temp), 0))::real,
        avg(r.humidity)::real, min(r.humidity), max(r.humidity),
        (100.0 * count(*) filter (where r.humidity between p_humidity_min and p_humidity_max)
            / nullif(count(r.humidity), 0))::real,
        avg(r.light_lux)::real, max(r.light_lux),
        (100.0 * count(*) filter (where r.light_lux >= p_light_min) / nullif(count(r.light_lux), 0))::real,
        avg(r.water_level_cm)::real, min(r.water_level_cm)
    from public.sensor_readings r
    where r.plant_id = p_plant_id and r.recorded_at >= p_from and r.recorded_at < p_to
    group by 1
    order by 1;
end; $$;
revoke all on function public.plant_daily_stats(uuid, timestamptz, timestamptz, text, real, real, real, real, real, real, real) from public, anon;
grant execute on function public.plant_daily_stats(uuid, timestamptz, timestamptz, text, real, real, real, real, real, real, real) to authenticated;

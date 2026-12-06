-- GTFS MPK Wrocław publishes separate stops for tram and bus poles that stand at exactly the
-- same coordinates (e.g. "Trzebnicka" 1647 tram + 640 bus). The API treats such poles as one stop.
--
-- stop_groups maps every stop to its group's canonical stop: the smallest active stop_id sharing
-- identical coordinates (falls back to the stop itself when no active member exists).
CREATE VIEW stop_groups AS
SELECT s.stop_id,
       coalesce(
               min(s.stop_id) FILTER (WHERE s.is_active) OVER (PARTITION BY s.stop_lat, s.stop_lon),
               s.stop_id
       ) AS canonical_stop_id
FROM stops s;

CREATE INDEX idx_stops_lat_lon ON stops (stop_lat, stop_lon);

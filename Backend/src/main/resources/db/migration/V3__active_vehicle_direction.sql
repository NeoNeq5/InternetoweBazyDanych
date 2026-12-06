-- Direction of travel along the line, derived from GPS movement projected onto route_shapes
-- (the MPK feed does not provide it). NULL until the vehicle has moved far enough to tell.
ALTER TABLE active_vehicles
    ADD COLUMN direction_id SMALLINT,
    ADD COLUMN headsign     TEXT;

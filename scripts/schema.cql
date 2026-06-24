-- Sensor Insights - Cassandra Schema
-- Query-driven data modeling for IoT time-series sensor readings.
-- Each table is shaped around a specific access pattern rather than
-- around normalized entity relationships.

CREATE KEYSPACE IF NOT EXISTS sensor_insights
    WITH replication = {
        'class': 'SimpleStrategy',
        'replication_factor': 1
    };

USE sensor_insights;

-- Table 1: readings_by_sensor
-- Query: "Give me all readings for a given sensor, newest first."
-- Partition key:  sensor_id          -> all readings for one sensor land in one partition
-- Clustering key: timestamp DESC     -> rows stored newest-first within the partition
CREATE TABLE IF NOT EXISTS readings_by_sensor (
    sensor_id   text,
    timestamp   timestamp,
    temperature double,
    humidity    double,
    pressure    double,
    location    text,
    PRIMARY KEY ((sensor_id), timestamp)
) WITH CLUSTERING ORDER BY (timestamp DESC);

-- Table 2: readings_by_location_hour
-- Query: "Give me every reading at a given location within a specific hour."
-- Partition key:  (location, date_hour) -> one partition per location-hour pair
-- Clustering key: timestamp             -> readings ordered by time within that hour
-- date_hour is a string of the form 'yyyy-MM-dd HH:00' so the partition is
-- naturally bounded to at most one hour of readings per location.
CREATE TABLE IF NOT EXISTS readings_by_location_hour (
    location    text,
    date_hour   text,
    timestamp   timestamp,
    sensor_id   text,
    temperature double,
    humidity    double,
    pressure    double,
    PRIMARY KEY ((location, date_hour), timestamp)
) WITH CLUSTERING ORDER BY (timestamp ASC);

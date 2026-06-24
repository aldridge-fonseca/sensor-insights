package com.sensor.insights;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.cql.PreparedStatement;
import com.datastax.oss.driver.api.core.cql.ResultSet;
import com.datastax.oss.driver.api.core.cql.Row;
import com.sensor.insights.model.SensorReading;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Read-side access patterns. Each method maps to one query that a
 * table was designed for. Because the tables are pre-shaped for these
 * queries, every lookup hits a single partition and returns rows in
 * storage order with no sorting or filtering at read time.
 */
public final class QueryService {

    private static final String NEWEST_N_BY_SENSOR = """
            SELECT sensor_id, timestamp, temperature, humidity, pressure, location
            FROM sensor_insights.readings_by_sensor
            WHERE sensor_id = ?
            LIMIT ?
            """;

    private static final String RANGE_BY_SENSOR = """
            SELECT sensor_id, timestamp, temperature, humidity, pressure, location
            FROM sensor_insights.readings_by_sensor
            WHERE sensor_id = ? AND timestamp >= ? AND timestamp <= ?
            """;

    private static final String BY_LOCATION_HOUR = """
            SELECT location, date_hour, timestamp, sensor_id, temperature, humidity, pressure
            FROM sensor_insights.readings_by_location_hour
            WHERE location = ? AND date_hour = ?
            """;

    private static final String COUNT_BY_SENSOR = """
            SELECT COUNT(*) FROM sensor_insights.readings_by_sensor WHERE sensor_id = ?
            """;

    private final CqlSession session;
    private final PreparedStatement stmtNewestN;
    private final PreparedStatement stmtRange;
    private final PreparedStatement stmtByLocationHour;
    private final PreparedStatement stmtCount;

    public QueryService(CqlSession session) {
        this.session = session;
        this.stmtNewestN = session.prepare(NEWEST_N_BY_SENSOR);
        this.stmtRange = session.prepare(RANGE_BY_SENSOR);
        this.stmtByLocationHour = session.prepare(BY_LOCATION_HOUR);
        this.stmtCount = session.prepare(COUNT_BY_SENSOR);
    }

    /**
     * Returns the newest N readings for a sensor. Because the table
     * uses timestamp DESC clustering, the first N rows in storage order
     * are already the newest.
     */
    public List<SensorReading> newestBySensor(String sensorId, int limit) {
        ResultSet rs = session.execute(stmtNewestN.bind()
                .setString(0, sensorId)
                .setInt(1, limit));
        return mapBySensor(rs);
    }

    /**
     * Returns all readings for a sensor within a time range [from, to].
     * The clustering key lets Cassandra slice the partition efficiently.
     */
    public List<SensorReading> rangeBySensor(String sensorId, Instant from, Instant to) {
        ResultSet rs = session.execute(stmtRange.bind()
                .setString(0, sensorId)
                .setInstant(1, from)
                .setInstant(2, to));
        return mapBySensor(rs);
    }

    /**
     * Returns every reading recorded at a location during a specific
     * hour. The (location, date_hour) partition key means this is a
     * single-partition lookup.
     */
    public List<SensorReading> byLocationHour(String location, String dateHour) {
        ResultSet rs = session.execute(stmtByLocationHour.bind()
                .setString(0, location)
                .setString(1, dateHour));
        List<SensorReading> results = new ArrayList<>();
        for (Row row : rs) {
            results.add(new SensorReading(
                    row.getString("sensor_id"),
                    row.getInstant("timestamp"),
                    row.getDouble("temperature"),
                    row.getDouble("humidity"),
                    row.getDouble("pressure"),
                    row.getString("location")));
        }
        return results;
    }

    /**
     * Returns the total number of readings stored for a sensor.
     */
    public long countBySensor(String sensorId) {
        ResultSet rs = session.execute(stmtCount.bind().setString(0, sensorId));
        Row row = rs.one();
        return row != null ? row.getLong(0) : 0L;
    }

    private List<SensorReading> mapBySensor(ResultSet rs) {
        List<SensorReading> results = new ArrayList<>();
        for (Row row : rs) {
            results.add(new SensorReading(
                    row.getString("sensor_id"),
                    row.getInstant("timestamp"),
                    row.getDouble("temperature"),
                    row.getDouble("humidity"),
                    row.getDouble("pressure"),
                    row.getString("location")));
        }
        return results;
    }
}

package com.sensor.insights;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.cql.PreparedStatement;
import com.sensor.insights.model.SensorReading;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Writes sensor readings to both denormalized tables in a single
 * coordinated write. This is the classic Cassandra "write-both, read-one"
 * pattern: the same logical reading is fanned out to every table that
 * serves a different query, so that reads never require a join or a
 * secondary index.
 */
public final class IngestService {

    private static final String INSERT_BY_SENSOR = """
            INSERT INTO sensor_insights.readings_by_sensor
                (sensor_id, timestamp, temperature, humidity, pressure, location)
            VALUES (?, ?, ?, ?, ?, ?)
            """;

    private static final String INSERT_BY_LOCATION_HOUR = """
            INSERT INTO sensor_insights.readings_by_location_hour
                (location, date_hour, timestamp, sensor_id, temperature, humidity, pressure)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """;

    private static final DateTimeFormatter HOUR_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:00").withZone(ZoneOffset.UTC);

    private final CqlSession session;
    private final PreparedStatement stmtBySensor;
    private final PreparedStatement stmtByLocationHour;

    public IngestService(CqlSession session) {
        this.session = session;
        this.stmtBySensor = session.prepare(INSERT_BY_SENSOR);
        this.stmtByLocationHour = session.prepare(INSERT_BY_LOCATION_HOUR);
    }

    /**
     * Writes a single reading to both tables.
     */
    public void ingest(SensorReading reading) {
        writeBySensor(reading);
        writeByLocationHour(reading);
    }

    /**
     * Writes a batch of readings to both tables. Each write is an
     * independent asynchronous-safe statement; we execute them
     * synchronously here for simplicity and determinism in the CLI.
     */
    public int ingestAll(List<SensorReading> readings) {
        int count = 0;
        for (SensorReading reading : readings) {
            writeBySensor(reading);
            writeByLocationHour(reading);
            count++;
        }
        return count;
    }

    private void writeBySensor(SensorReading r) {
        session.execute(stmtBySensor.bind()
                .setString(0, r.sensorId())
                .setInstant(1, r.timestamp())
                .setDouble(2, r.temperature())
                .setDouble(3, r.humidity())
                .setDouble(4, r.pressure())
                .setString(5, r.location()));
    }

    private void writeByLocationHour(SensorReading r) {
        String dateHour = HOUR_FMT.format(r.timestamp());
        session.execute(stmtByLocationHour.bind()
                .setString(0, r.location())
                .setString(1, dateHour)
                .setInstant(2, r.timestamp())
                .setString(3, r.sensorId())
                .setDouble(4, r.temperature())
                .setDouble(5, r.humidity())
                .setDouble(6, r.pressure()));
    }
}

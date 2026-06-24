package com.sensor.insights.model;

import java.time.Instant;
import java.util.Objects;

/**
 * A single IoT sensor reading.
 *
 * This is the raw measurement that gets denormalized into multiple
 * query-shaped tables. The same record is written to every table so
 * that each access pattern can be served by a single partition lookup.
 */
public final class SensorReading {

    private final String sensorId;
    private final Instant timestamp;
    private final double temperature;
    private final double humidity;
    private final double pressure;
    private final String location;

    public SensorReading(String sensorId, Instant timestamp,
                         double temperature, double humidity,
                         double pressure, String location) {
        this.sensorId = sensorId;
        this.timestamp = timestamp;
        this.temperature = temperature;
        this.humidity = humidity;
        this.pressure = pressure;
        this.location = location;
    }

    public String sensorId() {
        return sensorId;
    }

    public Instant timestamp() {
        return timestamp;
    }

    public double temperature() {
        return temperature;
    }

    public double humidity() {
        return humidity;
    }

    public double pressure() {
        return pressure;
    }

    public String location() {
        return location;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SensorReading that)) return false;
        return Objects.equals(sensorId, that.sensorId)
                && Objects.equals(timestamp, that.timestamp);
    }

    @Override
    public int hashCode() {
        return Objects.hash(sensorId, timestamp);
    }

    @Override
    public String toString() {
        return String.format(
                "Reading{sensor=%s, ts=%s, temp=%.1fC, hum=%.1f%%, pres=%.1fhPa, loc=%s}",
                sensorId, timestamp, temperature, humidity, pressure, location);
    }
}

package com.sensor.insights;

import com.sensor.insights.model.SensorReading;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Generates realistic synthetic time-series sensor readings.
 *
 * Produces data for a fixed set of sensors spread across locations,
 * with one reading per minute over a configurable number of hours.
 * Values follow smooth sinusoidal daily cycles with a little noise so
 * the output looks like real environmental data rather than random
 * numbers.
 */
public final class SyntheticDataGenerator {

    private static final String[] SENSOR_IDS = {
            "sensor-01", "sensor-02", "sensor-03", "sensor-04", "sensor-05"
    };

    private static final String[] LOCATIONS = {
            "rooftop", "basement", "warehouse-A", "warehouse-B", "greenhouse"
    };

    private static final int READINGS_PER_HOUR = 60; // one per minute

    private final Random random;

    public SyntheticDataGenerator() {
        this.random = new Random(42); // fixed seed for reproducible output
    }

    public SyntheticDataGenerator(long seed) {
        this.random = new Random(seed);
    }

    /**
     * Generates readings for all sensors over the given number of hours,
     * starting from the current time (truncated to the hour) and going
     * backwards. The backward direction keeps the newest readings at
     * "now", which is convenient for demo queries.
     */
    public List<SensorReading> generate(int hours) {
        List<SensorReading> readings = new ArrayList<>();
        Instant endHour = Instant.now().truncatedTo(ChronoUnit.HOURS);
        Instant start = endHour.minus(hours, ChronoUnit.HOURS);

        for (int sensorIdx = 0; sensorIdx < SENSOR_IDS.length; sensorIdx++) {
            String sensorId = SENSOR_IDS[sensorIdx];
            String location = LOCATIONS[sensorIdx];
            for (int minute = 0; minute < hours * READINGS_PER_HOUR; minute++) {
                Instant ts = start.plus(minute, ChronoUnit.MINUTES);
                readings.add(generateReading(sensorId, location, ts, minute));
            }
        }
        return readings;
    }

    private SensorReading generateReading(String sensorId, String location,
                                          Instant ts, int minuteOffset) {
        // Sinusoidal daily cycle: temperature peaks midday, humidity inversely.
        double dayFraction = (ts.getEpochSecond() % 86400) / 86400.0;
        double tempBase = 20.0 + 8.0 * Math.sin(2 * Math.PI * (dayFraction - 0.25));
        double humBase = 60.0 - 15.0 * Math.sin(2 * Math.PI * (dayFraction - 0.25));
        double presBase = 1013.0 + 5.0 * Math.sin(2 * Math.PI * dayFraction);

        double temperature = tempBase + noise(1.5);
        double humidity = clamp(humBase + noise(4.0), 0.0, 100.0);
        double pressure = presBase + noise(1.0);

        return new SensorReading(sensorId, ts, temperature, humidity, pressure, location);
    }

    private double noise(double amplitude) {
        return (random.nextDouble() - 0.5) * 2 * amplitude;
    }

    private double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    public static List<String> sensorIds() {
        return List.of(SENSOR_IDS);
    }

    public static List<String> locations() {
        return List.of(LOCATIONS);
    }
}

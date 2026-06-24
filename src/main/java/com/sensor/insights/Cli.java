package com.sensor.insights;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.CqlSessionBuilder;
import com.sensor.insights.model.SensorReading;

import java.net.InetSocketAddress;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Scanner;

/**
 * Command-line interface for Sensor Insights.
 *
 * Provides an interactive menu for initializing the schema, ingesting
 * synthetic data, and running the three core query patterns against
 * Cassandra. All session resources are managed with try-with-resources
 * so the driver connection is always closed cleanly on exit.
 */
public final class Cli {

    private static final String DEFAULT_CONTACT_POINT = "127.0.0.1";
    private static final int DEFAULT_PORT = 9042;
    private static final String DEFAULT_DATACENTER = "datacenter1";

    private static final DateTimeFormatter TS_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC);

    public static void main(String[] args) {
        String contactPoint = envOrDefault("CASSANDRA_CONTACT_POINT", DEFAULT_CONTACT_POINT);
        int port = Integer.parseInt(envOrDefault("CASSANDRA_PORT", String.valueOf(DEFAULT_PORT)));
        String datacenter = envOrDefault("CASSANDRA_LOCAL_DATACENTER", DEFAULT_DATACENTER);

        System.out.println("=== Sensor Insights ===");
        System.out.println("Contact point: " + contactPoint + ":" + port);
        System.out.println("Local DC:      " + datacenter);
        System.out.println();

        CqlSessionBuilder builder = CqlSession.builder()
                .addContactPoint(new InetSocketAddress(contactPoint, port))
                .withLocalDatacenter(datacenter);

        try (CqlSession session = builder.build();
             Scanner scanner = new Scanner(System.in)) {

            System.out.println("Connected to Cassandra cluster.");
            System.out.println();

            IngestService ingest = new IngestService(session);
            QueryService query = new QueryService(session);

            boolean running = true;
            while (running) {
                printMenu();
                String choice = scanner.nextLine().trim();
                System.out.println();
                try {
                    switch (choice) {
                        case "1" -> initSchema(session);
                        case "2" -> ingestData(scanner, ingest);
                        case "3" -> querySensor(scanner, query);
                        case "4" -> queryLocationHour(scanner, query);
                        case "5" -> countReadings(scanner, query);
                        case "6" -> rangeQuery(scanner, query);
                        case "0", "quit", "q" -> running = false;
                        default -> System.out.println("Unknown option: " + choice);
                    }
                } catch (Exception e) {
                    System.out.println("Error: " + e.getMessage());
                }
                System.out.println();
            }
            System.out.println("Goodbye.");

        } catch (Exception e) {
            System.err.println("Failed to connect to Cassandra: " + e.getMessage());
            System.err.println("Make sure Cassandra is running (docker compose up -d).");
            System.exit(1);
        }
    }

    private static void printMenu() {
        System.out.println("--- Menu ---");
        System.out.println("1) Initialize schema");
        System.out.println("2) Ingest sample data");
        System.out.println("3) Query sensor (newest N)");
        System.out.println("4) Query location + hour");
        System.out.println("5) Count readings for a sensor");
        System.out.println("6) Range query within a sensor");
        System.out.println("0) Quit");
        System.out.print("Choice: ");
    }

    private static void initSchema(CqlSession session) {
        SchemaInit.initialize(session);
    }

    private static void ingestData(Scanner scanner, IngestService ingest) {
        System.out.print("Hours of data to generate (default 24): ");
        String input = scanner.nextLine().trim();
        int hours = input.isEmpty() ? 24 : Integer.parseInt(input);

        System.out.println("Generating " + hours + "h of synthetic readings (5 sensors, 1 reading/min)...");
        SyntheticDataGenerator generator = new SyntheticDataGenerator();
        List<SensorReading> readings = generator.generate(hours);

        System.out.println("Writing " + readings.size() + " readings to both tables...");
        int written = ingest.ingestAll(readings);
        System.out.println("Done. " + written + " readings ingested into readings_by_sensor and readings_by_location_hour.");
    }

    private static void querySensor(Scanner scanner, QueryService query) {
        System.out.print("Sensor ID (e.g. sensor-01): ");
        String sensorId = scanner.nextLine().trim();
        System.out.print("Limit (default 10): ");
        String input = scanner.nextLine().trim();
        int limit = input.isEmpty() ? 10 : Integer.parseInt(input);

        List<SensorReading> results = query.newestBySensor(sensorId, limit);
        printSensorResults(results, limit, sensorId);
    }

    private static void queryLocationHour(Scanner scanner, QueryService query) {
        System.out.print("Location (e.g. rooftop): ");
        String location = scanner.nextLine().trim();
        System.out.print("Date-hour (yyyy-MM-dd HH:00, e.g. 2025-06-15 14:00): ");
        String dateHour = scanner.nextLine().trim();

        List<SensorReading> results = query.byLocationHour(location, dateHour);
        System.out.println();
        System.out.println("Readings at " + location + " for hour " + dateHour + ": " + results.size());
        printReadings(results);
    }

    private static void countReadings(Scanner scanner, QueryService query) {
        System.out.print("Sensor ID: ");
        String sensorId = scanner.nextLine().trim();
        long count = query.countBySensor(sensorId);
        System.out.println("Total readings for " + sensorId + ": " + count);
    }

    private static void rangeQuery(Scanner scanner, QueryService query) {
        System.out.print("Sensor ID: ");
        String sensorId = scanner.nextLine().trim();
        System.out.print("Start (yyyy-MM-dd HH:mm:ss, UTC): ");
        Instant from = Instant.from(TS_FMT.parse(scanner.nextLine().trim()));
        System.out.print("End   (yyyy-MM-dd HH:mm:ss, UTC): ");
        Instant to = Instant.from(TS_FMT.parse(scanner.nextLine().trim()));

        List<SensorReading> results = query.rangeBySensor(sensorId, from, to);
        System.out.println();
        System.out.println("Readings for " + sensorId + " in range: " + results.size());
        printReadings(results);
    }

    private static void printSensorResults(List<SensorReading> results, int limit, String sensorId) {
        System.out.println();
        System.out.println("Newest " + limit + " readings for " + sensorId + ": " + results.size() + " returned");
        printReadings(results);
    }

    private static void printReadings(List<SensorReading> readings) {
        if (readings.isEmpty()) {
            System.out.println("  (no rows)");
            return;
        }
        System.out.printf("  %-12s %-20s %8s %8s %10s %s%n",
                "sensor", "timestamp (UTC)", "temp(C)", "hum(%)", "pres(hPa)", "location");
        for (SensorReading r : readings) {
            System.out.printf("  %-12s %-20s %8.1f %8.1f %10.1f %s%n",
                    r.sensorId(),
                    TS_FMT.format(r.timestamp()),
                    r.temperature(),
                    r.humidity(),
                    r.pressure(),
                    r.location());
        }
    }

    private static String envOrDefault(String name, String defaultValue) {
        String value = System.getenv(name);
        return (value == null || value.isBlank()) ? defaultValue : value;
    }
}

package com.sensor.insights;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.cql.SimpleStatement;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Initializes the Cassandra schema by executing the CQL statements from
 * schema.cql on the classpath. The script is fully idempotent: every
 * CREATE statement uses IF NOT EXISTS, so running this multiple times
 * is safe and produces no errors.
 */
public final class SchemaInit {

    private static final String SCHEMA_RESOURCE = "schema.cql";

    private SchemaInit() {
    }

    /**
     * Loads schema.cql from the classpath, splits it into individual
     * statements, and executes each one against the connected session.
     */
    public static void initialize(CqlSession session) {
        List<String> statements = loadStatements();
        for (String cql : statements) {
            session.execute(SimpleStatement.builder(cql).build());
        }
        System.out.println("Schema initialized: " + statements.size() + " statements executed.");
        System.out.println("  Keyspace:  sensor_insights");
        System.out.println("  Tables:    readings_by_sensor, readings_by_location_hour");
    }

    /**
     * Reads the CQL resource, strips comments, and splits on semicolons
     * into individual executable statements.
     */
    private static List<String> loadStatements() {
        try (InputStream in = SchemaInit.class.getClassLoader().getResourceAsStream(SCHEMA_RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("Could not find " + SCHEMA_RESOURCE + " on classpath.");
            }
            String raw;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                raw = reader.lines().collect(Collectors.joining("\n"));
            }
            List<String> statements = new ArrayList<>();
            for (String block : raw.split(";")) {
                String stripped = stripComments(block).trim();
                if (!stripped.isEmpty()) {
                    statements.add(stripped);
                }
            }
            return statements;
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load " + SCHEMA_RESOURCE, e);
        }
    }

    /**
     * Removes single-line comments (lines starting with --) from a CQL block.
     */
    private static String stripComments(String block) {
        return block.lines()
                .filter(line -> !line.trim().startsWith("--"))
                .collect(Collectors.joining("\n"));
    }
}

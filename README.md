# Sensor Insights

A Cassandra time-series application that demonstrates query-driven data modeling: the same sensor reading is denormalized into two tables, each shaped around a different access pattern.

## Overview

Sensor Insights models IoT environmental readings (temperature, humidity, pressure) from sensors spread across multiple locations. The core lesson it demonstrates is Cassandra's central design principle: **you model your tables around your queries, not around normalized entity relationships.**

A single logical reading, `(sensor_id, timestamp, temperature, humidity, pressure, location)`, is written to two tables simultaneously:

- `readings_by_sensor` for "newest N readings for a given sensor"
- `readings_by_location_hour` for "all readings at a given location in a specific hour"

Neither query requires a secondary index, a join, or an ALLOW FILTERING scan. Each lookup hits exactly one partition and returns rows in storage order.

## Features

- Query-driven schema with two denormalized tables for the same logical data
- Composite partition key `(location, date_hour)` bounding partitions to one hour of data
- Clustering keys with explicit `CLUSTERING ORDER BY` (DESC for newest-first, ASC for chronological)
- Write-both, read-one ingestion pattern fanning one reading into both tables
- Synthetic data generator producing 5 sensors x 24 hours x 1 reading/minute (7,200 rows)
- Four single-partition read queries: newest-N by sensor, range slice within a sensor, full location-hour lookup, and per-sensor count
- Idempotent schema initialization from a classpath CQL script
- Interactive CLI with connection configuration via environment variables
- Proper resource cleanup with try-with-resources on the Cassandra driver session

## Tech Stack

| Component       | Choice                          |
|-----------------|---------------------------------|
| Language        | Java 17                         |
| Build           | Maven                           |
| Database        | Apache Cassandra 4.1            |
| Driver          | DataStax Java Driver 4.17.0     |
| Containerization| Docker Compose                  |
| Interface       | CLI (interactive menu)          |

## Architecture

![Architecture](docs/diagrams/architecture.svg)

The CLI is the entry point. It opens a single `CqlSession` against the Cassandra cluster and passes it to three services:

- **SchemaInit** loads `schema.cql` from the classpath and executes every statement. Idempotent via `IF NOT EXISTS`.
- **IngestService** prepares two `INSERT` statements (one per table) and writes each reading to both. This is the fan-out side of write-both, read-one.
- **QueryService** prepares four `SELECT` statements, each targeting a single partition. No sorting or filtering happens at read time because the clustering order is baked into the table definition.

## Data Model

![Data Model](docs/diagrams/data-model.svg)

Two tables, same data, different shapes:

**readings_by_sensor**

| Column      | Role           |
|-------------|----------------|
| sensor_id   | Partition key  |
| timestamp   | Clustering key (DESC) |
| temperature | Regular        |
| humidity    | Regular        |
| pressure    | Regular        |
| location    | Regular        |

**readings_by_location_hour**

| Column      | Role                          |
|-------------|-------------------------------|
| location    | Partition key (part 1)        |
| date_hour   | Partition key (part 2)        |
| timestamp   | Clustering key (ASC)          |
| sensor_id   | Regular                       |
| temperature | Regular                       |
| humidity    | Regular                       |
| pressure    | Regular                       |

## Query-Driven Design

![Query-Driven Design](docs/diagrams/query-driven.svg)

**Why two tables for the same data?** In a relational database you would store readings once and index by sensor or location. In Cassandra that approach fails because Cassandra does not support cross-partition joins and secondary indexes are inefficient for high-cardinality time-series lookups.

Instead, Cassandra asks you to identify your queries first, then create one table per query. Each table stores a copy of the data arranged so that the query it serves is a single-partition read with no post-processing.

The cost is duplicate writes: every reading is written twice. The benefit is that every read is O(rows returned) with no scanning, no sorting, and no filtering. For time-series workloads where writes are cheap and reads must be fast, this is the right trade-off.

## Partitioning and Clustering

![Partitioning](docs/diagrams/partitioning.svg)

**Partition key** determines which node and which on-disk partition stores a row. Cassandra hashes the partition key with Murmur3 and maps the hash to a position on the token ring. All rows sharing a partition key are stored together, sorted by their clustering key.

**Clustering key** determines row order *within* a partition. The `CLUSTERING ORDER BY` clause is enforced at table creation time and cannot be changed without recreating the table.

In `readings_by_sensor`, `sensor_id` is the partition key, so all readings for one sensor are co-located. `timestamp DESC` means the newest reading is the first row in the partition, making "newest N" a trivial LIMIT scan.

In `readings_by_location_hour`, `(location, date_hour)` is a composite partition key. This bounds each partition to at most one hour of readings for one location, keeping partitions small and evenly distributed. `timestamp ASC` keeps readings chronological within the hour.

## Getting Started

### Prerequisites

- Java 17
- Maven 3.8+
- Docker (for Cassandra)

### 1. Start Cassandra

```bash
docker compose up -d
```

Wait for Cassandra to accept connections (typically 20-30 seconds on first start):

```bash
docker compose logs -f cassandra
```

Look for "Starting listening for CQL clients" before continuing.

### 2. Build

```bash
mvn clean package
```

This produces a shaded jar with the Cassandra driver bundled:

```
target/sensor-insights-1.0.0.jar
```

### 3. Run

```bash
java -jar target/sensor-insights-1.0.0.jar
```

To point at a non-default Cassandra node:

```bash
CASSANDRA_CONTACT_POINT=10.0.0.5 java -jar target/sensor-insights-1.0.0.jar
```

Environment variables:

| Variable                       | Default     | Description                     |
|--------------------------------|-------------|---------------------------------|
| `CASSANDRA_CONTACT_POINT`      | `127.0.0.1` | Cluster contact point host      |
| `CASSANDRA_PORT`               | `9042`      | CQL native transport port        |
| `CASSANDRA_LOCAL_DATACENTER`   | `datacenter1` | Local DC for load balancing   |

## Usage

Start the CLI and follow the menu. A typical session:

```
=== Sensor Insights ===
Contact point: 127.0.0.1:9042
Local DC:      datacenter1

Connected to Cassandra cluster.

--- Menu ---
1) Initialize schema
2) Ingest sample data
3) Query sensor (newest N)
4) Query location + hour
5) Count readings for a sensor
6) Range query within a sensor
0) Quit
Choice: 1

Schema initialized: 4 statements executed.
  Keyspace:  sensor_insights
  Tables:    readings_by_sensor, readings_by_location_hour

Choice: 2

Hours of data to generate (default 24): 24
Generating 24h of synthetic readings (5 sensors, 1 reading/min)...
Writing 7200 readings to both tables...
Done. 7200 readings ingested into readings_by_sensor and readings_by_location_hour.

Choice: 3

Sensor ID (e.g. sensor-01): sensor-01
Limit (default 10): 5

Newest 5 readings for sensor-01: 5 returned
  sensor       timestamp (UTC)        temp(C)   hum(%)  pres(hPa) location
  sensor-01    2025-06-15 14:59:00       27.1     52.0     1015.3 rooftop
  sensor-01    2025-06-15 14:58:00       27.0     52.2     1015.2 rooftop
  sensor-01    2025-06-15 14:57:00       26.9     52.4     1015.1 rooftop
  sensor-01    2025-06-15 14:56:00       26.8     52.6     1015.0 rooftop
  sensor-01    2025-06-15 14:55:00       26.7     52.8     1014.9 rooftop

Choice: 4

Location (e.g. rooftop): rooftop
Date-hour (yyyy-MM-dd HH:00, e.g. 2025-06-15 14:00): 2025-06-15 14:00

Readings at rooftop for hour 2025-06-15 14:00: 60
  sensor       timestamp (UTC)        temp(C)   hum(%)  pres(hPa) location
  sensor-01    2025-06-15 14:00:00       26.3     53.5     1014.5 rooftop
  sensor-01    2025-06-15 14:01:00       26.4     53.3     1014.6 rooftop
  ...

Choice: 5

Sensor ID: sensor-01
Total readings for sensor-01: 1440

Choice: 0

Goodbye.
```

You can also run the schema directly with `cqlsh` if you prefer to inspect
the tables before running the app:

```bash
cqlsh 127.0.0.1 9042 -f scripts/schema.cql
```

## Project Structure

```
cassandra-timeseries/
├── docker-compose.yml              Cassandra 4.1 single-node cluster
├── pom.xml                         Maven build, driver 4.17.0, shaded jar
├── scripts/
│   └── schema.cql                  Keyspace + two table definitions
├── src/main/resources/
│   └── schema.cql                  Same schema on the classpath for SchemaInit
├── src/main/java/com/sensor/insights/
│   ├── Cli.java                    Interactive menu, session lifecycle
│   ├── SchemaInit.java             Idempotent CQL loader from classpath
│   ├── IngestService.java          Write-both fan-out into two tables
│   ├── QueryService.java           Single-partition read patterns
│   ├── SyntheticDataGenerator.java 5 sensors, sinusoidal daily cycles
│   └── model/
│       └── SensorReading.java      Immutable reading record
└── docs/diagrams/
    ├── architecture.svg            System architecture
    ├── data-model.svg              Two denormalized tables
    ├── query-driven.svg            One reading, two tables
    └── partitioning.svg            Token ring and clustering
```

## License

MIT, Copyright (c) 2025 Aldridge Fonseca. See [LICENSE](LICENSE).

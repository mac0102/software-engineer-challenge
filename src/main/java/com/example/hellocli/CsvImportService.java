package com.example.hellocli;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.time.Instant;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.commons.csv.CSVPrinter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class CsvImportService {

    private static final Logger log = LoggerFactory.getLogger(CsvImportService.class);
    private static final String TABLE_NAME = "advertising_performance";
    private static final String AGGREGATE_TABLE_NAME = "aggregate_data";
    private static final List<String> EXPECTED_HEADERS = List.of(
        "campaign_id",
        "date",
        "impressions",
        "clicks",
        "spend",
        "conversions"
    );

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final int batchSize;
    private final Path reportOutputDir;

    public CsvImportService(
        JdbcTemplate jdbcTemplate,
        PlatformTransactionManager transactionManager,
        @Value("${app.import.batch-size:10000}") int batchSize,
        @Value("${app.import.report-output-dir:reports}") String reportOutputDir
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.batchSize = batchSize;
        this.reportOutputDir = Paths.get(reportOutputDir);
    }

    public void importCsv(Path csvPath) {
        long startedAt = System.currentTimeMillis();
        long insertedRows = 0L;
        Instant startedAtInstant = Instant.now();

        log.info("Start reading CSV at {}", startedAtInstant);
        log.info("Start import CSV from {}", csvPath.toAbsolutePath());
        log.info("Configured import batch size: {}", batchSize);
        if (!Files.exists(csvPath)) {
            throw new IllegalArgumentException("CSV file not found: " + csvPath.toAbsolutePath());
        }

        try (BufferedReader reader = Files.newBufferedReader(csvPath, StandardCharsets.UTF_8);
             CSVParser parser = CSVFormat.DEFAULT.builder()
                 .setHeader()
                 .setSkipHeaderRecord(true)
                 .setTrim(true)
                 .setIgnoreSurroundingSpaces(true)
                 .build()
                 .parse(reader)) {

            validateHeaders(parser.getHeaderNames());
            createTableIfNeeded();
            createAggregateTableIfNeeded();
            beforeImport();

            String insertSql = buildInsertSql();
            List<Object[]> batch = new ArrayList<>(batchSize);
            long currentLine = 1L;
            long batchStartLine = 2L;

            for (CSVRecord record : parser) {
                currentLine = record.getRecordNumber() + 1;
                try {
                    Object[] rowValues = mapRecord(record);
                    batch.add(rowValues);
                } catch (Exception recordEx) {
                    log.error("Cannot parse CSV at line {}: {}", currentLine, recordEx.getMessage(), recordEx);
                    continue;
                }

                if (batch.size() == batchSize) {
                    try {
                        insertedRows += flushBatch(insertSql, batch);
                    } catch (Exception batchEx) {
                        log.error(
                            "Batch insert failed for csv lines {}-{}: {}",
                            batchStartLine,
                            currentLine,
                            batchEx.getMessage(),
                            batchEx
                        );
                    }
                    batch.clear();
                    batchStartLine = currentLine + 1;
                    log.info("Imported {} rows so far (latest csv line {})", insertedRows, currentLine);
                }
            }

            if (!batch.isEmpty()) {
                try {
                    insertedRows += flushBatch(insertSql, batch);
                } catch (Exception batchEx) {
                    log.error(
                        "Batch insert failed for csv lines {}-{}: {}",
                        batchStartLine,
                        currentLine,
                        batchEx.getMessage(),
                        batchEx
                    );
                }
                batch.clear();
            }
        } catch (IOException ioEx) {
            log.error("Cannot read CSV file {}", csvPath.toAbsolutePath(), ioEx);
            throw new IllegalStateException("Cannot read CSV file: " + csvPath.toAbsolutePath(), ioEx);
        } finally {
            afterImport();
        }

        long elapsedMs = System.currentTimeMillis() - startedAt;
        String elapsedReadable = formatElapsed(elapsedMs);
        log.info(
            "Import completed. startedAt={}, finishedAt={}, insertedRows={}, elapsedMs={}, elapsed={}",
            startedAtInstant,
            Instant.now(),
            insertedRows,
            elapsedMs,
            elapsedReadable
        );

        refreshAggregatePhase();
    }

    private Object[] mapRecord(CSVRecord record) {
        return new Object[] {
            asStringOrNull(readValue(record, 0)),
            asStringOrNull(readValue(record, 1)),
            asIntegerOrNull(readValue(record, 2), "impressions"),
            asIntegerOrNull(readValue(record, 3), "clicks"),
            asDoubleOrNull(readValue(record, 4), "spend"),
            asIntegerOrNull(readValue(record, 5), "conversions")
        };
    }

    private int flushBatch(String insertSql, List<Object[]> batch) {
        return transactionTemplate.execute(status -> {
            int[] results = jdbcTemplate.batchUpdate(insertSql, new BatchPreparedStatementSetter() {
                @Override
                public void setValues(java.sql.PreparedStatement ps, int i) throws java.sql.SQLException {
                    Object[] row = batch.get(i);
                    setNullableString(ps, 1, row[0]);
                    setNullableString(ps, 2, row[1]);
                    setNullableInteger(ps, 3, row[2]);
                    setNullableInteger(ps, 4, row[3]);
                    setNullableDouble(ps, 5, row[4]);
                    setNullableInteger(ps, 6, row[5]);
                }

                @Override
                public int getBatchSize() {
                    return batch.size();
                }
            });

            int sum = 0;
            for (int v : results) {
                if (v > 0) {
                    sum += v;
                } else {
                    sum += 1;
                }
            }
            return sum;
        });
    }

    private void validateHeaders(List<String> rawHeaders) {
        if (rawHeaders == null || rawHeaders.isEmpty()) {
            throw new IllegalArgumentException("CSV header is empty");
        }
        if (rawHeaders.size() != EXPECTED_HEADERS.size()) {
            throw new IllegalArgumentException(
                "CSV header size mismatch. expected=" + EXPECTED_HEADERS + ", actual=" + rawHeaders
            );
        }
        for (int i = 0; i < EXPECTED_HEADERS.size(); i++) {
            String expected = EXPECTED_HEADERS.get(i);
            String actual = rawHeaders.get(i) == null ? "" : rawHeaders.get(i).trim().toLowerCase();
            if (!expected.equals(actual)) {
                throw new IllegalArgumentException(
                    "CSV header mismatch at position " + (i + 1) + ". expected=" + expected + ", actual=" + rawHeaders.get(i)
                );
            }
        }
    }

    private void createTableIfNeeded() {
        jdbcTemplate.execute(
            "CREATE TABLE IF NOT EXISTS `advertising_performance` ("
                + "`id` BIGINT NOT NULL AUTO_INCREMENT,"
                + "`campaign_id` VARCHAR(100) NULL,"
                + "`date` VARCHAR(20) NULL,"
                + "`impressions` INT NULL,"
                + "`clicks` INT NULL,"
                + "`spend` DOUBLE NULL,"
                + "`conversions` INT NULL,"
                + "PRIMARY KEY (`id`)"
                + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
        );
    }

    private void createAggregateTableIfNeeded() {
        log.info("Processing aggregate step: creating table {} if not exists", AGGREGATE_TABLE_NAME);
        jdbcTemplate.execute(
            "CREATE TABLE IF NOT EXISTS `aggregate_data` ("
                + "`campaign_id` VARCHAR(100) NOT NULL,"
                + "`total_impressions` BIGINT NULL,"
                + "`total_clicks` BIGINT NULL,"
                + "`total_spend` DOUBLE NULL,"
                + "`total_conversions` BIGINT NULL,"
                + "`ctr` DOUBLE NULL,"
                + "`cpa` DOUBLE NULL,"
                + "PRIMARY KEY (`campaign_id`)"
                + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
        );
    }

    private String buildInsertSql() {
        return "INSERT INTO `" + TABLE_NAME + "` (`campaign_id`,`date`,`impressions`,`clicks`,`spend`,`conversions`) "
            + "VALUES (?,?,?,?,?,?)";
    }

    private void createPerformanceCampaignIndex() {
        log.info("Creating index on {}.campaign_id after full import", TABLE_NAME);
        try {
            jdbcTemplate.execute(
                "CREATE INDEX idx_advertising_performance_campaign_id ON `" + TABLE_NAME + "` (`campaign_id`)"
            );
        } catch (DataAccessException ex) {
            String message = ex.getMessage() == null ? "" : ex.getMessage();
            if (message.toLowerCase().contains("duplicate key name")) {
                log.info("Index idx_advertising_performance_campaign_id already exists, skip creating");
                return;
            }
            log.warn("Could not create campaign_id index: {}", message);
        }
    }

    // Read from advertising_performance and aggregate into aggregate_data using one SQL insert.
    private void buildAggregateDataFromPerformance() {
        log.info("Processing aggregate step: truncating table {}", AGGREGATE_TABLE_NAME);
        jdbcTemplate.execute("TRUNCATE TABLE `" + AGGREGATE_TABLE_NAME + "`");
        log.info("Processing aggregate step: inserting aggregated data into {}", AGGREGATE_TABLE_NAME);
        jdbcTemplate.execute(
            "INSERT INTO `" + AGGREGATE_TABLE_NAME + "` "
                + "(`campaign_id`,`total_impressions`,`total_clicks`,`total_spend`,`total_conversions`,`ctr`,`cpa`) "
                + "SELECT "
                + "ap.`campaign_id` AS campaign_id, "
                + "SUM(ap.`impressions`) AS total_impressions, "
                + "SUM(ap.`clicks`) AS total_clicks, "
                + "SUM(ap.`spend`) AS total_spend, "
                + "SUM(ap.`conversions`) AS total_conversions, "
                + "CASE "
                + "WHEN SUM(ap.`impressions`) = 0 THEN NULL "
                + "ELSE SUM(ap.`clicks`) / SUM(ap.`impressions`) "
                + "END AS ctr, "
                + "CASE "
                + "WHEN SUM(ap.`conversions`) = 0 THEN NULL "
                + "ELSE SUM(ap.`spend`) / SUM(ap.`conversions`) "
                + "END AS cpa "
                + "FROM `" + TABLE_NAME + "` ap "
                + "GROUP BY ap.`campaign_id`"
        );
        log.info("Aggregate table {} has been refreshed from {}", AGGREGATE_TABLE_NAME, TABLE_NAME);
    }

    private void refreshAggregatePhase() {
        try {
            createAggregateTableIfNeeded();
            createPerformanceCampaignIndex();
            transactionTemplate.executeWithoutResult(status -> buildAggregateDataFromPerformance());
            exportTop10Reports();
        } catch (Exception ex) {
            log.error("Aggregate phase failed: {}", ex.getMessage(), ex);
        }
    }

    private void exportTop10Reports() {
        exportTop10Ctr();
        exportTop10Cpa();
    }

    private void exportTop10Ctr() {
        Path output = reportOutputDir.resolve("top10_ctr.csv");
        List<AggregateRow> rows = jdbcTemplate.query(
            "SELECT `campaign_id`,`total_impressions`,`total_clicks`,`total_spend`,`total_conversions`,`ctr`,`cpa` "
                + "FROM `" + AGGREGATE_TABLE_NAME + "` "
                + "WHERE `ctr` IS NOT NULL "
                + "ORDER BY `ctr` DESC "
                + "LIMIT 10",
            (rs, rowNum) -> new AggregateRow(
                rs.getString("campaign_id"),
                rs.getLong("total_impressions"),
                rs.getLong("total_clicks"),
                rs.getDouble("total_spend"),
                rs.getLong("total_conversions"),
                rs.getDouble("ctr"),
                rs.getDouble("cpa")
            )
        );
        writeAggregateCsv(output, rows);
        log.info("Exported top 10 CTR file at {}", output.toAbsolutePath());
    }

    private void exportTop10Cpa() {
        Path output = reportOutputDir.resolve("top10_cpa.csv");
        List<AggregateRow> rows = jdbcTemplate.query(
            "SELECT `campaign_id`,`total_impressions`,`total_clicks`,`total_spend`,`total_conversions`,`ctr`,`cpa` "
                + "FROM `" + AGGREGATE_TABLE_NAME + "` "
                + "WHERE `cpa` IS NOT NULL "
                + "ORDER BY `cpa` ASC "
                + "LIMIT 10",
            (rs, rowNum) -> new AggregateRow(
                rs.getString("campaign_id"),
                rs.getLong("total_impressions"),
                rs.getLong("total_clicks"),
                rs.getDouble("total_spend"),
                rs.getLong("total_conversions"),
                rs.getDouble("ctr"),
                rs.getDouble("cpa")
            )
        );
        writeAggregateCsv(output, rows);
        log.info("Exported top 10 CPA file at {}", output.toAbsolutePath());
    }

    private void writeAggregateCsv(Path outputFile, List<AggregateRow> rows) {
        try {
            Files.createDirectories(outputFile.toAbsolutePath().getParent());
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot create report directory for: " + outputFile.toAbsolutePath(), ex);
        }

        try (BufferedWriter writer = Files.newBufferedWriter(outputFile, StandardCharsets.UTF_8);
             CSVPrinter printer = new CSVPrinter(
                 writer,
                 CSVFormat.DEFAULT.builder()
                     .setHeader(
                         "campaign_id",
                         "total_impressions",
                         "total_clicks",
                         "total_spend",
                         "total_conversions",
                         "ctr",
                         "cpa"
                     )
                     .build()
             )) {
            for (AggregateRow row : rows) {
                printer.printRecord(
                    row.campaignId(),
                    row.totalImpressions(),
                    row.totalClicks(),
                    row.totalSpend(),
                    row.totalConversions(),
                    row.ctr(),
                    row.cpa()
                );
            }
            printer.flush();
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot write report file: " + outputFile.toAbsolutePath(), ex);
        }
    }

    private record AggregateRow(
        String campaignId,
        long totalImpressions,
        long totalClicks,
        double totalSpend,
        long totalConversions,
        double ctr,
        double cpa
    ) {
    }

    private void beforeImport() {
        jdbcTemplate.execute("SET SESSION foreign_key_checks = 0");
        jdbcTemplate.execute("SET SESSION unique_checks = 0");
        try {
            jdbcTemplate.execute("ALTER TABLE `" + TABLE_NAME + "` DISABLE KEYS");
        } catch (Exception ex) {
            log.warn("DISABLE KEYS skipped (table engine may not support it): {}", ex.getMessage());
        }
    }

    private void afterImport() {
        try {
            jdbcTemplate.execute("ALTER TABLE `" + TABLE_NAME + "` ENABLE KEYS");
        } catch (Exception ex) {
            log.warn("ENABLE KEYS skipped (table engine may not support it): {}", ex.getMessage());
        }
        try {
            jdbcTemplate.execute("SET SESSION unique_checks = 1");
            jdbcTemplate.execute("SET SESSION foreign_key_checks = 1");
        } catch (Exception ex) {
            log.warn("Could not restore MySQL session checks: {}", ex.getMessage());
        }
    }

    private String readValue(CSVRecord record, int idx) {
        if (idx >= record.size()) {
            return null;
        }
        return record.get(idx);
    }

    private String asStringOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value;
    }

    private Integer asIntegerOrNull(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid integer for " + fieldName + ": " + value, ex);
        }
    }

    private Double asDoubleOrNull(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Double.valueOf(value);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid float for " + fieldName + ": " + value, ex);
        }
    }

    private void setNullableString(java.sql.PreparedStatement ps, int idx, Object value) throws java.sql.SQLException {
        if (value == null) {
            ps.setNull(idx, Types.VARCHAR);
            return;
        }
        ps.setString(idx, value.toString());
    }

    private void setNullableInteger(java.sql.PreparedStatement ps, int idx, Object value) throws java.sql.SQLException {
        if (value == null) {
            ps.setNull(idx, Types.INTEGER);
            return;
        }
        ps.setInt(idx, (Integer) value);
    }

    private void setNullableDouble(java.sql.PreparedStatement ps, int idx, Object value) throws java.sql.SQLException {
        if (value == null) {
            ps.setNull(idx, Types.DOUBLE);
            return;
        }
        ps.setDouble(idx, (Double) value);
    }

    private String formatElapsed(long elapsedMs) {
        long minutes = elapsedMs / 60000;
        long seconds = (elapsedMs % 60000) / 1000;
        long millis = elapsedMs % 1000;
        return String.format("%dm %d.%03ds", minutes, seconds, millis);
    }
}

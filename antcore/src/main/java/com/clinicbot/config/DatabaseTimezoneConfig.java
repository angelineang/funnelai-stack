package com.clinicbot.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;

/**
 * Timezone contract, no double shift:
 * - Instant columns store UTC (hibernate.jdbc.time_zone=UTC), existing rows unchanged.
 * - JVM/container and database session display use Asia/Kuala_Lumpur, so a chat
 *   sent 01:38 MYT shows 01:38 in DB clients instead of 17:37 UTC.
 * Setting the database timezone only changes display/session defaults for
 * timestamptz and now(); it does not rewrite stored values.
 */
@Configuration
public class DatabaseTimezoneConfig {

    private static final Logger log = LoggerFactory.getLogger(DatabaseTimezoneConfig.class);

    @Bean
    public ApplicationRunner databaseTimezoneRunner(DataSource dataSource) {
        return args -> {
            try (Connection connection = dataSource.getConnection();
                 Statement statement = connection.createStatement()) {
                String product = connection.getMetaData().getDatabaseProductName();
                if (product != null && product.toLowerCase().contains("postgres")) {
                    String db = connection.getCatalog();
                    if (db != null && db.matches("[A-Za-z0-9_]+")) {
                        statement.execute("ALTER DATABASE \"" + db
                                + "\" SET timezone TO 'Asia/Kuala_Lumpur'");
                    }
                    statement.execute("SET timezone TO 'Asia/Kuala_Lumpur'");
                    log.info("database timezone set to Asia/Kuala_Lumpur (storage stays UTC instant)");
                }
            } catch (Exception ex) {
                // Display-only setting: never block boot if the app user lacks rights.
                log.warn("could not set database timezone: {}", ex.getMessage());
            }
        };
    }
}

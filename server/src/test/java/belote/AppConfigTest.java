package belote;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

import belote.adapters.sqlite.SqliteStore;
import belote.app.store.Snapshot;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

class AppConfigTest {

    @TempDir
    Path dir;

    @Test
    void startupPurgesEverySnapshotAndLogsTheCount() {
        Path db = dir.resolve("belote.db");
        try (SqliteStore seeded = new SqliteStore(db)) {
            seeded.save(new Snapshot("t-1", 3, 1, "{\"secret\":\"token\"}"), List.of());
            seeded.save(new Snapshot("t-2", 5, 1, "{\"secret\":\"token\"}"), List.of());
        }

        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        Logger logger = (Logger) LoggerFactory.getLogger(AppConfig.class);
        logger.addAppender(logs);
        try (SqliteStore store = new AppConfig().sqliteStore(db.toString())) {
            assertThat(store.loadAll(Set.of(1)).snapshots()).isEmpty();
        } finally {
            logger.detachAppender(logs);
        }

        ILoggingEvent loaded = logs.list.stream().filter(e -> e.getMessage().equals("snapshots loaded"))
                .findFirst().orElseThrow();
        assertThat(loaded.getKeyValuePairs()).anySatisfy(kv -> {
            assertThat(kv.key).isEqualTo("purged");
            assertThat(kv.value).isEqualTo(2);
        });
        assertThat(loaded.getKeyValuePairs()).anySatisfy(kv -> {
            assertThat(kv.key).isEqualTo("kept");
            assertThat(kv.value).isEqualTo(0);
        });
    }
}

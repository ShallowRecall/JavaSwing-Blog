package com.zyproject.db;

import com.zyproject.TestDatabase;
import com.zyproject.domain.Category;
import com.zyproject.domain.Role;
import com.zyproject.domain.Tag;
import com.zyproject.domain.User;
import com.zyproject.repository.UserRepository;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class FlywayMigrationIT {
    private final DataSource dataSource = TestDatabase.dataSource();

    @Test
    void migrationFromTheEmptyDatabaseLeftEveryScriptAppliedSuccessfully() {
        Flyway flyway = flyway();

        MigrationInfo[] applied = flyway.info().applied();

        assertTrue(applied.length > 0);
        for (MigrationInfo migration : applied) {
            assertEquals(MigrationState.SUCCESS, migration.getState(), migration.getScript());
        }
        assertEquals(MigrationState.SUCCESS, flyway.info().current().getState());
        assertEquals(0, flyway.info().pending().length);
        assertTrue(flyway.validateWithResult().validationSuccessful);
    }

    @Test
    void migratingAgainLeavesTheSchemaHistoryUntouched() throws SQLException {
        List<String> historyBefore = history();

        assertDoesNotThrow(() -> Database.migrate(dataSource));

        assertEquals(historyBefore, history());
    }

    @Test
    void seededRolesAllowAUserForEachOfThem() {
        UserRepository users = TestDatabase.users();

        for (Role role : Role.values()) {
            String username = "seeded-" + role.name().toLowerCase(Locale.ROOT) + "-" + UUID.randomUUID();

            User created = users.create(username, "any-hash", role);

            assertTrue(created.id() > 0, role.name());
            assertEquals(EnumSet.of(role), created.roles(), role.name());
            assertEquals(created, users.findByUsername(username).orElseThrow(), role.name());
        }
    }

    @Test
    void seededCategoriesAndTagsAreListedByTheRepositories() {
        Map<String, String> categoryAliases = TestDatabase.categories().findAll().stream()
                .collect(Collectors.toMap(Category::name, Category::alias));
        Map<String, String> tagAliases = TestDatabase.tags().findAll().stream()
                .collect(Collectors.toMap(Tag::name, Tag::alias));

        assertEquals("学习", categoryAliases.get("学习笔记"));
        assertEquals("日常", categoryAliases.get("日常分享"));
        assertEquals("java", tagAliases.get("Java"));
        assertEquals("life", tagAliases.get("生活"));
    }

    private Flyway flyway() {
        return Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load();
    }

    private List<String> history() throws SQLException {
        List<String> rows = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("select version, script, checksum, success "
                     + "from flyway_schema_history order by installed_rank");
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                rows.add(resultSet.getString("version") + " " + resultSet.getString("script") + " "
                        + resultSet.getString("checksum") + " " + resultSet.getBoolean("success"));
            }
        }
        return rows;
    }
}

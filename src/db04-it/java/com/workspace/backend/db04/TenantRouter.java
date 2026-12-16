package com.workspace.backend.db04;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.Objects;
import java.util.function.Supplier;
import org.springframework.jdbc.datasource.AbstractDataSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

final class TenantRouter extends AbstractDataSource implements AutoCloseable {
    static final String TARGET = "jdbc:postgresql://127.0.0.1:55432/enterprise_ai_db04_it";
    private final EnumMap<TrustedActor, HikariDataSource> pools = new EnumMap<>(TrustedActor.class);
    private final ThreadLocal<TrustedActor> route = new ThreadLocal<>();

    // 只允许本轮隔离库，每个真实登录独占一个连接池。
    TenantRouter(String url) {
        if (!TARGET.equals(url)) throw new IllegalArgumentException("DB04 target denied");
        try {
            for (var actor : java.util.List.of(TrustedActor.A, TrustedActor.B)) {
                var config = new HikariConfig();
                config.setJdbcUrl(url);
                config.setUsername(actor.login);
                config.setPassword(Objects.requireNonNull(System.getenv("DB04_" + actor), "missing DB04 credential"));
                config.setMaximumPoolSize(2);
                config.setMinimumIdle(0);
                config.setConnectionTimeout(3000);
                config.addDataSourceProperty("connectTimeout", "3");
                config.addDataSourceProperty("socketTimeout", "20");
                config.addDataSourceProperty("options", "-c lock_timeout=8000 -c statement_timeout=12000");
                var pool = new HikariDataSource(config);
                pools.put(actor, pool);
                try (var connection = pool.getConnection()) {
                    verify(connection, actor);
                }
            }
        } catch (SQLException | RuntimeException failure) {
            close();
            throw new IllegalStateException("DB04 startup rejected", failure);
        }
    }

    <T> T scoped(TrustedActor actor, Supplier<T> work) {
        if (route.get() != null || TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("nested tenant scope");
        }
        route.set(Objects.requireNonNull(actor));
        try {
            return work.get();
        } finally {
            route.remove();
        }
    }

    @Override
    public Connection getConnection() throws SQLException {
        var actor = route.get();
        if (actor == null) throw new SQLException("missing tenant", "28000");
        var pool = pools.get(actor == TrustedActor.SUPERVISOR ? TrustedActor.A : actor);
        var connection = pool.getConnection();
        try {
            verify(connection, actor);
            return connection;
        } catch (SQLException failure) {
            pool.evictConnection(connection);
            connection.close();
            throw failure;
        }
    }

    private static void verify(Connection connection, TrustedActor actor) throws SQLException {
        try (var check = connection.prepareStatement("""
                SELECT current_database()='enterprise_ai_db04_it' AND inet_server_port()=55432
                   AND inet_server_addr()='127.0.0.1' AND session_user=? AND current_user=session_user
                   AND pg_has_role(current_user,'eda_runtime','USAGE')
                   AND NOT (rolsuper OR rolbypassrls OR rolcreatedb OR rolcreaterole OR rolreplication)
                   AND NOT has_schema_privilege('desk','CREATE')
                   AND NOT has_database_privilege(current_database(),'CREATE')
                   AND NOT pg_has_role(current_user,'eda_owner','MEMBER')
                   AND NOT pg_has_role(current_user,'eda_guard','MEMBER')
                   AND coalesce(current_setting('eda.org',true),'')=''
                   AND row_security_active('desk.draft_versions') AND row_security_active('desk.review_records')
                   AND row_security_active('desk.tickets') AND row_security_active('desk.ticket_versions')
                FROM pg_roles WHERE rolname=current_user
                """)) {
            check.setString(1, actor.login);
            try (var result = check.executeQuery()) {
                if (!result.next() || !result.getBoolean(1)) throw new SQLException("unsafe session", "28000");
            }
        }
    }

    @Override
    public Connection getConnection(String user, String password) throws SQLException {
        throw new SQLException("credential override denied", "28000");
    }

    @Override
    public void close() {
        pools.values().forEach(HikariDataSource::close);
    }
}

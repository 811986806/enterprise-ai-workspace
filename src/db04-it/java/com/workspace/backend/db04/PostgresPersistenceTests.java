package com.workspace.backend.db04;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.workspace.backend.db04.mapper.MemberMapper;
import com.workspace.backend.db04.mapper.TicketMapper;
import com.workspace.backend.db04.mapper.TicketVersionMapper;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.*;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import static com.workspace.backend.db04.TrustedActor.*;
import static com.workspace.backend.db04.TicketApplicationService.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes = PersistenceConfig.class, webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("db04-it")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PostgresPersistenceTests {
    @Autowired TenantRouter router;
    @Autowired JdbcTransactionManager manager;
    @Autowired SqlSessionFactory factory;
    @Autowired TicketApplicationService service;
    @Autowired TicketRepository repository;
    @Autowired MemberMapper members;
    @Autowired TicketMapper tickets;
    @Autowired TicketVersionMapper versions;

    private final String run = UUID.randomUUID().toString();
    private final String text = "合成工单 ' ? 中文 09:00";
    private UUID id;
    private JdbcTemplate jdbc;
    private boolean proceed = true;

    @BeforeEach
    void guard() {
        Assumptions.assumeTrue(proceed, "stop after prior failure");
        proceed = false;
        jdbc = new JdbcTemplate(router);
    }

    @org.junit.jupiter.api.extension.RegisterExtension
    final org.junit.jupiter.api.extension.TestWatcher evidence = new org.junit.jupiter.api.extension.TestWatcher() {
        @Override
        public void testSuccessful(org.junit.jupiter.api.extension.ExtensionContext context) {
            proceed = true;
            System.out.println(context.getRequiredTestMethod().getName() + " PASS");
        }
    };

    private <T> T tx(TrustedActor who, Supplier<T> work) {
        return router.scoped(who, () -> new TransactionTemplate(manager).execute(status -> {
            repository.lockActor(who);
            return work.get();
        }));
    }

    private int pid() {
        return jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
    }

    private int roots(String number) {
        return jdbc.queryForObject("SELECT count(*) FROM desk.tickets WHERE org_id=? AND ticket_no=?",
                Integer.class, A.org, number);
    }

    private void denied(String state, String reason, Runnable attempt) {
        var failure = assertThrows(RuntimeException.class, attempt::run);
        assertInstanceOf(PSQLException.class, failureRoot(failure));
        var error = (PSQLException) failureRoot(failure);
        assertEquals(state, error.getSQLState());
        assertTrue(error.getServerErrorMessage().getMessage().contains(reason), error::getMessage);
        System.out.println("expected SQLSTATE=" + state + " object=" + reason);
    }

    private Throwable failureRoot(Throwable error) {
        while (error.getCause() != null) error = error.getCause();
        return error;
    }

    private void rejectSql(String reason, String sql, Object... values) {
        denied("42501", reason, () -> tx(A, () -> {
            jdbc.update(sql, values);
            return fail("unexpected write privilege");
        }));
    }

    @Test @Order(1)
    void IT01_context() {
        assertInstanceOf(MybatisConfiguration.class, factory.getConfiguration());
        assertSame(router, manager.getDataSource());
        assertSame(router, factory.getConfiguration().getEnvironment().getDataSource());
    }

    @Test @Order(2)
    void IT02_logins() {
        for (var actor : values()) {
            var result = router.scoped(actor, () -> jdbc.queryForObject("""
                    SELECT current_database() || '/' || inet_server_port() || '/' ||
                           session_user || '/' || current_user
                    """, String.class));
            assertEquals("enterprise_ai_db04_it/55432/" + actor.login + "/" + actor.login, result);
            System.out.println(result);
        }
    }

    @Test @Order(3)
    void IT03_statements() {
        var config = factory.getConfiguration();
        for (var type : new Class<?>[]{MemberMapper.class, TicketMapper.class, TicketVersionMapper.class, com.workspace.backend.db04.mapper.DraftMapper.class}) {
            assertTrue(config.hasMapper(type));
            for (var method : type.getDeclaredMethods()) {
                assertTrue(config.getMappedStatement(type.getName() + "." + method.getName())
                        .getResource().contains(type.getSimpleName() + ".xml"));
            }
        }
    }

    @Test @Order(4)
    void IT05_atomicCreate() {
        id = service.create(A, new CreateTicketCommand(run, text, "first"));
        assertEquals(7, id.version());
        System.out.println("run=" + run + " ticket=" + id);
        tx(A, () -> {
            assertEquals(1, roots(run));
            assertEquals(1, versions.history(A.org, id).size());
            return null;
        });
    }

    @Test @Order(5)
    void IT04_mapping() {
        tx(A, () -> {
            var root = tickets.find(A.org, id);
            var v = versions.history(A.org, id).getFirst();
            assertEquals(id, root.id());
            assertEquals(A.org, root.org());
            assertEquals(1, root.firstRev());
            assertEquals(0L, root.lockRev());
            assertEquals(run, root.number());
            assertEquals(A.org, v.org());
            assertEquals(id, v.id());
            assertEquals(1, v.revision());
            assertEquals(1, v.sourceRevision());
            assertEquals("open", v.state());
            assertEquals(text, v.message());
            assertEquals("first", v.reason());
            assertEquals(UUID.fromString("10000000-0000-4000-8000-000000000401"), v.actor());
            assertEquals(root.createdAt().toInstant(), v.createdAt().toInstant());
            assertNull(v.customer());
            assertNull(v.orderClaim());
            assertNull(v.site());
            assertNull(v.model());
            assertNull(v.assignee());
            return null;
        });
    }

    @Test @Order(6)
    void IT06_readBack() {
        var view = service.history(A, id).orElseThrow();
        assertEquals(run, view.number());
        assertEquals(1, view.history().size());
        assertEquals(text, view.history().getFirst().message());
    }

    @Test @Order(7)
    void IT07_rollback() {
        var number = run + "-rollback";
        denied("23514", "ticket_versions_check",
                () -> service.create(A, new CreateTicketCommand(number, " ", "invalid")));
        assertEquals(0, (int) tx(A, () -> roots(number)));
        denied("23503", "tickets_org_id_ticket_id_first_rev_fkey",
                () -> tx(A, () -> tickets.create(A.org, number)));
        assertEquals(0, (int) tx(A, () -> roots(number)));
    }

    @Test @Order(8)
    void IT08_identityLock() {
        assertTrue(tx(A, () -> members.lock(A.org, members.resolve(A.org,A.subject).id())));
        denied("42501", "identity denied", () -> tx(A, () -> members.lock(A.org, B.org)));
    }

    @Test @Order(9)
    void IT09_isolation() {
        assertTrue(service.history(B, id).isEmpty());
        tx(B, () -> {
            members.bind(A.org.toString());
            assertNull(tickets.find(A.org, id));
            assertTrue(versions.history(A.org, id).isEmpty());
            return null;
        });
    }

    @Test @Order(10)
    void IT10_crossInsert() {
        rejectSql("row-level security", "INSERT INTO desk.tickets(org_id,ticket_no) VALUES (?,?)",
                B.org, run + "-cross");
    }

    @Test @Order(11)
    void IT11_update() {
        rejectSql("permission denied for table ticket_versions",
                "UPDATE desk.ticket_versions SET reason='bad' WHERE org_id=? AND ticket_id=?", A.org,id);
    }

    @Test @Order(12)
    void IT12_delete() {
        rejectSql("permission denied for table ticket_versions",
                "DELETE FROM desk.ticket_versions WHERE org_id=? AND ticket_id=?", A.org,id);
        assertEquals(text, service.history(A,id).orElseThrow().history().getFirst().message());
    }

    @Test @Order(13)
    void IT13_schema() {
        rejectSql("permission denied for schema desk", "CREATE TABLE desk.forbidden_db04(id int)");
    }

    @Test @Order(14)
    void IT16_reuse() {
        int a = tx(A, this::pid);
        int b = tx(B, this::pid);
        assertNotEquals(a,b);
        denied("42501", "identity denied", () -> tx(A, () -> members.lock(A.org,B.org)));
        for (var actor : new TrustedActor[]{A,B,A,B}) {
            router.scoped(actor, () -> {
                assertEquals(actor == A ? a : b, pid());
                assertEquals("", jdbc.queryForObject("SELECT coalesce(current_setting('eda.org',true),'')",String.class));
                assertEquals(actor.login,jdbc.queryForObject("SELECT session_user",String.class));
                return null;
            });
        }
        assertTrue(service.history(B,id).isEmpty());
        System.out.println("reuse A=" + a + " B=" + b);
    }

    @Test @Order(15)
    void IT17_binding() {
        tx(A, () -> {
            assertEquals(pid(), members.backendPid());
            assertThrows(IllegalStateException.class, () -> service.history(B,id));
            assertEquals(pid(), members.backendPid());
            System.out.println("JDBC/Mapper PID=" + pid());
            return null;
        });
    }

    @Test @Order(16)
    void IT18_wrongTarget() {
        for (String url : new String[]{TenantRouter.TARGET.replace("55432","5432"),
                TenantRouter.TARGET.replace("db04_it","dev"), TenantRouter.TARGET+"?user=postgres"}) {
            assertThrows(IllegalArgumentException.class, () -> new TenantRouter(url));
        }
        assertEquals("28000", assertThrows(SQLException.class, router::getConnection).getSQLState());
    }

    @Test @Order(17)
    void IT15_disableRace() {
        tx(A, () -> {
            // 仅通知外部夹具开始停用，身份行锁由数据库函数持有。
            jdbc.execute("SELECT pg_advisory_xact_lock(404,15)");
            long deadline = System.nanoTime() + 8_000_000_000L;
            while (System.nanoTime() < deadline) {
                // 等待者在持锁后才连接，每轮刷新本事务的活动会话快照。
                jdbc.execute("SELECT pg_stat_clear_snapshot()");
                var waiting = jdbc.queryForList("""
                        SELECT pid FROM pg_stat_activity WHERE datname=current_database()
                        AND usename='p1a_admin' AND pg_backend_pid()=ANY(pg_blocking_pids(pid))
                        """, Integer.class);
                if (waiting.size()==1) {
                    System.out.println("identity holder=" + pid() + " disable waiter=" + waiting.getFirst());
                    return null;
                }
                pause();
            }
            return fail("no blocked disable session");
        });
    }

    private void pause() {
        try {
            Thread.sleep(60);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @Test @Order(18)
    void IT14_disabled() {
        long deadline = System.nanoTime() + 3_000_000_000L;
        while (System.nanoTime() < deadline && active()) pause();
        assertFalse(active());
        var ex = assertThrows(SecurityException.class, () ->
                service.create(A, new CreateTicketCommand(run + "-disabled", text, "disabled")));
        assertEquals("inactive or unauthorized member", ex.getMessage());
        assertTrue(service.history(B,id).isEmpty());
    }

    private boolean active() {
        return router.scoped(A, () -> new TransactionTemplate(manager).execute(status -> {
            members.bind(A.org.toString());
            return members.resolve(A.org,A.subject) != null;
        }));
    }

    @Test @Order(19)
    void IT19_catalog() {
        tx(B, () -> {
            assertEquals(6, jdbc.queryForObject("""
                    SELECT count(*) FROM pg_class WHERE relnamespace='desk'::regnamespace
                    AND relkind='r' AND relrowsecurity AND relforcerowsecurity AND row_security_active(oid)
                    """, Integer.class));
            assertEquals(8,jdbc.queryForObject("SELECT count(*) FROM pg_policies WHERE schemaname='desk'",Integer.class));
            assertFalse(jdbc.queryForObject("""
                    SELECT has_table_privilege('desk.ticket_versions','UPDATE,DELETE')
                        OR has_schema_privilege('desk','CREATE')
                    """,Boolean.class));
            return null;
        });
    }

    private final ThreadLocal<SqlTrace> traces = new ThreadLocal<>();

    @BeforeAll
    void observeRealStatements() {
        factory.getConfiguration().addInterceptor(new VersionObserver(traces));
    }

    private record SqlTrace(java.util.function.BiConsumer<String, Integer> before,
                            java.util.function.Consumer<Event> after) {}

    private record Event(String statement, int pid, String isolation, Object result) {}

    @org.apache.ibatis.plugin.Intercepts({
        @org.apache.ibatis.plugin.Signature(type = org.apache.ibatis.executor.Executor.class,
            method = "update", args = {MappedStatement.class, Object.class}),
        @org.apache.ibatis.plugin.Signature(type = org.apache.ibatis.executor.Executor.class,
            method = "query", args = {MappedStatement.class, Object.class,
                                     org.apache.ibatis.session.RowBounds.class,
                                     org.apache.ibatis.session.ResultHandler.class})
    })
    private static final class VersionObserver implements org.apache.ibatis.plugin.Interceptor {
        private final ThreadLocal<SqlTrace> traces;

        // 仅在验收用例安装的线程内记录 SQL 实际执行连接和结果。
        VersionObserver(ThreadLocal<SqlTrace> traces) {
            this.traces = traces;
        }

        @Override
        public Object intercept(org.apache.ibatis.plugin.Invocation invocation) throws Throwable {
            var trace = traces.get();
            if (trace == null) return invocation.proceed();
            var mapping = (MappedStatement) invocation.getArgs()[0];
            var name = mapping.getId().substring(mapping.getId().lastIndexOf('.') + 1);
            if (!java.util.Set.of("lock", "advanceLock", "appendNext", "lockRoot", "insertDraft", "insertReview").contains(name)) {
                return invocation.proceed();
            }
            var executor = (org.apache.ibatis.executor.Executor) invocation.getTarget();
            try (var query = executor.getTransaction().getConnection().createStatement();
                 var info = query.executeQuery("SELECT pg_backend_pid(), current_setting('transaction_isolation')")) {
                assertTrue(info.next());
                int pid = info.getInt(1);
                String isolation = info.getString(2);
                System.out.println("sql=" + mapping.getBoundSql(invocation.getArgs()[1]).getSql()
                        .replaceAll("\\s+", " ").trim() + " pid=" + pid + " isolation=" + isolation);
                trace.before().accept(name, pid);
                var output = invocation.proceed();
                var event = new Event(name, pid, isolation, output);
                System.out.println(event);
                trace.after().accept(event);
                return output;
            }
        }
    }

    private <T> T observe(SqlTrace trace, Supplier<T> operation) {
        traces.set(trace);
        try {
            return operation.get();
        } finally {
            traces.remove();
        }
    }

    private SqlTrace after(java.util.function.Consumer<Event> action) {
        return new SqlTrace((name, pid) -> {}, action);
    }

    private UUID seed(TrustedActor identity, String label) {
        return service.create(identity, new CreateTicketCommand(run + "-" + label, text, "first"));
    }

    private AppendVersion command(UUID ticket, long lock, int revision, String message) {
        return new AppendVersion(ticket, lock, revision, message, "更正依据");
    }

    private record Snapshot(TicketMapper.Row root, List<TicketVersionMapper.Row> history) {}

    private Snapshot snapshot(TrustedActor identity, UUID ticket) {
        return tx(identity, () -> {
            var image = new Snapshot(tickets.find(identity.org, ticket), versions.history(identity.org, ticket));
            System.out.println("snapshot " + identity + " " + image);
            return image;
        });
    }

    private void rejected(Rejection code, Runnable action) {
        assertEquals(code, assertThrows(AppendRejected.class, action::run).code());
        System.out.println("rejection=" + code);
    }

    private void consecutive(Snapshot snapshot, long expectedLock, Integer... revisions) {
        assertEquals(expectedLock, snapshot.root().lockRev());
        assertEquals(List.of(revisions), snapshot.history().stream().map(TicketVersionMapper.Row::revision).toList());
    }

    @Test @Order(21)
    void VT01_append() {
        waitForMember(true);
        var ticket = seed(A, "vt01");
        var before = snapshot(A, ticket);
        var response = service.appendTicketVersion(A, command(ticket, 0, 1, "原文修订"));
        assertEquals(new TicketApplicationService.AppendedVersion(ticket, 1, 2), response);
        var image = snapshot(A, ticket);
        consecutive(image, 1, 1, 2);
        assertEquals(before.history().getFirst(), image.history().getFirst());
        var latest = service.history(A, ticket).orElseThrow().history().getLast();
        assertEquals("原文修订", latest.message());
        assertEquals(2, latest.sourceRevision());
    }

    @Test @Order(22)
    void VT02_preserve() {
        var ticket = seed(A, "vt02");
        service.appendTicketVersion(A, command(ticket, 0, 1, "第二版"));
        var before = snapshot(A, ticket);
        service.appendTicketVersion(A, command(ticket, 1, 2, null));
        var current = snapshot(A, ticket);
        consecutive(current, 2, 1, 2, 3);
        assertEquals(before.history(), current.history().subList(0, 2));
        assertEquals(2, current.history().getLast().sourceRevision());
        assertEquals("第二版", current.history().getLast().message());
    }

    @Test @Order(23)
    void VT03_stale() {
        var ticket = seed(A, "vt03");
        service.appendTicketVersion(A, command(ticket, 0, 1, "成功更新"));
        var before = snapshot(A, ticket);
        rejected(Rejection.STALE_LOCK, () -> service.appendTicketVersion(A, command(ticket, 0, 1, "旧令牌")));
        rejected(Rejection.STALE_VERSION, () -> service.appendTicketVersion(A, command(ticket, 1, 1, "旧业务版")));
        assertEquals(before, snapshot(A, ticket));

        tx(A, () -> {
            assertEquals(1, tickets.advanceLock(A.org, ticket, 1));
            assertEquals(1, jdbc.update("""
                    INSERT INTO desk.ticket_versions(org_id,ticket_id,rev,raw_message,source_rev,state,reason,actor_id)
                    SELECT org_id,ticket_id,3,raw_message,source_rev,'closed','测试关闭',actor_id
                    FROM desk.ticket_versions WHERE org_id=? AND ticket_id=? AND rev=2
                    """, A.org, ticket));
            return null;
        });
        var closed = snapshot(A, ticket);
        rejected(Rejection.STATE_NOT_EDITABLE,
                () -> service.appendTicketVersion(A, command(ticket, 2, 3, "应拒绝")));
        assertEquals(closed, snapshot(A, ticket));
    }

    @Test @Order(24)
    void VT04_compete() throws Exception {
        var ticket = seed(A, "vt04");
        var before = snapshot(A, ticket);
        var held = new CompletableFuture<Integer>();
        var contender = new CompletableFuture<Integer>();
        var release = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var winner = workers.submit(() -> observe(holding(held, release),
                () -> service.appendTicketVersion(A, command(ticket, 0, 1, "获胜修订"))));
            try {
                int holder = held.get(5, TimeUnit.SECONDS);
                var loser = workers.submit(() -> observe(new SqlTrace((sql, pid) -> {
                    if (sql.equals("advanceLock")) contender.complete(pid);
                }, e -> {}), () -> service.appendTicketVersion(A, command(ticket, 0, 1, "竞争修订"))));
                int waiter = contender.get(5, TimeUnit.SECONDS);
                assertNotEquals(holder, waiter);
                waitBlocked(holder, waiter);
                System.out.printf("VT04 holder=%d waiter=%d blocked before winner commit%n", holder, waiter);
                release.countDown();
                assertEquals(2, winner.get(5, TimeUnit.SECONDS).revision());
                var error = assertThrows(ExecutionException.class, () -> loser.get(5, TimeUnit.SECONDS));
                assertEquals(Rejection.STALE_LOCK, assertInstanceOf(AppendRejected.class, error.getCause()).code());
                System.out.println("VT04 winner committed, waiter rejected STALE_LOCK");
            } finally {
                release.countDown();
            }
        }
        var result = snapshot(A, ticket);
        consecutive(result, 1, 1, 2);
        assertEquals(before.history().getFirst(), result.history().getFirst());
        assertEquals("获胜修订", result.history().getLast().message());
    }

    private SqlTrace holding(CompletableFuture<Integer> held, CountDownLatch release) {
        return after(event -> {
            if (!event.statement().equals("advanceLock")) return;
            assertEquals(1, event.result());
            held.complete(event.pid());
            try {
                assertTrue(release.await(7, TimeUnit.SECONDS), "timeout releasing transaction");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        });
    }

    private void waitBlocked(int holder, int waiter) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            boolean blocked = router.scoped(B, () -> jdbc.queryForObject(
                    "SELECT ?=ANY(pg_blocking_pids(?))", Boolean.class, holder, waiter));
            if (blocked) return;
            pause();
        }
        fail("root row wait was not observed");
    }

    @Test @Order(25)
    void VT05_appendRollback() {
        var ticket = seed(A, "vt05");
        var before = snapshot(A, ticket);
        var trace = new ArrayList<Event>();
        observe(after(trace::add), () -> {
            denied("23514", "ticket_versions_check",
                    () -> service.appendTicketVersion(A, command(ticket, 0, 1, " ")));
            return null;
        });
        assertEquals(1, trace.stream().filter(e -> e.statement().equals("advanceLock")).findFirst().orElseThrow().result());
        assertEquals(before, snapshot(A, ticket));
    }

    @Test @Order(26)
    void VT06_commitRollback() {
        var ticket = seed(A, "vt06");
        var before = snapshot(A, ticket);
        var callbackEnded = new java.util.concurrent.atomic.AtomicBoolean();
        var number = run + "-vt06-orphan";
        denied("23503", "tickets_org_id_ticket_id_first_rev_fkey", () -> tx(A, () -> {
            var actor = members.resolve(A.org, A.subject).id();
            assertEquals(2, repository.append(A.org, actor, command(ticket, 0, 1, "提交时回滚")).revision());
            assertEquals(1L, tickets.find(A.org, ticket).lockRev());
            assertEquals(2, versions.history(A.org, ticket).size());
            assertNotNull(tickets.create(A.org, number));
            callbackEnded.set(true);
            System.out.println("VT06 callback ended; CAS=1, versions=2, orphan inserted");
            return null;
        }));
        assertTrue(callbackEnded.get());
        assertEquals(0, (int) tx(A, () -> roots(number)));
        assertEquals(before, snapshot(A, ticket));
    }

    @Test @Order(27)
    void VT07_hidden() {
        var ticket = seed(B, "vt07");
        var before = snapshot(B, ticket);
        var hidden = assertThrows(AppendRejected.class,
                () -> service.appendTicketVersion(A, command(ticket, 0, 1, "越组织")));
        var absent = assertThrows(AppendRejected.class,
                () -> service.appendTicketVersion(A, command(UUID.randomUUID(), 0, 1, "不存在")));
        assertEquals(Rejection.NOT_FOUND_OR_NOT_VISIBLE, hidden.code());
        assertEquals(hidden.code(), absent.code());
        assertEquals(hidden.getMessage(), absent.getMessage());
        assertEquals(before, snapshot(B, ticket));
    }

    private UUID disableTicket;

    @Test @Order(28)
    void VT09_disableRace() {
        disableTicket = seed(A, "vt09");
        var trace = after(event -> {
            if (!event.statement().equals("advanceLock")) return;
            assertEquals(1, event.result());
            jdbc.execute("SELECT pg_advisory_xact_lock(404,9)");
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(7);
            while (System.nanoTime() < deadline) {
                jdbc.execute("SELECT pg_stat_clear_snapshot()");
                var blocked = jdbc.queryForList("""
                        SELECT pid FROM pg_stat_activity WHERE datname=current_database()
                        AND usename='p1a_admin' AND pg_backend_pid()=ANY(pg_blocking_pids(pid))
                        """, Integer.class);
                if (blocked.size() == 1) {
                    System.out.println("VT09 holder=" + event.pid() + " disable waiter=" + blocked.getFirst());
                    return;
                }
                pause();
            }
            fail("identity disable wait not observed");
        });
        assertEquals(2, observe(trace, () -> service.appendTicketVersion(A,
                command(disableTicket, 0, 1, "停用前合法提交"))).revision());
        System.out.println("VT09 version committed before disable could complete");
    }

    @Test @Order(29)
    void VT08_disabled() {
        waitForMember(false);
        rejected(Rejection.INACTIVE_IDENTITY, () ->
                service.appendTicketVersion(A, command(disableTicket, 1, 2, "停用后拒绝")));
    }

    private void waitForMember(boolean enabled) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline && active() != enabled) pause();
        assertEquals(enabled, active());
    }

    @Test @Order(30)
    void VT10_independent() throws Exception {
        waitForMember(true);
        var disabledImage = snapshot(A, disableTicket);
        consecutive(disabledImage, 1, 1, 2);
        assertEquals("停用前合法提交", disabledImage.history().getLast().message());
        var first = seed(A, "vt10-first");
        var second = seed(A, "vt10-second");
        var held = new CompletableFuture<Integer>();
        var other = new AtomicInteger();
        var release = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var paused = workers.submit(() -> observe(holding(held, release),
                    () -> service.appendTicketVersion(A, command(first, 0, 1, "先持锁"))));
            try {
                int holder = held.get(5, TimeUnit.SECONDS);
                var parallel = workers.submit(() -> observe(after(event -> {
                    if (event.statement().equals("advanceLock")) other.set(event.pid());
                }), () -> service.appendTicketVersion(A, command(second, 0, 1, "独立提交"))));
                assertEquals(2, parallel.get(5, TimeUnit.SECONDS).revision());
                assertNotEquals(0, other.get());
                assertNotEquals(holder, other.get());
                assertFalse(paused.isDone());
                System.out.printf("VT10 pid=%d committed second while pid=%d held first%n", other.get(), holder);
            } finally {
                release.countDown();
            }
            assertEquals(2, paused.get(5, TimeUnit.SECONDS).revision());
        }
        consecutive(snapshot(A, first), 1, 1, 2);
        consecutive(snapshot(A, second), 1, 1, 2);
    }

    @Test @Order(31)
    void VT11_historyUpdate() {
        var ticket = seed(A, "vt11");
        service.appendTicketVersion(A, command(ticket, 0, 1, null));
        var before = snapshot(A, ticket);
        rejectSql("permission denied for table ticket_versions",
                "UPDATE desk.ticket_versions SET reason='bad' WHERE org_id=? AND ticket_id=? AND rev=2", A.org, ticket);
        assertEquals(before, snapshot(A, ticket));
    }

    @Test @Order(32)
    void VT12_historyDelete() {
        var ticket = seed(A, "vt12");
        service.appendTicketVersion(A, command(ticket, 0, 1, null));
        var before = snapshot(A, ticket);
        rejectSql("permission denied for table ticket_versions",
                "DELETE FROM desk.ticket_versions WHERE org_id=? AND ticket_id=? AND rev=2", A.org, ticket);
        assertEquals(before, snapshot(A, ticket));
    }

    @Test @Order(33)
    void VT13_boundConnection() {
        var ticket = seed(A, "vt13");
        var trace = new ArrayList<Event>();
        var expected = List.of("lock", "advanceLock", "appendNext");
        assertEquals(2, observe(after(trace::add),
                () -> service.appendTicketVersion(A, command(ticket, 0, 1, null))).revision());
        assertEquals(expected, trace.stream().map(Event::statement).toList());
        assertEquals(1, trace.stream().map(Event::pid).distinct().count());
        assertTrue(trace.stream().allMatch(event -> event.isolation().equals("read committed")));
        assertEquals(List.of(true), trace.getFirst().result());
        assertEquals(1, trace.get(1).result());
        assertEquals(1, trace.getLast().result());
        consecutive(snapshot(A, ticket), 1, 1, 2);
    }

    @Autowired DraftService flow;
    @Autowired com.workspace.backend.db04.mapper.DraftMapper draftMapper;
    private final String json = """
            {"summary":"合成","missingInformation":[],"replyDraft":" 原始 ' 中文 "}
            """;
    private final String original = " 原始 ' 中文 ";
    private UUID chain;

    private int candidate(UUID ticket) {
        return flow.generate(A, ticket, input -> json).number();
    }

    private UUID prepared(String label) {
        var ticket = seed(A, label);
        assertEquals(1, candidate(ticket));
        assertEquals(2, flow.revise(A, ticket, 1, 1, 0, "人工"));
        return ticket;
    }

    @Test @Order(34)
    void DP01_first() {
        chain = seed(A, "chain");
        assertThrows(IllegalArgumentException.class, () -> flow.generate(A, chain, m -> "{}"));
        assertThrows(IllegalArgumentException.class, () -> flow.generate(A, chain,
                m -> json.replace("[]", "[\"1\",\"2\",\"3\"]")));
        assertEquals(1, candidate(chain));
        var row = flow.history(A, chain).drafts().getFirst();
        assertEquals(original, row.body());
        assertEquals("candidate", row.kind());
        assertNull(row.parent());
        assertEquals(1, row.revision());
        assertEquals(A.org, row.org());
        System.out.println(row);
    }

    @Test @Order(35)
    void DP02_regenerate() {
        var ticket = seed(A, "regen");
        assertEquals(1, candidate(ticket));
        assertEquals(2, candidate(ticket));
        assertEquals(2, flow.history(A, ticket).drafts().size());
    }

    @Test @Order(36)
    void DP03_edit() {
        assertEquals(2, flow.revise(A, chain, 1, 1, 0, "人工确认文本"));
        var d = flow.history(A, chain).drafts().getLast();
        assertEquals(1, d.parent());
        assertEquals("manual", d.kind());
        assertThrows(IllegalStateException.class, () -> flow.revise(A, chain, 1, 1, 0, "并发旧编辑"));
    }

    @Test @Order(37)
    void DP04_original() {
        assertEquals(original, flow.history(A, chain).drafts().getFirst().body());
    }

    @Test @Order(38)
    void DP05_manual() {
        var ticket = prepared("manual");
        var before = flow.history(A, ticket);
        assertEquals(3, candidate(ticket));
        var after = flow.history(A, ticket);
        assertEquals(before.drafts(), after.drafts().subList(0, 2));
        assertEquals(before.root(), after.root());
        assertEquals(before.versions(), after.versions());
    }

    @Test @Order(39)
    void DP06_stale() {
        var ticket = prepared("stale");
        service.appendTicketVersion(A, command(ticket, 0, 1, "第二版"));
        assertThrows(SecurityException.class, () -> flow.review(SUPERVISOR, ticket, 1, 2, "confirm", "过时"));
        assertThrows(IllegalStateException.class, () -> flow.revise(A, ticket, 2, 2, 0, "跨版"));
        assertFalse(flow.history(A, ticket).effective(2));
    }

    @Test @Order(40)
    void DP07_race() throws Exception {
        var ticket = seed(A, "race");
        try (var worker = Executors.newSingleThreadExecutor()) {
            var result = flow.generate(A, ticket, input -> {
                assertEquals(text, input);
                assertEquals(2, CompletableFuture.supplyAsync(() ->
                        service.appendTicketVersion(A, command(ticket, 0, 1, "实际V2")), worker).join().revision());
                return json;
            });
            assertTrue(result.stale());
            assertEquals(1, result.revision());
            assertTrue(flow.history(A, ticket).drafts().isEmpty());
            System.out.println("V1 snapshot -> V2 committed -> rejected " + result);
        }
        assertEquals(2, flow.generate(A, ticket, input -> {
            assertEquals("实际V2", input);
            return json;
        }).revision());
        assertEquals(2, flow.history(A, ticket).drafts().getFirst().revision());
    }

    private void awaitRelease(CountDownLatch latch) {
        try {
            assertTrue(latch.await(7, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @Test @Order(41)
    void DP08_sameTicket() throws Exception {
        concurrentDrafts(true);
    }

    @Test @Order(42)
    void DP09_differentTickets() throws Exception {
        concurrentDrafts(false);
    }

    private void concurrentDrafts(boolean same) throws Exception {
        var one = seed(A, "one" + same);
        var two = same ? one : seed(A, "two");
        // 两个读事务都结束后再让首个写事务锁根。
        var ready = new CountDownLatch(1);
        var held = new CompletableFuture<Integer>();
        var waiter = new CompletableFuture<Integer>();
        var release = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> observe(after(e -> {
                if (e.statement().equals("lockRoot")) {
                    held.complete(e.pid());
                    awaitRelease(release);
                }
            }), () -> flow.generate(A, one, m -> {
                awaitRelease(ready);
                return json;
            })));
            try {
                var second = pool.submit(() -> observe(new SqlTrace((name, pid) -> {
                    if (name.equals("lockRoot")) waiter.complete(pid);
                }, e -> {}), () -> flow.generate(A, two, m -> {
                    ready.countDown();
                    held.orTimeout(5, TimeUnit.SECONDS).join();
                    return json;
                })));
                int p = held.get(5, TimeUnit.SECONDS);
                int q = waiter.get(5, TimeUnit.SECONDS);
                assertNotEquals(p, q);
                if (same) waitBlocked(p, q);
                else assertEquals(1, second.get(4, TimeUnit.SECONDS).number());
                System.out.printf("root pid=%d other=%d %s%n", p, q, same ? "blocked" : "other committed");
                release.countDown();
                assertEquals(1, first.get(5, TimeUnit.SECONDS).number());
                assertEquals(same ? 2 : 1, second.get(5, TimeUnit.SECONDS).number());
                System.out.println("committed order " + (same ? "first then second" : "second then first"));
            } finally {
                release.countDown();
            }
        }
        assertEquals(same ? 2 : 1, flow.history(A, two).drafts().size());
        assertEquals(0, flow.history(A, one).root().lockRev());
    }

    @Test @Order(43)
    void DP10_confirm() {
        assertEquals(1, flow.review(SUPERVISOR, chain, 1, 2, "confirm", "已核实"));
        var h = flow.history(A, chain);
        var r = h.reviews().getFirst();
        assertEquals("confirm", r.decision());
        assertEquals("已核实", r.reason());
        assertNotNull(r.created());
        assertEquals(tx(A, () -> members.resolve(A.org, SUPERVISOR.subject).id()), r.reviewer());
        assertNotEquals(h.drafts().getLast().author(), r.reviewer());
        assertTrue(h.effective(2));
        System.out.println(r);
    }

    @Test @Order(44)
    void DP11_binding() {
        var r = flow.history(A, chain).reviews().getFirst();
        assertEquals(A.org, r.org());
        assertEquals(chain, r.ticket());
        assertEquals(1, r.revision());
        assertEquals(2, r.draft());
        assertThrows(SecurityException.class, () -> flow.review(SUPERVISOR, chain, 1, 2, "return", "重复"));
    }

    @Test @Order(45)
    void DP12_noInheritance() {
        var before = flow.history(A, chain);
        assertEquals(3, flow.generate(A, chain, m -> json.replace(original, "人工确认文本")).number());
        var h = flow.history(A, chain);
        assertEquals(before.reviews(), h.reviews());
        assertEquals(h.drafts().get(1).body(), h.drafts().getLast().body());
        assertTrue(h.effective(2));
        assertFalse(h.effective(3));
        assertThrows(SecurityException.class, () -> flow.review(SUPERVISOR, chain, 1, 3, "confirm", "候选"));
        assertEquals(4, flow.revise(A, chain, 1, 2, 2, "修订"));
        assertFalse(flow.history(A, chain).effective(2));
        assertEquals(2, flow.review(SUPERVISOR, chain, 1, 4, "return", "请核实"));
        assertFalse(flow.history(A, chain).effective(4));
    }

    @Test @Order(46)
    void DP13_denied() {
        var ticket = prepared("denied");
        assertThrows(SecurityException.class, () -> flow.review(A, ticket, 1, 2, "confirm", "自审"));
        assertThrows(SecurityException.class, () -> flow.review(B, ticket, 1, 2, "confirm", "越权"));
        assertThrows(SecurityException.class, () -> flow.review(SUPERVISOR, preparedB(), 1, 2, "confirm", "跨组织"));
        assertTrue(flow.history(A, ticket).reviews().isEmpty());
    }

    private UUID preparedB() {
        var ticket = seed(B, "other");
        flow.generate(B, ticket, m -> json);
        flow.revise(B, ticket, 1, 1, 0, "其他租户");
        return ticket;
    }

    @Test @Order(47)
    void DP14_isolation() {
        assertThrows(SecurityException.class, () -> flow.history(B, chain));
        tx(B, () -> {
            members.bind(A.org.toString());
            assertTrue(draftMapper.drafts(A.org, chain).isEmpty());
            assertTrue(draftMapper.reviews(A.org, chain).isEmpty());
            return null;
        });
    }

    @Test @Order(48)
    void DP15_wrongTicket() {
        var other = seed(A, "wrong");
        assertThrows(IllegalStateException.class, () -> flow.revise(A, other, 1, 2, 0, "非法"));
        denied("23503", "review_records_org_id_ticket_id_ticket_rev_draft_no_fkey",
                () -> service.reviewTransaction(SUPERVISOR, actor -> draftMapper.insertReview(
                        new com.workspace.backend.db04.mapper.DraftMapper.Review(
                                A.org, other, 1, 1, 2, "confirm", actor, "错单", null))));
        assertTrue(flow.history(A, other).reviews().isEmpty());
    }

    @Test @Order(49)
    void DP16_noUpdate() {
        var before = flow.history(A, chain);
        rejectSql("permission denied for table draft_versions",
                "UPDATE desk.draft_versions SET body=? WHERE org_id=? AND ticket_id=?", "非法", A.org, chain);
        assertEquals(before, flow.history(A, chain));
    }

    @Test @Order(50)
    void DP17_noDelete() {
        var before = flow.history(A, chain);
        rejectSql("permission denied for table review_records",
                "DELETE FROM desk.review_records WHERE org_id=? AND ticket_id=?", A.org, chain);
        assertEquals(before, flow.history(A, chain));
    }

    @Test @Order(51)
    void DP18_rollback() {
        var before = flow.history(A, chain);
        var error = assertThrows(RuntimeException.class, () -> observe(after(e -> {
            if (e.statement().equals("insertDraft")) {
                assertEquals(1, e.result());
                jdbc.execute("SELECT 1/0");
            }
        }), () -> candidate(chain)));
        assertEquals("22012", assertInstanceOf(PSQLException.class, failureRoot(error)).getSQLState());
        assertEquals(before, flow.history(A, chain));
        System.out.println("SQLSTATE=22012 after INSERT -> rollback verified");
    }

    @Test @Order(52)
    void DP19_outside() throws Exception {
        var ticket = seed(A, "outside");
        var trace = new ArrayList<Event>();
        var waiting = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var worker = Executors.newSingleThreadExecutor()) {
            var call = worker.submit(() -> observe(after(trace::add), () -> flow.generate(A, ticket, m -> {
                assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager
                        .isActualTransactionActive());
                assertThrows(SQLException.class, router::getConnection);
                waiting.countDown();
                awaitRelease(release);
                return json;
            })));
            try {
                assertTrue(waiting.await(4, TimeUnit.SECONDS));
                int reader = trace.getFirst().pid();
                router.scoped(A, () -> {
                    try (var c1 = router.getConnection(); var c2 = router.getConnection()) {
                        int p = c1.unwrap(org.postgresql.PGConnection.class).getBackendPID();
                        int q = c2.unwrap(org.postgresql.PGConnection.class).getBackendPID();
                        assertNotEquals(p, q);
                        assertTrue(reader == p || reader == q);
                        try (var st = c1.prepareStatement("""
                                SELECT count(*) FROM pg_locks WHERE pid=? AND relation IN
                                ('desk.tickets'::regclass,'desk.members'::regclass,'desk.ticket_versions'::regclass)
                                """)) {
                            st.setInt(1, reader);
                            try (var rs = st.executeQuery()) {
                                assertTrue(rs.next());
                                assertEquals(0, rs.getInt(1));
                            }
                        }
                        System.out.printf("waiting reader=%d pool available=%d,%d business locks=0%n", reader,p,q);
                    } catch (SQLException e) {
                        fail(e);
                    }
                    return null;
                });
            } finally {
                release.countDown();
            }
            assertEquals(1, call.get(4, TimeUnit.SECONDS).number());
        }
        assertEquals(List.of("lock","lock","lockRoot","insertDraft"), trace.stream().map(Event::statement).toList());
        assertEquals(1, trace.stream().skip(1).map(Event::pid).distinct().count());
    }

    @Test @Order(53)
    void DP20_fullHistory() {
        service.appendTicketVersion(A, command(chain, 0, 1, "新原文"));
        assertEquals(5, candidate(chain));
        var h = flow.history(A, chain);
        assertEquals(2, h.versions().size());
        assertEquals(1, h.root().lockRev());
        assertEquals(List.of(1,1,1,1,2), h.drafts().stream().map(d -> d.revision()).toList());
        assertEquals(List.of(2,4), h.reviews().stream().map(r -> r.draft()).toList());
        assertTrue(h.reviews().stream().allMatch(r -> h.drafts().stream().anyMatch(d ->
                d.number()==r.draft() && d.ticket().equals(r.ticket()) && d.org().equals(r.org())
                        && d.revision()==r.revision())));
        assertTrue(h.drafts().stream().noneMatch(d -> h.effective(d.number())));
        System.out.println(h);
    }
}

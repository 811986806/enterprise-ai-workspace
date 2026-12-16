package com.workspace.backend.db04;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

final class TicketApplicationService {
    private final TenantRouter router;
    private final TicketRepository repository;
    private final TransactionTemplate transaction;

    // null 原文表示沿用当前来源，非 null 表示录入新的原文。
    record AppendVersion(UUID ticketId, long expectedLockRev, int expectedRevision, String message, String reason) {
        AppendVersion {
            java.util.Objects.requireNonNull(ticketId);
            java.util.Objects.requireNonNull(reason);
            if (expectedLockRev < 0 || expectedRevision < 1) throw new IllegalArgumentException("invalid version");
        }
    }

    record AppendedVersion(UUID ticketId, long lockRev, int revision) {}

    enum Rejection { NOT_FOUND_OR_NOT_VISIBLE, INACTIVE_IDENTITY, STALE_LOCK, STALE_VERSION, STATE_NOT_EDITABLE }

    static final class AppendRejected extends RuntimeException {
        private final Rejection code;

        // 仅携带稳定拒绝码，避免透露其他租户记录。
        AppendRejected(Rejection code) {
            super(code.name());
            this.code = code;
        }

        Rejection code() {
            return code;
        }
    }

    // 注入路由与仓储，事务模板绑定同一数据源。
    TicketApplicationService(TenantRouter router, TicketRepository repository, JdbcTransactionManager manager) {
        this.router = router;
        this.repository = repository;
        this.transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionTemplate.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(15);
    }

    // 先选租户，再开启事务并锁定当前成员。
    <T> T execute(TrustedActor identity, Function<UUID,T> work) {
        return router.scoped(identity, () ->
                transaction.execute(status -> work.apply(repository.lockActor(identity))));
    }

    // 审核单独验证主管，不能借用建单人权限。
    <T> T reviewTransaction(TrustedActor identity, Function<UUID,T> work) {
        return router.scoped(identity, () ->
                transaction.execute(status -> work.apply(repository.lockReviewer(identity))));
    }

    // 原子保存命令中的工单及首版。
    UUID create(TrustedActor identity, CreateTicketCommand command) {
        return execute(identity, actor -> repository.create(identity.org, actor, command));
    }

    // 锁定成员后，原子推进并发令牌并追加业务版。
    AppendedVersion appendTicketVersion(TrustedActor identity, AppendVersion command) {
        return router.scoped(identity, () -> transaction.execute(status -> {
            UUID actor;
            try {
                actor = repository.lockActor(identity);
            } catch (SecurityException e) {
                throw new AppendRejected(Rejection.INACTIVE_IDENTITY);
            } catch (org.springframework.dao.DataAccessException e) {
                if (e.getMostSpecificCause() instanceof java.sql.SQLException sql
                        && "42501".equals(sql.getSQLState())) {
                    throw new AppendRejected(Rejection.INACTIVE_IDENTITY);
                }
                throw e;
            }
            return repository.append(identity.org, actor, command);
        }));
    }

    // 按工单标识回读，身份共享锁需要可加锁事务。
    Optional<TicketHistoryView> history(TrustedActor identity, UUID ticket) {
        return execute(identity, actor -> repository.history(identity.org, ticket, actor));
    }
}

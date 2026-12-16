package com.workspace.backend.db04;

import com.workspace.backend.db04.mapper.MemberMapper;
import com.workspace.backend.db04.mapper.TicketMapper;
import com.workspace.backend.db04.mapper.TicketVersionMapper;
import java.util.Optional;
import java.util.UUID;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static com.workspace.backend.db04.TicketApplicationService.Rejection.*;

final class MyBatisTicketRepository implements TicketRepository {
    private final MemberMapper members;
    private final TicketMapper tickets;
    private final TicketVersionMapper versions;

    // 注入身份、工单根和只追加版本映射。
    MyBatisTicketRepository(MemberMapper members, TicketMapper tickets, TicketVersionMapper versions) {
        this.members = members;
        this.tickets = tickets;
        this.versions = versions;
    }

    @Override
    public UUID lockActor(TrustedActor identity) {
        return lockMember(identity, false);
    }

    @Override
    public UUID lockReviewer(TrustedActor identity) {
        return lockMember(identity, true);
    }

    private UUID lockMember(TrustedActor identity, boolean review) {
        var org = identity.org;
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !org.toString().equals(members.bind(org.toString()))) {
            throw new IllegalStateException("missing transaction context");
        }
        var before = members.resolve(org, identity.subject);
        if (review) {
            if (identity != TrustedActor.SUPERVISOR || before == null || !before.enabled()
                    || !"supervisor".equals(before.role())) throw new SecurityException("review denied");
        } else {
            TicketPolicy.requireAgent(before);
        }
        if (!members.lock(org, before.id()) || !before.equals(members.resolve(org, identity.subject))) {
            throw new SecurityException("identity changed");
        }
        return before.id();
    }

    @Override
    public UUID create(UUID org, UUID actor, CreateTicketCommand command) {
        var root = tickets.create(org, command.number());
        if (root == null || !org.equals(root.org()) || root.firstRev() != 1
                || versions.appendFirst(org, root.id(), command.message(), command.reason(), actor) != 1) {
            throw new IllegalStateException("first revision missing");
        }
        return root.id();
    }

    @Override
    public TicketApplicationService.AppendedVersion append(UUID org, UUID actor,
                                                            TicketApplicationService.AppendVersion command) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("missing transaction context");
        }
        var id = command.ticketId();
        var root = tickets.find(org, id);
        var first = root == null ? null : versions.revision(org, id, root.firstRev());
        if (first == null || !actor.equals(first.actor())) {
            throw new TicketApplicationService.AppendRejected(NOT_FOUND_OR_NOT_VISIBLE);
        }
        int changed = tickets.advanceLock(org, id, command.expectedLockRev());
        if (changed == 0) throw new TicketApplicationService.AppendRejected(STALE_LOCK);
        if (changed != 1) throw new IllegalStateException("invalid CAS row count");

        var current = versions.latest(org, id);
        if (current == null) throw new IllegalStateException("missing current revision");
        if (current.revision() != command.expectedRevision()) {
            throw new TicketApplicationService.AppendRejected(STALE_VERSION);
        }
        TicketPolicy.requireEditable(current);
        int revision = Math.incrementExact(current.revision());
        boolean newSource = command.message() != null && !command.message().equals(current.message());
        String message = newSource ? command.message() : current.message();
        int source = newSource ? revision : current.sourceRevision();
        if (versions.appendNext(current, revision, message, source, command.reason(), actor) != 1) {
            throw new IllegalStateException("invalid append row count");
        }
        return new TicketApplicationService.AppendedVersion(id, Math.incrementExact(command.expectedLockRev()), revision);
    }

    @Override
    public Optional<TicketHistoryView> history(UUID org, UUID id, UUID actor) {
        var root = tickets.findStable(org, id);
        if (root == null) return Optional.empty();
        var rows = versions.history(org, id);
        // 本切片仅允许建单人回读自己的工单。
        if (rows.isEmpty() || !actor.equals(rows.getFirst().actor())) return Optional.empty();
        var history = rows.stream().map(v -> new TicketHistoryView.Version(
                v.revision(), v.sourceRevision(), v.message(), v.state(), v.createdAt())).toList();
        return Optional.of(new TicketHistoryView(id, root.number(), root.lockRev(), history));
    }
}

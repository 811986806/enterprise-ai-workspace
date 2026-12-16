package com.workspace.backend.db04;

import com.workspace.backend.DraftOutput;
import com.workspace.backend.db04.mapper.DraftMapper;
import com.workspace.backend.db04.mapper.DraftMapper.Draft;
import com.workspace.backend.db04.mapper.DraftMapper.Review;
import com.workspace.backend.db04.mapper.TicketMapper;
import com.workspace.backend.db04.mapper.TicketVersionMapper;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

final class DraftService {
    record Generation(int revision, Integer number) {
        boolean stale() { return number == null; }
    }

    record History(TicketMapper.Row root, List<TicketVersionMapper.Row> versions,
                   List<Draft> drafts, List<Review> reviews) {
        // 历史确认不会随内容相同或新候选自动迁移。
        boolean effective(int number) {
            var current = versions.getLast();
            if (!"open".equals(current.state()) || current.assignee() != null) return false;
            var working = drafts.reversed().stream()
                    .filter(d -> d.revision() == current.revision() && !"candidate".equals(d.kind()))
                    .findFirst();
            return working.isPresent() && working.get().number() == number
                    && reviews.reversed().stream().filter(r -> r.draft() == number
                            && r.revision() == current.revision()).findFirst()
                    .map(r -> "confirm".equals(r.decision())).orElse(false);
        }
    }

    private final TicketApplicationService transactions;
    private final TicketMapper tickets;
    private final TicketVersionMapper versions;
    private final DraftMapper drafts;

    // 注入已有事务入口及根、版本、草稿审核映射。
    DraftService(TicketApplicationService transactions, TicketMapper tickets,
                 TicketVersionMapper versions, DraftMapper drafts) {
        this.transactions = transactions;
        this.tickets = tickets;
        this.versions = versions;
        this.drafts = drafts;
    }

    // 读快照后释放连接，模型及单次解析校验均在事务外完成。
    Generation generate(TrustedActor who, UUID ticket, Function<String,String> model) {
        var input = transactions.execute(who, actor -> current(who.org, ticket, actor, false));
        String body = DraftOutput.validatedReply(model.apply(input.message()));
        return transactions.execute(who, actor -> {
            var now = current(who.org, ticket, actor, true);
            if (input.revision() != now.revision()) return new Generation(input.revision(), null);
            return new Generation(now.revision(), append(now, actor, "candidate", body, null));
        });
    }

    // 核验同版父稿及编辑时看到的人工稿号，零表示尚无人工稿。
    int revise(TrustedActor who, UUID ticket, int revision, int parent, int expectedManual, String body) {
        if (body == null || body.isBlank()) throw new IllegalArgumentException("empty revision");
        return transactions.execute(who, actor -> {
            var now = current(who.org, ticket, actor, true);
            var source = drafts.source(who.org, ticket, parent);
            var manual = drafts.manualHead(who.org, ticket, revision);
            if (now.revision() != revision || source == null || source.revision() != revision
                    || (manual == null ? 0 : manual.number()) != expectedManual
                    || (!"candidate".equals(source.kind()) && parent != expectedManual)) {
                throw new IllegalStateException("stale draft");
            }
            return append(now, actor, "manual", body, parent);
        });
    }

    // 只对当前人工稿作一次文字决定，不触发履约。
    int review(TrustedActor who, UUID ticket, int revision, int number, String decision, String reason) {
        if (!("confirm".equals(decision) || "return".equals(decision)) || reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("invalid decision");
        }
        return transactions.reviewTransaction(who, actor -> {
            var now = current(who.org, ticket, null, true);
            var manual = drafts.manualHead(who.org, ticket, revision);
            if (revision != now.revision() || manual == null || manual.number() != number
                    || !manual.kind().equals("manual") || actor.equals(manual.author())
                    || drafts.decided(who.org, ticket, number)) throw new SecurityException("review denied");
            int next = Math.incrementExact(drafts.reviewHead(who.org, ticket));
            var row = new Review(who.org, ticket, next, revision, number, decision, actor, reason, null);
            if (drafts.insertReview(row) != 1) throw new IllegalStateException("missing review");
            return next;
        });
    }

    // 共享根锁下固定四次读取，完整保留各表复合键。
    History history(TrustedActor who, UUID ticket) {
        return transactions.execute(who, actor -> {
            var root = tickets.findStable(who.org, ticket);
            if (root == null) throw new SecurityException("not visible");
            var rows = versions.history(who.org, ticket);
            if (!actor.equals(rows.getFirst().actor())) throw new SecurityException("not visible");
            return new History(root, List.copyOf(rows), List.copyOf(drafts.drafts(who.org, ticket)),
                    List.copyOf(drafts.reviews(who.org, ticket)));
        });
    }

    // 主管审核按组织授权，其余操作沿用建单人边界。
    private TicketVersionMapper.Row current(UUID org, UUID ticket, UUID creator, boolean write) {
        boolean found = write ? drafts.lockRoot(org, ticket) != null : tickets.findStable(org, ticket) != null;
        if (!found || (creator != null && !creator.equals(versions.revision(org, ticket, 1).actor()))) {
            throw new SecurityException("not visible");
        }
        var now = Objects.requireNonNull(versions.latest(org, ticket));
        TicketPolicy.requireEditable(now);
        return now;
    }

    // 仅在持有根排他锁时分配同单稿号。
    private int append(TicketVersionMapper.Row now, UUID actor, String kind, String body, Integer parent) {
        int next = Math.incrementExact(drafts.draftHead(now.org(), now.id()));
        var row = new Draft(now.org(), now.id(), next, now.revision(), kind, body, parent, actor, null);
        if (drafts.insertDraft(row) != 1) throw new IllegalStateException("missing draft");
        return next;
    }
}

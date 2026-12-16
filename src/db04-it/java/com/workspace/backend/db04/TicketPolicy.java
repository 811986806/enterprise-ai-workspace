package com.workspace.backend.db04;

import com.workspace.backend.db04.mapper.MemberMapper;
import com.workspace.backend.db04.mapper.TicketVersionMapper;

import static com.workspace.backend.db04.TicketApplicationService.Rejection.STATE_NOT_EDITABLE;

final class TicketPolicy {
    static void requireEditable(TicketVersionMapper.Row current) {
        // 本切片只允许更正未分派的开放工单，其他流程需先设计身份锁。
        if (!"open".equals(current.state()) || current.assignee() != null) {
            throw new TicketApplicationService.AppendRejected(STATE_NOT_EDITABLE);
        }
    }

    static void requireAgent(MemberMapper.Row member) {
        if (member == null || !member.enabled() || !"agent".equals(member.role())) {
            throw new SecurityException("inactive or unauthorized member");
        }
    }
}

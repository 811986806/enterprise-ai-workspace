package com.workspace.backend.db04;

import java.util.UUID;

// 仅代表集成测试安装的受控身份，不能从请求反序列化作为认证依据。
public enum TrustedActor {
    A(1), B(2), SUPERVISOR(1);

    public final UUID org;
    public final String login;
    public final String subject;

    // 根据固定夹具序号关联租户和受信主体。
    TrustedActor(int fixture) {
        org = UUID.fromString("00000000-0000-4000-8000-00000000040" + fixture);
        login = "eda_tenant_" + org.toString().replace("-", "");
        subject = name().equals("SUPERVISOR") ? "supervisor-r09" : "agent-" + fixture;
    }
}

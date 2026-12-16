package com.workspace.backend.db04;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.support.JdbcTransactionManager;

@Configuration(proxyBeanMethods = false)
@Profile("db04-it")
@EnableAutoConfiguration
@MapperScan("com.workspace.backend.db04.mapper")
@Import({DraftService.class, TicketApplicationService.class, MyBatisTicketRepository.class})
class PersistenceConfig {
    @Bean(destroyMethod = "close")
    TenantRouter dataSource(@Value("${db04.url}") String url) {
        return new TenantRouter(url);
    }

    @Bean
    JdbcTransactionManager transactionManager(TenantRouter router) {
        // 与 MyBatis 使用相同的路由数据源。
        return new JdbcTransactionManager(router);
    }
}

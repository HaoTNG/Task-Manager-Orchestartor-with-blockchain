package com.taskmanager.orchestrator.common.config;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name="spring.flyway.enabled",havingValue="true",matchIfMissing=true)
public class FlywayConfig {
    @Bean(initMethod="migrate")
    Flyway flyway(DataSource dataSource) {
        return Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").baselineOnMigrate(false).load();
    }

    @Bean
    static BeanFactoryPostProcessor runMigrationsBeforeJpa() {
        return beanFactory -> {
            if (beanFactory.containsBeanDefinition("entityManagerFactory")) {
                var definition=beanFactory.getBeanDefinition("entityManagerFactory");
                String[] existing=definition.getDependsOn();
                if(existing==null) definition.setDependsOn("flyway");
                else {
                    String[] dependencies=java.util.Arrays.copyOf(existing,existing.length+1);
                    dependencies[existing.length]="flyway";
                    definition.setDependsOn(dependencies);
                }
            }
        };
    }
}

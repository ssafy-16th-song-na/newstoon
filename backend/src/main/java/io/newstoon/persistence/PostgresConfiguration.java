package io.newstoon.persistence;

import org.apache.ibatis.mapping.DatabaseIdProvider;
import org.apache.ibatis.mapping.VendorDatabaseIdProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
@Profile("postgres")
class PostgresConfiguration {
    @Bean
    DatabaseIdProvider databaseIdProvider() {
        return new VendorDatabaseIdProvider();
    }
}

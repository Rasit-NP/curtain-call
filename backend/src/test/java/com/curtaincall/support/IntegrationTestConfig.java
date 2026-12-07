package com.curtaincall.support;

import org.flywaydb.core.Flyway;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.curtaincall.auth.domain.UserRepository;
import com.curtaincall.queue.infra.RedisQueueStore;

@TestConfiguration(proxyBeanMethods = false)
class IntegrationTestConfig {

    /** 운영 Clock 빈 대신 주입된다. */
    @Bean
    @Primary
    MutableClock mutableClock() {
        return new MutableClock();
    }

    @Bean
    DatabaseCleaner databaseCleaner(JdbcTemplate jdbcTemplate, Flyway flyway) {
        return new DatabaseCleaner(jdbcTemplate, flyway);
    }

    @Bean
    TestPerformances testPerformances(JdbcTemplate jdbcTemplate) {
        return new TestPerformances(jdbcTemplate);
    }

    @Bean
    TestHolds testHolds(JdbcTemplate jdbcTemplate) {
        return new TestHolds(jdbcTemplate);
    }

    @Bean
    TestPayments testPayments(JdbcTemplate jdbcTemplate) {
        return new TestPayments(jdbcTemplate);
    }

    /** 운영 대기열 저장소(Redis) 대신 주입된다. 실제 Redis로 넘기고, 입장 확인을 멈출 수 있다. */
    @Bean
    @Primary
    ControllableQueueStore controllableQueueStore(RedisQueueStore redisQueueStore) {
        return new ControllableQueueStore(redisQueueStore);
    }

    @Bean
    TestQueues testQueues(StringRedisTemplate redis, MutableClock clock) {
        return new TestQueues(redis, clock);
    }

    @Bean
    DatabaseLocks databaseLocks(JdbcTemplate jdbcTemplate) {
        return new DatabaseLocks(jdbcTemplate);
    }

    @Bean
    TestStaff testStaff(JdbcTemplate jdbcTemplate, TestUsers testUsers) {
        return new TestStaff(jdbcTemplate, testUsers);
    }

    @Bean
    TestUsers testUsers(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        return new TestUsers(userRepository, passwordEncoder);
    }
}

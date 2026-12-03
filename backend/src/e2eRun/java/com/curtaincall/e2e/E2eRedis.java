package com.curtaincall.e2e;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * E2E·k6 백엔드의 대기열 저장소(결정 0612). 실행마다 새로 만드는 Redis 컨테이너이고, 빈 포트에 열린다. 임시 DB처럼 애플리케이션이 끝나면 멈추고
 * 프로세스가 강제로 끝나도 Testcontainers의 정리 컨테이너(Ryuk)가 지운다. 운영 Compose와 같은 판(다이제스트 고정)이다(백엔드 RedisImageTest가 본다).
 * {@code @ServiceConnection}이 이 컨테이너의 주소로 Redis 연결을 만든다(e2e 프로필에는 Redis 주소가 없다).
 */
@Configuration(proxyBeanMethods = false)
class E2eRedis {

    static final String IMAGE = "redis:8.10.3-alpine@sha256:7958cfbb9d152f87dadfbc89f1b0b15938f0b81ff8982feb327476f4911935c3";

    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redis() {
        return new GenericContainer<>(DockerImageName.parse(IMAGE).asCompatibleSubstituteFor("redis"))
                .withCommand("redis-server", "--maxmemory", "64mb", "--maxmemory-policy", "noeviction")
                .withExposedPorts(6379);
    }
}

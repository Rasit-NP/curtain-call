package com.curtaincall.queue.infra;

import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.lettuce.core.ClientOptions;

/**
 * Redis 연결 설정(spec 2.6, 결정 0611의 10번). 연결·명령 시간 제한 1초는 application.yml에 있다.
 *
 * <p>연결이 끊긴 동안 들어온 명령은 쌓아 두었다가 다시 연결되면 보내는 것이 Lettuce의 기본값이다. 그러면 503을 받은 줄 서기가 나중에 실행될 수 있으므로
 * 끊긴 동안의 명령은 바로 거절한다(자동으로 다시 보내지 않는다). 다시 연결은 Lettuce가 뒤에서 한다.
 */
@Configuration(proxyBeanMethods = false)
public class RedisConfig {

    @Bean
    LettuceClientOptionsBuilderCustomizer rejectCommandsWhileDisconnected() {
        return RedisConfig::rejectWhileDisconnected;
    }

    static void rejectWhileDisconnected(ClientOptions.Builder builder) {
        builder.disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS);
    }
}

package com.curtaincall.queue.infra;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.lettuce.core.ClientOptions;

/** Redis 연결 설정(결정 0611의 10번, 0620). 스프링이 시작할 때만 도는 코드라 스프링 없이 부른다(결정 0204). */
class RedisConfigTest {

    @Test
    @DisplayName("R13: 연결이 끊긴 동안의 명령은 쌓아 두었다 보내지 않고 바로 거절한다(자동으로 다시 보내지 않는다)")
    void rejectsCommandsWhileDisconnected() {
        ClientOptions.Builder builder = ClientOptions.builder();
        new RedisConfig().rejectCommandsWhileDisconnected().customize(builder);
        assertThat(builder.build().getDisconnectedBehavior()).isEqualTo(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS);
    }
}

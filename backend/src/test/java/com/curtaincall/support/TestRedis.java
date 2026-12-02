package com.curtaincall.support;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;

import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.PortBinding;
import com.github.dockerjava.api.model.Ports;

/**
 * 통합 테스트의 Redis(대기열 저장소, 결정 0612). 모든 통합 테스트가 컨테이너 하나를 함께 쓴다.
 *
 * <ul>
 *   <li>운영 Compose와 같은 판(다이제스트 고정)과 같은 설정(AOF 1초마다, 메모리 64MB, 넘치면 쓰기 거절)으로 띄운다. {@code RedisImageTest}가 모든 환경의 판이 같은지 본다.</li>
 *   <li>호스트 포트를 정해 둔다. 다시 시작해도 같은 포트라 애플리케이션의 연결이 그대로 다시 붙는다(Redis 다시 시작 테스트).</li>
 *   <li>{@link #pause()}·{@link #unpause()}는 응답하지 않는 Redis(연결은 열려 있고 답이 없음), {@link #restart()}는 다시 시작이다.</li>
 * </ul>
 */
public final class TestRedis {

    /** 운영 Compose(deploy/compose.prod.yaml)·로컬 compose.yaml·E2E 실행기와 같은 판. 올릴 때는 모두 함께 바꾼다(RedisImageTest). */
    public static final String IMAGE = "redis:8.10.3-alpine@sha256:7958cfbb9d152f87dadfbc89f1b0b15938f0b81ff8982feb327476f4911935c3";

    private static final int REDIS_PORT = 6379;

    private TestRedis() {
    }

    @SuppressWarnings("resource")
    static GenericContainer<?> create() {
        int hostPort = freePort();
        return new GenericContainer<>(DockerImageName.parse(IMAGE).asCompatibleSubstituteFor("redis"))
                .withCommand("redis-server", "--appendonly", "yes", "--appendfsync", "everysec",
                        "--maxmemory", "64mb", "--maxmemory-policy", "noeviction")
                .withExposedPorts(REDIS_PORT)
                .withCreateContainerCmdModifier(cmd -> cmd.getHostConfig().withPortBindings(
                        new PortBinding(Ports.Binding.bindIpAndPort("127.0.0.1", hostPort), ExposedPort.tcp(REDIS_PORT))));
    }

    /** Redis 프로세스를 멈춘다. 연결은 열린 채 답이 없다(명령은 1초 시간 제한에 걸린다). */
    public static void pause(GenericContainer<?> redis) {
        DockerClientFactory.instance().client().pauseContainerCmd(redis.getContainerId()).exec();
    }

    public static void unpause(GenericContainer<?> redis) {
        DockerClientFactory.instance().client().unpauseContainerCmd(redis.getContainerId()).exec();
    }

    /** 컨테이너를 다시 시작한다. 데이터는 컨테이너 안의 AOF로 남는다. 같은 호스트 포트로 다시 열린다. */
    public static void restart(GenericContainer<?> redis) {
        DockerClientFactory.instance().client().restartContainerCmd(redis.getContainerId()).withTimeout(10).exec();
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}

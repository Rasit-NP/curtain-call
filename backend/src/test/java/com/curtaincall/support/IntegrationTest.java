package com.curtaincall.support;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import com.curtaincall.payment.infra.FakeTossPayments;
import com.curtaincall.support.PaymentRequests.Order;

/**
 * 통합 테스트의 기반. 상속해서 쓴다.
 *
 * <ul>
 *   <li>모든 통합 테스트가 PostgreSQL 17 컨테이너 하나를 공유한다. JVM에서 한 번 띄우고 @ServiceConnection으로 연결한다.
 *       테스트 클래스마다 멈추지 않도록 @Testcontainers/@Container를 쓰지 않는다.</li>
 *   <li>대기열 저장소 Redis 컨테이너도 하나를 함께 쓴다({@link TestRedis}, 결정 0612).</li>
 *   <li>테스트마다 시작 전에 시계를 {@link MutableClock#DEFAULT_INSTANT}로 되돌리고, Flyway 이력 테이블을 뺀 모든 테이블과 대기열 키를 비운다.</li>
 *   <li>선점은 입장한 사용자만 할 수 있다(R13). {@link HoldRequests#hold}는 보내기 직전에 그 사용자를 그 공연에 입장시킨다({@link TestQueues#admit}).
 *       입장하지 않은 선점은 {@link HoldRequests#holdWithoutAdmission}이다.</li>
 *   <li>테스트마다 시작 전에 가짜 토스의 설정(다음 호출 거절·결과 모름·실패, 멈추기, 조회 결과)과 호출 횟수, 흉내 낸 결제·멱등 기록을 초기화한다(spec 6.7.2).
 *       컨텍스트를 공유하므로 앞 테스트의 설정이 남지 않게 한다.</li>
 *   <li>결제가 목적이 아닌 테스트는 {@link #prepareAndConfirm}으로 결제 준비부터 승인까지 한 번에 한다.</li>
 *   <li>@Transactional 롤백을 쓰지 않는다.</li>
 * </ul>
 */
@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(IntegrationTestConfig.class)
public abstract class IntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

    /** 대기열 저장소(결정 0612). PostgreSQL처럼 하나를 함께 쓰고 테스트마다 대기열 키를 지운다. */
    @ServiceConnection(name = "redis")
    protected static final GenericContainer<?> REDIS = TestRedis.create();

    static {
        POSTGRES.start();
        REDIS.start();
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected MutableClock clock;

    @Autowired
    protected DatabaseCleaner databaseCleaner;

    @Autowired
    protected TestUsers testUsers;

    @Autowired
    protected TestQueues testQueues;

    /** 대기열 저장소. 선점의 입장 확인을 멈출 수 있다({@link ControllableQueueStore#pauseNextAdmission()}). */
    @Autowired
    protected ControllableQueueStore queueStore;

    /** 가짜 토스(spec 6.7.2). 승인({@code toss.confirms()}), 결제 취소({@code toss.cancels()}), 조회({@code toss.lookups()})의 조작과 기록. */
    @Autowired
    protected FakeTossPayments toss;

    /**
     * 애플리케이션의 연결 풀을 거치지 않는 DB 연결(같은 DB). 테스트가 따로 트랜잭션을 열어 잠금을 쥘 때 쓰고, 다 쓰면 닫는다.
     */
    protected static Connection openDirectConnection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    /** 사용자 userId가 선점을 결제 준비한다(201이어야 한다). 만든 주문을 돌려준다. */
    protected Order prepareOrder(long userId, long holdId) throws Exception {
        return PaymentRequests.order(userId, mockMvc.perform(PaymentRequests.prepare(userId, holdId))
                .andExpect(status().isCreated())
                .andReturn());
    }

    /** 사용자 userId가 선점을 결제 준비하고(201이어야 한다) 곧바로 그 주문을 승인한다. 승인 응답을 돌려준다(가짜 토스가 거절하면 402 등). */
    protected ResultActions prepareAndConfirm(long userId, long holdId) throws Exception {
        return mockMvc.perform(PaymentRequests.confirm(prepareOrder(userId, holdId)));
    }

    /**
     * 사용자 userId를 공연에 지금 시각으로 입장시킨다(R13). 선점이 목적이 아닌 대기열 밖의 테스트가 쓴다. {@link HoldRequests#hold}는 이것을 저절로 부른다.
     */
    protected void admit(long userId, long performanceId) {
        testQueues.admit(performanceId, userId);
    }

    @BeforeEach
    void resetSharedState() {
        clock.reset();
        toss.reset();
        toss.strictPayments(true);
        databaseCleaner.truncateAllTables();
        queueStore.reset();
        testQueues.clear();
        HoldRequests.useAdmission(testQueues::admit);
    }
}

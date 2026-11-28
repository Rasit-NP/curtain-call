package com.curtaincall.auth;

import static com.curtaincall.support.SignupRequests.read;
import static com.curtaincall.support.SignupRequests.signup;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.text.Normalizer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

import javax.sql.DataSource;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;

import com.curtaincall.support.DatabaseLocks;
import com.curtaincall.support.DatabaseLocks.Observed;
import com.curtaincall.support.IntegrationTest;

/**
 * 동시에 오는 회원가입(R8, spec 2.4). 같은 아이디나 같은 닉네임(NFC로 바꾸고 대소문자를 무시해 같은 것)으로 가입 요청이 동시에 오면 한 명만
 * 성공하고 나머지는 409 USERNAME_TAKEN 또는 409 NICKNAME_TAKEN이다. 500은 없어야 한다.
 *
 * <ul>
 *   <li>{@link CountDownLatch}로 여러 스레드를 동시에 출발시키고, 응답(상태와 code)과 DB 최종 상태(계정 수)를 함께 본다. 경합은 확률적으로
 *       일어나므로 반복마다 다른 아이디·닉네임으로 여러 번 돌린다.</li>
 *   <li>경합 순서를 시간에 기대지 않고 만드는 테스트도 둔다: 다른 연결이 같은 아이디·닉네임의 행을 넣고 커밋하지 않은 채로 가입 요청을 보내,
 *       가입 요청이 그 행을 기다리는 것을 PostgreSQL에서 확인한 뒤({@link DatabaseLocks}) 커밋하거나 되돌린다.</li>
 * </ul>
 */
class SignupConcurrencyTest extends IntegrationTest {

    private static final int REQUESTS = 10;
    private static final int REPETITIONS = 5;
    private static final String PASSWORD = "password1";
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private DatabaseLocks locks;

    @Test
    @DisplayName("R8: 같은 아이디로 가입 요청 10개가 동시에 오면 201은 1건, 나머지는 409 USERNAME_TAKEN이고 500은 없다(5회 반복)")
    void sameUsername() throws Exception {
        for (int round = 0; round < REPETITIONS; round++) {
            String username = "same-user" + round;
            int r = round;

            List<MvcResult> results = concurrently(i -> signup(username, PASSWORD, "닉" + r + "x" + i));

            assertOneCreatedRestConflict(results, "USERNAME_TAKEN");
            assertThat(count("SELECT count(*) FROM users WHERE username = ?", username)).isOne();
        }
    }

    @Test
    @DisplayName("R8: 아이디는 다르고 닉네임이 대소문자만 다르거나 같은 가입 요청 10개가 동시에 오면 201은 1건, 나머지는 409 NICKNAME_TAKEN이다(5회 반복)")
    void sameNicknameIgnoringCase() throws Exception {
        for (int round = 0; round < REPETITIONS; round++) {
            String nickname = "Kim" + round;
            int r = round;
            // Kim0, kim0, KIM0, kIm0, ... 를 섞는다.
            List<String> variants = List.of(nickname, nickname.toLowerCase(), nickname.toUpperCase(), "kIm" + round);

            List<MvcResult> results = concurrently(i -> signup("case" + r + "-" + i, PASSWORD, variants.get(i % variants.size())));

            assertOneCreatedRestConflict(results, "NICKNAME_TAKEN");
            assertThat(count("SELECT count(*) FROM users WHERE lower(nickname) = lower(?)", nickname)).isOne();
        }
    }

    @Test
    @DisplayName("R8: 아이디는 다르고 한글 닉네임을 NFC·NFD 형태로 섞은 가입 요청 10개가 동시에 오면 201은 1건, 나머지는 409 NICKNAME_TAKEN이다(5회 반복)")
    void sameNicknameInDifferentNormalForms() throws Exception {
        for (int round = 0; round < REPETITIONS; round++) {
            String nickname = "관객" + round;
            String decomposed = Normalizer.normalize(nickname, Normalizer.Form.NFD);
            int r = round;

            List<MvcResult> results = concurrently(i -> signup("nfc" + r + "-" + i, PASSWORD, i % 2 == 0 ? nickname : decomposed));

            assertOneCreatedRestConflict(results, "NICKNAME_TAKEN");
            assertThat(count("SELECT count(*) FROM users WHERE nickname = ?", nickname)).isOne();
            assertThat(count("SELECT count(*) FROM users WHERE nickname = ?", decomposed)).isZero();
        }
    }

    @Test
    @DisplayName("R8: 아이디와 닉네임이 모두 같은 가입 요청 10개가 동시에 와도 201은 1건이고, 나머지는 둘 다 겹치므로 409 USERNAME_TAKEN이다(5회 반복)")
    void sameUsernameAndNickname() throws Exception {
        for (int round = 0; round < REPETITIONS; round++) {
            String username = "both" + round;
            String nickname = "둘다" + round;

            List<MvcResult> results = concurrently(i -> signup(username, PASSWORD, nickname));

            assertOneCreatedRestConflict(results, "USERNAME_TAKEN");
            assertThat(count("SELECT count(*) FROM users WHERE username = ?", username)).isOne();
        }
    }

    @Test
    @DisplayName("R8: 아이디와 닉네임이 모두 다른 가입 요청 10개가 동시에 오면 모두 201이다")
    void differentAccountsAllSucceed() throws Exception {
        List<MvcResult> results = concurrently(i -> signup("user-" + i, PASSWORD, "관객" + i));

        assertThat(statuses(results)).hasSize(REQUESTS).containsOnly(201);
        assertThat(count("SELECT count(*) FROM users")).isEqualTo(REQUESTS);
    }

    @Test
    @DisplayName("R8: 같은 아이디의 행을 넣은 다른 트랜잭션이 커밋하지 않았으면 가입 요청은 기다리고, 그쪽이 커밋하면 500이 아니라 409 USERNAME_TAKEN이다")
    void waitsForUncommittedSameUsernameThenConflict() throws Exception {
        try (Connection other = dataSource.getConnection()) {
            insertUncommitted(other, "alice", "먼저온관객");

            Future<MvcResult> request = submit(signup("alice", PASSWORD, "나중관객"));
            assertThat(locks.awaitLockWaitersOrDone(1, LOCK_WAIT_TIMEOUT, request)).isEqualTo(Observed.WAITING_FOR_LOCK);
            other.commit();

            assertProblem(request.get(10, TimeUnit.SECONDS), 409, "USERNAME_TAKEN");
        }
        assertThat(count("SELECT count(*) FROM users")).isOne();
        assertThat(count("SELECT count(*) FROM users WHERE nickname = '먼저온관객'")).isOne();
    }

    @Test
    @DisplayName("R8: 대소문자만 다른 닉네임의 행을 넣은 다른 트랜잭션이 커밋하지 않았으면 가입 요청은 기다리고, 그쪽이 커밋하면 409 NICKNAME_TAKEN이다")
    void waitsForUncommittedSameNicknameThenConflict() throws Exception {
        try (Connection other = dataSource.getConnection()) {
            insertUncommitted(other, "alice", "Kim");

            Future<MvcResult> request = submit(signup("bobby", PASSWORD, "kim"));
            assertThat(locks.awaitLockWaitersOrDone(1, LOCK_WAIT_TIMEOUT, request)).isEqualTo(Observed.WAITING_FOR_LOCK);
            other.commit();

            assertProblem(request.get(10, TimeUnit.SECONDS), 409, "NICKNAME_TAKEN");
        }
        assertThat(count("SELECT count(*) FROM users")).isOne();
    }

    @Test
    @DisplayName("R8: 같은 아이디·닉네임의 행을 넣은 다른 트랜잭션이 되돌려지면 기다리던 가입 요청은 201로 가입된다")
    void waitsForUncommittedThenSucceedsAfterRollback() throws Exception {
        try (Connection other = dataSource.getConnection()) {
            insertUncommitted(other, "alice", "관객");

            Future<MvcResult> request = submit(signup("alice", PASSWORD, "관객"));
            assertThat(locks.awaitLockWaitersOrDone(1, LOCK_WAIT_TIMEOUT, request)).isEqualTo(Observed.WAITING_FOR_LOCK);
            other.rollback();

            assertThat(request.get(10, TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(201);
        }
        assertThat(count("SELECT count(*) FROM users WHERE username = 'alice'")).isOne();
    }

    private void insertUncommitted(Connection connection, String username, String nickname) throws Exception {
        connection.setAutoCommit(false);
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO users (username, password_hash, nickname) VALUES (?, '{noop}other-password', ?)")) {
            insert.setString(1, username);
            insert.setString(2, nickname);
            assertThat(insert.executeUpdate()).isOne();
        }
    }

    private Future<MvcResult> submit(RequestBuilder request) {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            return executor.submit(() -> mockMvc.perform(request).andReturn());
        } finally {
            executor.shutdown();
        }
    }

    private List<MvcResult> concurrently(IntFunction<RequestBuilder> requestOf) throws Exception {
        List<RequestBuilder> requests = IntStream.range(0, REQUESTS).mapToObj(requestOf).toList();
        ExecutorService executor = Executors.newFixedThreadPool(requests.size());
        CountDownLatch ready = new CountDownLatch(requests.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<MvcResult>> futures = new ArrayList<>();
            for (RequestBuilder request : requests) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return mockMvc.perform(request).andReturn();
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<MvcResult> results = new ArrayList<>();
            for (Future<MvcResult> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            executor.shutdownNow();
        }
    }

    private static void assertOneCreatedRestConflict(List<MvcResult> results, String code) {
        assertThat(statuses(results)).hasSize(REQUESTS).doesNotContain(500).containsOnly(201, 409)
                .filteredOn(status -> status == 201).hasSize(1);
        List<String> conflictCodes = results.stream()
                .filter(result -> result.getResponse().getStatus() == 409)
                .map(SignupConcurrencyTest::codeOf)
                .toList();
        assertThat(conflictCodes).hasSize(REQUESTS - 1).containsOnly(code);
    }

    private static void assertProblem(MvcResult result, int status, String code) {
        assertThat(result.getResponse().getStatus()).isEqualTo(status);
        assertThat(codeOf(result)).isEqualTo(code);
    }

    private static List<Integer> statuses(List<MvcResult> results) {
        return results.stream().map(result -> result.getResponse().getStatus()).toList();
    }

    private int count(String sql, Object... args) {
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class, args);
        return count == null ? 0 : count;
    }

    /** 오류 응답의 code. */
    private static String codeOf(MvcResult result) {
        return read(result, "$.code");
    }
}

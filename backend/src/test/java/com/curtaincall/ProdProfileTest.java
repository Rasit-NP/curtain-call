package com.curtaincall;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.sql.DataSource;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.curtaincall.auth.domain.NewAccount;
import com.curtaincall.payment.domain.TossPayments;
import com.curtaincall.payment.infra.FakeTossPayments;
import com.curtaincall.payment.infra.TossPaymentsClient;
import com.curtaincall.performance.infra.PerformanceGenerationScheduler;
import com.curtaincall.support.FreshDatabases;
import com.curtaincall.testsupport.api.TestDataResetController;
import com.curtaincall.testsupport.application.TestDataResetService;
import com.jayway.jsonpath.JsonPath;

/**
 * 운영(prod) 프로필로 애플리케이션을 띄워 배포 서버와 같은 설정을 확인한다(Issue #71, spec 6.9, 6.10, R6).
 *
 * <ul>
 *   <li>DB 접속 정보, JWT 서명 키, 토스 테스트 키는 운영처럼 환경변수 이름(DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET, TOSS_CLIENT_KEY, TOSS_SECRET_KEY)으로만 넘긴다.
 *       {@code @ServiceConnection}을 쓰지 않아 application.yml의 prod 문서가 실제로 쓰인다.</li>
 *   <li>DB는 빈 DB에서 시작해 prod 프로필의 Flyway 위치로 마이그레이션한다. test 프로필 컨텍스트와 DB를 나누고({@link FreshDatabases}),
 *       테이블을 비우지 않는다. 테스트는 이 클래스 안에서 데이터를 바꾸지 않는다.</li>
 *   <li>로그인과 토큰 사용은 실제 흐름(로그인 API로 받은 토큰)으로 한다.</li>
 *   <li>공연 주기 생성(Issue #73)은 prod에서 따로 설정하지 않아도 켜져, 컨텍스트가 뜰 때 운영 시계(시스템 UTC)로 앞으로의 공연을 만든다.</li>
 * </ul>
 */
@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("prod")
class ProdProfileTest {

    private static final FreshDatabases.Database DATABASE = FreshDatabases.create("prod_profile");
    /** 테스트 전용 값. 개발 키(이름에 dev)와 다른 32바이트 이상의 값이다. */
    private static final String JWT_SECRET = "prod-profile-test-signing-key-0123456789abcdef";
    /** 테스트 전용 가짜 토스 테스트 키(형식만 맞춘 값). 이 테스트는 토스를 부르지 않는다. */
    private static final String TOSS_CLIENT_KEY = "test_ck_prodprofiletest";
    private static final String TOSS_SECRET_KEY = "test_sk_prodprofiletest";
    private static final String DEMO_DATA = "classpath:db/demo/*.sql";
    private static final String RESET = "/api/test-support/reset";
    private static final String CHECK_IN_TRIAL = "/api/test-support/check-in-performance";
    private static final String STAFF_USERNAME = "staff.demo";
    private static final List<String> DEMO_USERNAMES = List.of("demo1", "demo2", "demo3", "demo4", "demo5");

    @DynamicPropertySource
    static void productionEnvironment(DynamicPropertyRegistry registry) {
        registry.add("DB_URL", DATABASE::jdbcUrl);
        registry.add("DB_USERNAME", DATABASE::username);
        registry.add("DB_PASSWORD", DATABASE::password);
        registry.add("JWT_SECRET", () -> JWT_SECRET);
        registry.add("TOSS_CLIENT_KEY", () -> TOSS_CLIENT_KEY);
        registry.add("TOSS_SECRET_KEY", () -> TOSS_SECRET_KEY);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private ApplicationContext context;

    @Autowired
    private Clock clock;

    @Test
    @DisplayName("prod 프로필의 토스 연동은 토스 테스트 모드 하나이고 가짜 토스는 없다: 결제창 TOSS와 환경변수의 화면용 키(spec 6.7.2, 6.7.5)")
    void prodUsesTossTestModeOnly() {
        assertThat(context.getBeansOfType(TossPayments.class)).hasSize(1);
        assertThat(context.getBean(TossPayments.class)).isInstanceOf(TossPaymentsClient.class);
        assertThat(context.getBeanNamesForType(FakeTossPayments.class)).isEmpty();
        assertThat(context.getBean(TossPayments.class).checkout()).isEqualTo(new TossPayments.Checkout(TossPayments.Gateway.TOSS, TOSS_CLIENT_KEY));
    }

    @Test
    @DisplayName("prod 프로필로 환경변수의 DB에 붙어 뜨고, GET /actuator/health는 200 {\"status\":\"UP\"}이다")
    void startsWithProdProfileAndHealthIsUp() throws Exception {
        assertThat(context.getEnvironment().getActiveProfiles()).containsExactly("prod");
        assertThat(jdbcTemplate.queryForObject("SELECT current_database()", String.class))
                .isEqualTo(DATABASE.jdbcUrl().substring(DATABASE.jdbcUrl().lastIndexOf('/') + 1));

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"UP\"}", JsonCompareMode.STRICT));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"demo1", "demo2", "demo3", "demo4", "demo5"})
    @DisplayName("운영 시연 계정 demo1~demo5는 비밀번호 demo1234로 로그인되고, 응답의 닉네임은 가입 규칙에 맞는다")
    void demoAccountsCanLogIn(String username) throws Exception {
        String body = login(username, "demo1234")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andReturn().getResponse().getContentAsString();

        String nickname = JsonPath.read(body, "$.nickname");
        assertThat(NewAccount.parse(username, "demo1234", nickname)).as("닉네임 %s", nickname)
                .hasValueSatisfying(account -> assertThat(account.nickname()).isEqualTo(nickname));
    }

    @Test
    @DisplayName("운영 시연 계정과 직원 계정의 닉네임은 대소문자를 무시해도 서로 겹치지 않는다")
    void demoNicknamesAreDistinct() {
        assertThat(jdbcTemplate.queryForObject("SELECT count(DISTINCT lower(nickname)) FROM users WHERE nickname IS NOT NULL", Integer.class))
                .isEqualTo(DEMO_USERNAMES.size() + 1);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "e2e-user1, e2e-pass1",
            "e2e-user2, e2e-pass2",
            "demo, demo1234",
    })
    @DisplayName("운영에는 E2E 계정과 로컬 시드의 시연 계정(demo)이 없어 로그인되지 않는다(401 INVALID_CREDENTIALS)")
    void nonProdSeedAccountsCannotLogIn(String username, String password) throws Exception {
        expectProblem(login(username, password), 401, "INVALID_CREDENTIALS");
    }

    @Test
    @DisplayName("운영 DB의 계정은 시연 계정 다섯 개와 직원 계정(staff.demo) 하나뿐이다(spec 2.5, #173)")
    void onlyDemoAccountsExist() {
        List<String> expected = new java.util.ArrayList<>(DEMO_USERNAMES);
        expected.add(STAFF_USERNAME);
        assertThat(jdbcTemplate.queryForList("SELECT username FROM users ORDER BY username", String.class))
                .isEqualTo(expected);
    }

    @Test
    @DisplayName("운영 시연 데이터의 직원 계정은 staff.demo / staff1234로 로그인되고 응답의 닉네임은 '입장 직원', staff는 true이며 모든 공연장을 맡는다. 시연 계정은 staff가 false다(spec 2.5, 결정 0702의 8번)")
    void demoStaffAccount() throws Exception {
        login(STAFF_USERNAME, "staff1234")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("입장 직원"))
                .andExpect(jsonPath("$.staff").value(true));
        login("demo1", "demo1234").andExpect(status().isOk()).andExpect(jsonPath("$.staff").value(false));
        assertThat(jdbcTemplate.queryForList("""
                SELECT u.username || ' ' || s.all_venues FROM staff_members s JOIN users u ON u.id = s.user_id""", String.class))
                .containsExactly(STAFF_USERNAME + " true");
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM staff_venues", Integer.class)).isZero();
    }

    @Test
    @DisplayName("R6: prod 프로필에서 POST /api/test-support/check-in-performance는 등록되지 않아 토큰 없이 401 AUTH_REQUIRED, 유효한 토큰이면 404 NOT_FOUND이고 회차를 만들지 않는다")
    void checkInTrialIsNotRegistered() throws Exception {
        Integer before = jdbcTemplate.queryForObject("SELECT count(*) FROM performances", Integer.class);
        expectProblem(mockMvc.perform(post(CHECK_IN_TRIAL)), 401, "AUTH_REQUIRED");
        String token = JsonPath.read(login("demo1", "demo1234").andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.accessToken");
        expectProblem(mockMvc.perform(post(CHECK_IN_TRIAL).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)), 404, "NOT_FOUND");
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM performances", Integer.class)).isEqualTo(before);
        assertThat(context.getBeanNamesForType(com.curtaincall.testsupport.api.CheckInTrialController.class)).isEmpty();
    }

    @Test
    @DisplayName("운영 DB에는 배치가 서로 다른 공연장이 2곳 이상 있고 통로나 빈자리가 있는 배치가 있다. 시연 데이터 스크립트는 공연과 공연 좌석을 넣지 않는다")
    void venuesWithoutPerformancesInDemoData() throws IOException {
        Integer distinctLayouts = jdbcTemplate.queryForObject("""
                SELECT count(DISTINCT layout) FROM (
                    SELECT string_agg(seat_row || '-' || seat_number || '@' || grid_row || ',' || grid_column, ' '
                                      ORDER BY grid_row, grid_column) AS layout
                    FROM venue_seats GROUP BY venue_id
                ) AS layouts""", Integer.class);
        assertThat(distinctLayouts).isGreaterThanOrEqualTo(2);

        Integer venuesWithGaps = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM (
                    SELECT venue_id FROM venue_seats GROUP BY venue_id
                    HAVING count(*) < max(grid_row) * max(grid_column)
                ) AS gapped""", Integer.class);
        assertThat(venuesWithGaps).isPositive();

        Integer venuesWithoutSeats = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM venues v WHERE NOT EXISTS (SELECT 1 FROM venue_seats s WHERE s.venue_id = v.id)""",
                Integer.class);
        assertThat(venuesWithoutSeats).isZero();

        // 운영의 공연은 시연 데이터가 아니라 공연 주기 생성이 만든다(결정 0211, Issue #73). 시작할 때 생성기가 돌므로 DB의 공연 수로는 볼 수 없어
        // 스크립트가 공연·공연 좌석 테이블에 쓰지 않는지 본다.
        for (Resource script : new PathMatchingResourcePatternResolver().getResources(DEMO_DATA)) {
            String sql = script.getContentAsString(StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
            assertThat(sql).as(script.getFilename()).doesNotContain("into performances").doesNotContain("into seats");
        }
    }

    @Test
    @DisplayName("prod로 뜨면 따로 설정하지 않아도 공연 주기 생성이 돌아, 공연장마다 시작 전 공연이 있고 공연 좌석은 공연장 배치와 같으며 포스터가 있는 작품을 가리킨다(Issue #73, #83, #96)")
    void upcomingPerformancesAreGeneratedAtStartup() throws Exception {
        assertThat(context.getBeanNamesForType(PerformanceGenerationScheduler.class)).hasSize(1);
        Timestamp now = Timestamp.from(clock.instant());

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM performances WHERE starts_at <= ?", Integer.class, now))
                .as("시작한 공연").isZero();
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM venues v WHERE NOT EXISTS (SELECT 1 FROM performances p WHERE p.venue_id = v.id)""", Integer.class))
                .as("공연이 없는 공연장").isZero();
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM (
                    (SELECT p.id, s.seat_row, s.seat_number, s.grid_row, s.grid_column
                       FROM performances p JOIN seats s ON s.performance_id = p.id
                     EXCEPT
                     SELECT p.id, v.seat_row, v.seat_number, v.grid_row, v.grid_column
                       FROM performances p JOIN venue_seats v ON v.venue_id = p.venue_id)
                    UNION ALL
                    (SELECT p.id, v.seat_row, v.seat_number, v.grid_row, v.grid_column
                       FROM performances p JOIN venue_seats v ON v.venue_id = p.venue_id
                     EXCEPT
                     SELECT p.id, s.seat_row, s.seat_number, s.grid_row, s.grid_column
                       FROM performances p JOIN seats s ON s.performance_id = p.id)
                ) AS mismatches""", Integer.class)).as("배치와 다른 공연 좌석").isZero();
        // 포스터는 작품에 있다(Issue #96). 모든 공연이 작품을 가리키고 그 작품에 포스터가 있어야 한다.
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM performances p LEFT JOIN works w ON w.id = p.work_id WHERE w.poster_url IS NULL""", Integer.class))
                .as("포스터가 없는 공연(Issue #83)").isZero();
        mockMvc.perform(get("/api/performances"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", not(empty())));
        mockMvc.perform(get("/api/works"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", not(empty())));
    }

    @Test
    @DisplayName("시연 데이터 스크립트를 이미 들어간 DB에 다시 실행해도 계정·공연장·배치가 늘거나 바뀌지 않는다(운영 데이터를 덮어쓰지 않는다)")
    void demoDataScriptsAreIdempotent() throws IOException {
        Resource[] scripts = new PathMatchingResourcePatternResolver().getResources(DEMO_DATA);
        assertThat(scripts).as(DEMO_DATA).isNotEmpty();
        Arrays.sort(scripts, Comparator.comparing(Resource::getFilename));
        Map<String, List<Map<String, Object>>> before = snapshotDemoData();

        new ResourceDatabasePopulator(scripts).execute(dataSource);

        assertThat(snapshotDemoData()).isEqualTo(before);
    }

    @Test
    @DisplayName("R6: prod 프로필에서 POST /api/test-support/reset은 토큰이 없으면 401 AUTH_REQUIRED다")
    void resetWithoutTokenIsAuthRequired() throws Exception {
        expectProblem(mockMvc.perform(post(RESET)), 401, "AUTH_REQUIRED")
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")));
    }

    @Test
    @DisplayName("R6: prod 프로필에서 POST /api/test-support/reset은 시연 계정으로 로그인한 유효한 토큰이 있어도 404 NOT_FOUND이고 데이터를 지우지 않는다")
    void resetWithValidTokenIsNotFound() throws Exception {
        String token = JsonPath.read(login("demo1", "demo1234")
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.accessToken");
        Map<String, List<Map<String, Object>>> before = snapshotDemoData();

        expectProblem(mockMvc.perform(post(RESET).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)),
                404, "NOT_FOUND");

        assertThat(snapshotDemoData()).isEqualTo(before);
    }

    @Test
    @DisplayName("prod 프로필의 실제 컨텍스트에는 초기화 컨트롤러와 서비스가 등록되지 않는다")
    void resetBeansAreNotRegistered() {
        assertThat(context.getBeanNamesForType(TestDataResetController.class)).isEmpty();
        assertThat(context.getBeanNamesForType(TestDataResetService.class)).isEmpty();
    }

    private ResultActions login(String username, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"));
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result
                .andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.detail").isNotEmpty());
    }

    /** 시연 데이터가 넣는 테이블의 모든 행(id 포함). */
    private Map<String, List<Map<String, Object>>> snapshotDemoData() {
        return Map.of(
                "users", jdbcTemplate.queryForList("SELECT * FROM users ORDER BY id"),
                "staff_members", jdbcTemplate.queryForList("SELECT * FROM staff_members ORDER BY user_id"),
                "venues", jdbcTemplate.queryForList("SELECT * FROM venues ORDER BY id"),
                "venue_seats", jdbcTemplate.queryForList("SELECT * FROM venue_seats ORDER BY id"));
    }
}

package com.curtaincall.auth.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.ResultActions;

import com.curtaincall.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;

/** spec 6.1 로그인. 오류 표의 순서: 400 INVALID_INPUT → 401 INVALID_CREDENTIALS. */
class LoginApiTest extends IntegrationTest {

    private static final String LOGIN = "/api/auth/login";
    private static final String PASSWORD = "correct-password";

    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private long userId;

    @BeforeEach
    void createUser() {
        userId = testUsers.create("alice", PASSWORD, "앨리스");
    }

    @Test
    @DisplayName("로그인에 성공하면 200과 accessToken, expiresIn 3600, 그 계정의 nickname, 회원이면 staff false를 준다(spec 6.1, #173)")
    void loginSucceeds() throws Exception {
        String body = login("{\"username\":\"alice\",\"password\":\"" + PASSWORD + "\"}")
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.*", hasSize(4)))
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.nickname").value("앨리스"))
                .andExpect(jsonPath("$.staff").value(false))
                .andReturn().getResponse().getContentAsString();

        // spec 3.2: sub는 사용자 id(문자열), exp는 발급 시각(주입한 시계) + 1시간.
        Jwt token = jwtDecoder.decode(JsonPath.read(body, "$.accessToken"));
        assertThat(token.getSubject()).isEqualTo(String.valueOf(userId));
        assertThat(token.getIssuedAt()).isEqualTo(clock.instant());
        assertThat(token.getExpiresAt()).isEqualTo(clock.instant().plus(Duration.ofHours(1)));
        assertThat(token.getHeaders()).containsEntry("alg", "HS256");
    }

    @Test
    @DisplayName("직원 계정으로 로그인하면 staff가 true이고, 마침표가 든 직원 아이디(staff.demo 모양)로 로그인할 수 있다(spec 6.1, #173)")
    void staffLoginHasStaffTrue() throws Exception {
        long staffId = testUsers.create("usher.one", PASSWORD, "안내원");
        jdbcTemplate.update("INSERT INTO staff_members (user_id, all_venues) VALUES (?, true)", staffId);

        login("{\"username\":\"usher.one\",\"password\":\"" + PASSWORD + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.*", hasSize(4)))
                .andExpect(jsonPath("$.nickname").value("안내원"))
                .andExpect(jsonPath("$.staff").value(true));
        login("{\"username\":\"alice\",\"password\":\"" + PASSWORD + "\"}").andExpect(jsonPath("$.staff").value(false));
    }

    @Test
    @DisplayName("없는 아이디와 틀린 비밀번호는 구분하지 않고 모두 401 INVALID_CREDENTIALS다")
    void wrongCredentials() throws Exception {
        String unknownUser = expectProblem(login("{\"username\":\"nobody\",\"password\":\"" + PASSWORD + "\"}"),
                401, "INVALID_CREDENTIALS");
        String wrongPassword = expectProblem(login("{\"username\":\"alice\",\"password\":\"wrong-password\"}"),
                401, "INVALID_CREDENTIALS");

        assertThat(JsonPath.<String>read(unknownUser, "$.detail")).isEqualTo(JsonPath.read(wrongPassword, "$.detail"));
    }

    @Test
    @DisplayName("아이디 대소문자나 앞뒤 공백이 다르면 다른 아이디로 보고 401 INVALID_CREDENTIALS다")
    void usernameIsExact() throws Exception {
        expectProblem(login("{\"username\":\"Alice\",\"password\":\"" + PASSWORD + "\"}"), 401, "INVALID_CREDENTIALS");
        expectProblem(login("{\"username\":\" alice\",\"password\":\"" + PASSWORD + "\"}"), 401, "INVALID_CREDENTIALS");
    }

    @Test
    @DisplayName("비밀번호가 BCrypt 한도(72바이트)를 넘어도 500이 아니라 401 INVALID_CREDENTIALS다(한글 30자처럼 글자 수는 적어도 72바이트를 넘는 경우 포함)")
    void overlongPasswordIsInvalidCredentials() throws Exception {
        String longPassword = PASSWORD + "x".repeat(100);
        // UTF-8로 한 글자 3바이트라 30자가 90바이트다. 가입 규칙은 한글 비밀번호를 받지 않지만 로그인은 받은 값을 그대로 비교한다.
        String multibytePassword = "가".repeat(30);

        for (String overlong : new String[] {longPassword, multibytePassword}) {
            expectProblem(login("{\"username\":\"alice\",\"password\":\"" + overlong + "\"}"), 401, "INVALID_CREDENTIALS");
            expectProblem(login("{\"username\":\"nobody\",\"password\":\"" + overlong + "\"}"), 401, "INVALID_CREDENTIALS");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"password\":\"" + PASSWORD + "\"}",
            "{\"username\":\"alice\"}",
            "{\"username\":\"\",\"password\":\"" + PASSWORD + "\"}",
            "{\"username\":\"alice\",\"password\":\"\"}",
            "{\"username\":\"   \",\"password\":\"" + PASSWORD + "\"}",
            "{\"username\":\"alice\",\"password\":\" \\t \"}",
            "{\"username\":null,\"password\":null}",
            "{}",
    })
    @DisplayName("아이디나 비밀번호가 없거나 비었거나 공백뿐이면 400 INVALID_INPUT이다")
    void blankFields(String body) throws Exception {
        expectProblem(login(body), 400, "INVALID_INPUT");
    }

    // 아이디 "true"(비밀번호는 alice와 같다)와 비밀번호가 "12345678"인 bobby가 있어, 숫자·불리언을 문자열로 바꿔 받으면 로그인에 성공하는 값이다(결정 0540).
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "{\"username\":true,\"password\":\"" + PASSWORD + "\"}",
            "{\"username\":\"bobby\",\"password\":12345678}",
            "{\"username\":\"nobody\",\"password\":12345678}",
            "{\"username\":12345678,\"password\":\"" + PASSWORD + "\"}",
            "{\"username\":\"alice\",\"password\":true}",
            "{\"username\":[\"alice\"],\"password\":\"" + PASSWORD + "\"}",
            "{\"username\":\"bobby\",\"password\":[\"12345678\"]}",
            "{\"username\":{\"value\":\"alice\"},\"password\":\"" + PASSWORD + "\"}",
            "{\"username\":\"bobby\",\"password\":{\"value\":\"12345678\"}}",
    })
    @DisplayName("아이디나 비밀번호가 JSON 문자열이 아니면(숫자, 불리언, 배열, 객체) 아이디가 있든 없든 문자열로 바꿔 비교하지 않고 400 INVALID_INPUT이다")
    void nonStringFieldsAreInvalidInput(String body) throws Exception {
        testUsers.create("true", PASSWORD);
        testUsers.create("bobby", "12345678");

        expectProblem(login(body), 400, "INVALID_INPUT");
    }

    @Test
    @DisplayName("본문이 없거나 올바른 JSON이 아니면 400 INVALID_INPUT이다")
    void malformedBody() throws Exception {
        expectProblem(login(""), 400, "INVALID_INPUT");
        expectProblem(login("{\"username\":"), 400, "INVALID_INPUT");
    }

    private ResultActions login(String body) throws Exception {
        return mockMvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String expectProblem(ResultActions result, int status, String code) throws Exception {
        return result
                .andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andReturn().getResponse().getContentAsString();
    }
}

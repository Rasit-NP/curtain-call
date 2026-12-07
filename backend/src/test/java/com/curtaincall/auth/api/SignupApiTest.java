package com.curtaincall.auth.api;

import static com.curtaincall.support.SignupRequests.login;
import static com.curtaincall.support.SignupRequests.read;
import static com.curtaincall.support.SignupRequests.signup;
import static com.curtaincall.support.SignupRequests.signupWithBody;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.text.Normalizer;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.curtaincall.support.IntegrationTest;

/**
 * 회원가입 API(spec 6.11, Issue #83). 오류 표의 순서: 400 INVALID_INPUT → 409 USERNAME_TAKEN → 409 NICKNAME_TAKEN.
 * 입력 규칙의 경계값은 {@code NewAccountTest}(단위)가 모두 보고, 여기서는 API까지 이어지는지 대표 값으로 본다.
 * 동시에 오는 요청(R8)은 {@code SignupConcurrencyTest}가 본다.
 */
class SignupApiTest extends IntegrationTest {

    private static final String PASSWORD = "password1";

    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    @DisplayName("가입하면 201과 로그인 응답과 같은 모양(accessToken, expiresIn 3600, nickname, staff false)을 주고, 계정은 해시한 비밀번호와 닉네임으로 생긴다")
    void signupSucceeds() throws Exception {
        MvcResult result = mockMvc.perform(signup("alice", PASSWORD, "관객"))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.*", hasSize(4)))
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.nickname").value("관객"))
                .andExpect(jsonPath("$.staff").value(false))
                .andReturn();

        Map<String, Object> user = jdbcTemplate.queryForMap("SELECT id, nickname, password_hash FROM users WHERE username = 'alice'");
        assertThat(user.get("nickname")).isEqualTo("관객");
        String hash = (String) user.get("password_hash");
        assertThat(hash).startsWith("{bcrypt}").doesNotContain(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, hash)).isTrue();

        // spec 3.2: 가입 응답의 토큰도 로그인 토큰과 같다(sub는 새 사용자 id, exp는 발급 시각 + 1시간).
        Jwt token = jwtDecoder.decode(read(result, "$.accessToken"));
        assertThat(token.getSubject()).isEqualTo(String.valueOf(user.get("id")));
        assertThat(token.getExpiresAt()).isEqualTo(clock.instant().plus(Duration.ofHours(1)));
    }

    @Test
    @DisplayName("R6: 가입 응답으로 받은 토큰으로 곧바로 인증이 필요한 API(내 예매)를 부를 수 있다")
    void signupTokenAuthenticates() throws Exception {
        String token = read(mockMvc.perform(signup("alice", PASSWORD, "관객")).andExpect(status().isCreated()).andReturn(),
                "$.accessToken");

        mockMvc.perform(get("/api/reservations").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    @DisplayName("가입한 계정으로 로그인하면 200이고 응답에 입력한 대소문자 그대로의 닉네임이 있다")
    void loginAfterSignupHasNickname() throws Exception {
        mockMvc.perform(signup("alice", PASSWORD, "KimLee")).andExpect(status().isCreated());

        mockMvc.perform(login("alice", PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.*", hasSize(4)))
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.nickname").value("KimLee"))
                .andExpect(jsonPath("$.staff").value(false));
    }

    @ParameterizedTest(name = "{0} / {1} / {2}")
    @CsvSource({
            "abcd, password, 관객", // 아이디 4자
            "abcdefghijklmnopqrst, password, 관객", // 아이디 20자
            "alice, abcdefgh, 관객", // 비밀번호 8자
            "alice, 0123456789012345678901234567890123456789012345678901234567890123, 관객", // 비밀번호 64자
            "alice, password, 가나", // 닉네임 2자
            "alice, password, 가나다라마바사아자차", // 닉네임 10자
            "a1-_, P@ss!w0rd~, Ab12", // 아이디의 -·_, 비밀번호의 기호
    })
    @DisplayName("규칙의 경계값(아이디 4·20자, 비밀번호 8·64자, 닉네임 2·10자)은 201로 가입된다")
    void boundaryValuesAreAccepted(String username, String password, String nickname) throws Exception {
        mockMvc.perform(signup(username, password, nickname)).andExpect(status().isCreated());

        assertThat(userCount()).isOne();
    }

    @ParameterizedTest(name = "{0} / {1} / {2}")
    @CsvSource(delimiter = '|', value = {
            "abc|password|관객", // 아이디 3자
            "abcdefghijklmnopqrstu|password|관객", // 아이디 21자
            "Alice|password|관객", // 대문자가 섞인 아이디
            "ali ce|password|관객", // 공백이 있는 아이디
            "1alice|password|관객", // 첫 글자가 숫자
            "alice|abcdefg|관객", // 비밀번호 7자
            "alice|01234567890123456789012345678901234567890123456789012345678901234|관객", // 비밀번호 65자
            "alice|ㅔㅁㄴㄴㅈㅐㄱㅇ|관객", // 한글 입력 상태로 친 비밀번호
            "alice|pass word|관객", // 공백이 있는 비밀번호
            "alice123|alice123|관객", // 아이디와 같은 비밀번호
            "alice|password|가", // 닉네임 1자
            "alice|password|가나다라마바사아자차카", // 닉네임 11자
            "alice|password|ㄱㄴㄷ", // 자음만 있는 닉네임
            "alice|password|관 객", // 공백이 있는 닉네임
            "alice|password|관객!", // 특수문자가 있는 닉네임
    })
    @DisplayName("규칙에 맞지 않는 아이디·비밀번호·닉네임은 400 INVALID_INPUT이고 계정이 생기지 않는다")
    void invalidValuesAreRejected(String username, String password, String nickname) throws Exception {
        expectProblem(mockMvc.perform(signup(username, password, nickname)), 400, "INVALID_INPUT");

        assertThat(userCount()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"password\":\"password\",\"nickname\":\"관객\"}",
            "{\"username\":\"alice\",\"nickname\":\"관객\"}",
            "{\"username\":\"alice\",\"password\":\"password\"}",
            "{\"username\":null,\"password\":\"password\",\"nickname\":\"관객\"}",
            "{\"username\":\"alice\",\"password\":\"password\",\"nickname\":\"\"}",
            "{\"username\":\"alice\",\"password\":\"password\",\"nickname\":[\"관객\"]}",
            "{}",
            "",
            "{\"username\":",
    })
    @DisplayName("항목이 없거나 null·빈 값·문자열이 아닌 값이거나, 본문이 올바른 JSON이 아니면 400 INVALID_INPUT이다")
    void missingOrMalformed(String body) throws Exception {
        expectProblem(mockMvc.perform(signupWithBody(body)), 400, "INVALID_INPUT");

        assertThat(userCount()).isZero();
    }

    // 숫자·불리언은 Jackson이 "true"·"12345678"처럼 문자열로 바꿔 받으면 규칙을 통과하는 값을 골랐다(결정 0540). 아이디는 영문 소문자로 시작해야 해서
    // 바꿔 받은 숫자가 규칙에서 걸리지만, 규칙보다 먼저 본문을 읽을 때 거절하는지 함께 본다.
    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource(delimiter = '|', value = {
            "username|true",
            "username|12345678",
            "username|[\"alice\"]",
            "username|{\"value\":\"alice\"}",
            "password|12345678",
            "password|true",
            "password|[\"password1\"]",
            "password|{\"value\":\"password1\"}",
            "nickname|1234",
            "nickname|true",
            "nickname|[\"관객\"]",
            "nickname|{\"value\":\"관객\"}",
    })
    @DisplayName("항목이 JSON 문자열이 아니면(숫자, 불리언, 배열, 객체) 문자열로 바꿔 받지 않고 400 INVALID_INPUT이며 계정이 생기지 않는다")
    void nonStringValuesAreRejected(String field, String json) throws Exception {
        expectProblem(mockMvc.perform(signupWithBody(bodyWith(field, json))), 400, "INVALID_INPUT");

        assertThat(userCount()).isZero();
    }

    @Test
    @DisplayName("R8: 이미 있는 아이디·닉네임과 같은 값을 문자열이 아닌 JSON 값(true, 1234)으로 보내면 409가 아니라 400 INVALID_INPUT이다")
    void nonStringTakenValuesAreInvalidInputNotConflict() throws Exception {
        mockMvc.perform(signup("true", PASSWORD, "1234")).andExpect(status().isCreated());

        expectProblem(mockMvc.perform(signupWithBody(bodyWith("username", "true"))), 400, "INVALID_INPUT");
        expectProblem(mockMvc.perform(signupWithBody(bodyWith("nickname", "1234"))), 400, "INVALID_INPUT");

        assertThat(userCount()).isOne();
    }

    @Test
    @DisplayName("R8: 아이디와 닉네임이 모두 다르면 이미 있는 계정과 상관없이 가입된다")
    void differentUsernameAndNicknameSucceed() throws Exception {
        mockMvc.perform(signup("alice", PASSWORD, "관객")).andExpect(status().isCreated());
        mockMvc.perform(signup("bobby", PASSWORD, "관객2")).andExpect(status().isCreated());

        assertThat(userCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("R8: 이미 있는 아이디로 가입하면 409 USERNAME_TAKEN이고 계정이 늘지 않는다")
    void usernameTaken() throws Exception {
        mockMvc.perform(signup("alice", PASSWORD, "관객")).andExpect(status().isCreated());

        String body = expectProblem(mockMvc.perform(signup("alice", "other-password", "다른관객")), 409, "USERNAME_TAKEN");

        assertThat(field(body, "$.detail")).isEqualTo("이미 사용 중인 아이디입니다.");
        assertThat(userCount()).isOne();
        assertThat(nicknameOf("alice")).isEqualTo("관객");
    }

    @Test
    @DisplayName("R8: 이미 있는 닉네임으로 가입하면 409 NICKNAME_TAKEN이고 계정이 늘지 않는다")
    void nicknameTaken() throws Exception {
        mockMvc.perform(signup("alice", PASSWORD, "관객")).andExpect(status().isCreated());

        String body = expectProblem(mockMvc.perform(signup("bobby", PASSWORD, "관객")), 409, "NICKNAME_TAKEN");

        assertThat(field(body, "$.detail")).isEqualTo("이미 사용 중인 닉네임입니다.");
        assertThat(userCount()).isOne();
    }

    @ParameterizedTest
    @ValueSource(strings = {"kim", "KIM", "kIm"})
    @DisplayName("R8: 닉네임은 대소문자를 무시하고 같은지 판정한다(Kim이 있으면 kim·KIM·kIm은 409 NICKNAME_TAKEN)")
    void nicknameIgnoresCase(String sameIgnoringCase) throws Exception {
        mockMvc.perform(signup("alice", PASSWORD, "Kim")).andExpect(status().isCreated());

        expectProblem(mockMvc.perform(signup("bobby", PASSWORD, sameIgnoringCase)), 409, "NICKNAME_TAKEN");

        assertThat(userCount()).isOne();
        assertThat(nicknameOf("alice")).isEqualTo("Kim");
    }

    @Test
    @DisplayName("R8: NFC가 아닌 형태로 보낸 한글 닉네임은 NFC로 저장하고, NFC 닉네임과 같은 닉네임으로 판정한다(어느 쪽이 먼저여도 409 NICKNAME_TAKEN)")
    void nicknameIsComparedAfterNfc() throws Exception {
        String decomposed = Normalizer.normalize("관객", Normalizer.Form.NFD);

        mockMvc.perform(signup("alice", PASSWORD, decomposed))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nickname").value("관객"));
        assertThat(nicknameOf("alice")).isEqualTo("관객");
        expectProblem(mockMvc.perform(signup("bobby", PASSWORD, "관객")), 409, "NICKNAME_TAKEN");
        expectProblem(mockMvc.perform(signup("carol", PASSWORD, decomposed)), 409, "NICKNAME_TAKEN");

        assertThat(userCount()).isOne();
    }

    @Test
    @DisplayName("R8: 아이디와 닉네임이 둘 다 겹치면 409 USERNAME_TAKEN 하나만 준다")
    void bothTakenIsUsernameTaken() throws Exception {
        mockMvc.perform(signup("alice", PASSWORD, "관객")).andExpect(status().isCreated());
        mockMvc.perform(signup("bobby", PASSWORD, "관객2")).andExpect(status().isCreated());

        // 아이디는 alice와, 닉네임은 bob과 겹친다. 둘 다 alice와 겹치는 경우도 같다.
        expectProblem(mockMvc.perform(signup("alice", PASSWORD, "관객2")), 409, "USERNAME_TAKEN");
        expectProblem(mockMvc.perform(signup("alice", PASSWORD, "관객")), 409, "USERNAME_TAKEN");
    }

    @Test
    @DisplayName("입력 검증(400)이 중복 검사(409)보다 먼저다: 이미 있는 아이디·닉네임이라도 규칙에 맞지 않으면 400 INVALID_INPUT이다")
    void invalidInputComesBeforeConflicts() throws Exception {
        mockMvc.perform(signup("alice123", PASSWORD, "관객")).andExpect(status().isCreated());

        expectProblem(mockMvc.perform(signup("alice123", "alice123", "관객")), 400, "INVALID_INPUT");
        expectProblem(mockMvc.perform(signup("alice123", "short", "관객")), 400, "INVALID_INPUT");
    }

    /** 규칙에 맞는 가입 본문(alice, password1, 관객)에서 항목 하나만 JSON 값 그대로 바꾼다. */
    private static String bodyWith(String field, String json) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("username", "\"alice\"");
        fields.put("password", "\"" + PASSWORD + "\"");
        fields.put("nickname", "\"관객\"");
        fields.put(field, json);
        return fields.entrySet().stream()
                .map(entry -> "\"" + entry.getKey() + "\":" + entry.getValue())
                .collect(Collectors.joining(",", "{", "}"));
    }

    private int userCount() {
        Integer count = jdbcTemplate.queryForObject("SELECT count(*) FROM users", Integer.class);
        return count == null ? 0 : count;
    }

    private String nicknameOf(String username) {
        return jdbcTemplate.queryForObject("SELECT nickname FROM users WHERE username = ?", String.class, username);
    }

    private static String field(String body, String path) {
        return com.jayway.jsonpath.JsonPath.read(body, path);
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

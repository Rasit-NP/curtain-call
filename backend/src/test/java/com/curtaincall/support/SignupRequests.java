package com.curtaincall.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.io.UnsupportedEncodingException;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

/**
 * 회원가입 API({@code POST /api/auth/signup}, spec 6.11)와 로그인 API(spec 6.1) 요청 도우미. 둘 다 공개 API라 토큰을 붙이지 않는다.
 */
public final class SignupRequests {

    public static final String SIGNUP = "/api/auth/signup";
    public static final String LOGIN = "/api/auth/login";

    private SignupRequests() {
    }

    /** spec 6.11 요청: {@code {"username", "password", "nickname"}}. */
    public static MockHttpServletRequestBuilder signup(String username, String password, String nickname) {
        return post(SIGNUP).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":" + quote(username) + ",\"password\":" + quote(password) + ",\"nickname\":" + quote(nickname) + "}");
    }

    /** 본문을 그대로 보내는 회원가입 요청. */
    public static MockHttpServletRequestBuilder signupWithBody(String body) {
        return post(SIGNUP).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    /** spec 6.1 요청. */
    public static MockHttpServletRequestBuilder login(String username, String password) {
        return post(LOGIN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":" + quote(username) + ",\"password\":" + quote(password) + "}");
    }

    /** 응답 본문의 값 하나. */
    public static <T> T read(MvcResult result, String path) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(), path);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** JSON 문자열 값. 따옴표, 역슬래시, 제어 문자만 이스케이프한다(그 밖의 문자는 UTF-8 그대로). */
    public static String quote(String value) {
        StringBuilder json = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            if (c == '"' || c == '\\') {
                json.append('\\').append(c);
            } else if (c < 0x20 || c == 0x7F) {
                json.append(String.format("\\u%04x", (int) c));
            } else {
                json.append(c);
            }
        }
        return json.append('"').toString();
    }
}

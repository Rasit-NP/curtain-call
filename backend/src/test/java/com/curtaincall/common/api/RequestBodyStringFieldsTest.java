package com.curtaincall.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * 요청 본문(@RequestBody)의 문자열 항목은 모두 {@link StrictStringDeserializer}로 읽는다(결정 0541). Jackson은 문자열 항목에 온 숫자·불리언을
 * {@code "123"}·{@code "true"}로 바꿔 받으므로, 붙이지 않은 항목이 생기면 명세의 '문자열이 아니면 400'을 어긴다(#112의 선물, #137의 회원가입·로그인).
 * 새 요청 DTO에 문자열 항목을 더하고 붙이지 않으면 이 테스트가 실패한다.
 */
class RequestBodyStringFieldsTest {

    @Test
    @DisplayName("모든 컨트롤러의 요청 본문 record에 있는 String 항목은 StrictStringDeserializer로 읽는다")
    void everyRequestBodyStringFieldIsStrict() throws Exception {
        Set<Class<?>> requestBodies = requestBodyTypes();
        List<String> stringFields = new ArrayList<>();
        List<String> lenient = new ArrayList<>();

        for (Class<?> type : requestBodies) {
            assertThat(type.isRecord()).as("요청 본문은 record DTO다: %s", type.getName()).isTrue();
            for (RecordComponent component : type.getRecordComponents()) {
                if (component.getType() != String.class) {
                    continue;
                }
                String name = type.getSimpleName() + "." + component.getName();
                stringFields.add(name);
                JsonDeserialize annotation = type.getDeclaredField(component.getName()).getAnnotation(JsonDeserialize.class);
                if (annotation == null || annotation.using() != StrictStringDeserializer.class) {
                    lenient.add(name);
                }
            }
        }

        // 검사할 것을 찾지 못해 통과하는 일이 없게, 지금 있는 문자열 항목이 모두 잡히는지 함께 본다.
        assertThat(stringFields).contains(
                "SignupRequest.username", "SignupRequest.password", "SignupRequest.nickname",
                "LoginRequest.username", "LoginRequest.password",
                "GiftRequest.recipientNickname",
                "CheckInRequest.entryCode", "CheckInRequest.reservationNumber");
        assertThat(lenient).as("StrictStringDeserializer를 붙이지 않은 문자열 항목").isEmpty();
    }

    private static Set<Class<?>> requestBodyTypes() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        Set<Class<?>> types = new TreeSet<>((a, b) -> a.getName().compareTo(b.getName()));
        for (BeanDefinition candidate : scanner.findCandidateComponents("com.curtaincall")) {
            Class<?> controller = ClassUtils.forName(candidate.getBeanClassName(), RequestBodyStringFieldsTest.class.getClassLoader());
            if (isTestSource(controller)) {
                continue; // 테스트 소스의 시험용 컨트롤러(예: ErrorResponseTest 안)는 API가 아니다.
            }
            for (Method method : controller.getDeclaredMethods()) {
                for (Parameter parameter : method.getParameters()) {
                    if (parameter.isAnnotationPresent(RequestBody.class)) {
                        types.add(parameter.getType());
                    }
                }
            }
        }
        return types;
    }

    private static boolean isTestSource(Class<?> type) {
        return type.getProtectionDomain().getCodeSource().getLocation()
                .equals(RequestBodyStringFieldsTest.class.getProtectionDomain().getCodeSource().getLocation());
    }
}

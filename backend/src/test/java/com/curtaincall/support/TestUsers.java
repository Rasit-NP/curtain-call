package com.curtaincall.support;

import java.util.concurrent.atomic.AtomicLong;

import org.springframework.security.crypto.password.PasswordEncoder;

import com.curtaincall.auth.domain.User;
import com.curtaincall.auth.domain.UserRepository;

/**
 * 통합 테스트가 직접 사용자를 만든다(시드에 기대지 않는다). 비밀번호는 운영과 같은 인코더로 해시한다.
 */
public class TestUsers {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    /** 테스트마다 테이블을 비우지만, JVM 안에서 계속 늘려 쓰므로 언제나 겹치지 않는다. */
    private final AtomicLong nicknameSequence = new AtomicLong();

    public TestUsers(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /** 사용자를 만들고 id를 돌려준다. 닉네임은 겹치지 않게 정해 준다(회원1, 회원2, ...). */
    public long create(String username, String password) {
        return create(username, password, "회원" + nicknameSequence.incrementAndGet());
    }

    /** 닉네임을 정해 사용자를 만들고 id를 돌려준다. 닉네임은 규칙에 맞는 NFC 값을 넘긴다(검사하지 않고 그대로 저장한다). */
    public long create(String username, String password, String nickname) {
        return userRepository.save(new User(username, passwordEncoder.encode(password), nickname)).getId();
    }
}

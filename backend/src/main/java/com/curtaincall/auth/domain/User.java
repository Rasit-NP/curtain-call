package com.curtaincall.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 사용자(spec 2.1). 회원가입(spec 6.11)이나 시드·운영 시연 데이터가 만든다.
 *
 * <p>닉네임은 NFC로 바꾼 값을 입력한 대소문자 그대로 둔다. 대소문자를 무시하고 유일하다(DB의 {@code lower(nickname)} 유니크 인덱스, R8).
 * DB 열은 NULL을 막지 않는다(main에 병합된 시드 V1000이 닉네임 없이 넣고 V1003이 채운다, V7 주석). 계정을 만드는 길은 모두 닉네임을 넣는다.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String username;

    /** PasswordEncoderFactories.createDelegatingPasswordEncoder()로 만든 해시({bcrypt}...). */
    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(length = 10)
    private String nickname;

    protected User() {
    }

    public User(String username, String passwordHash, String nickname) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.nickname = nickname;
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getNickname() {
        return nickname;
    }
}

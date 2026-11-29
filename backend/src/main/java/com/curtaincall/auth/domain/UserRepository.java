package com.curtaincall.auth.domain;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUsername(String username);

    /**
     * 사용자 행을 트랜잭션이 끝날 때까지 잠그고 id를 돌려준다. 같은 사용자의 선점·결제 요청과 그 사용자에게 오는 예매 선물을 한 줄로 세울 때 쓴다(R2, R10, spec 2.4).
     *
     * <p>FOR NO KEY UPDATE는 같은 행의 FOR NO KEY UPDATE끼리 기다리게 하고, 다른 테이블이 이 사용자를 외래 키로 참조하며 거는
     * FOR KEY SHARE(예: 선점·예매 행 저장)와는 부딪히지 않는다. 행이 없으면 아무것도 잠그지 않고 빈 값을 돌려준다.
     */
    @Query(value = "SELECT id FROM users WHERE id = :id FOR NO KEY UPDATE", nativeQuery = true)
    Optional<Long> lockById(long id);

    /**
     * 회원가입(R8, 결정 0271): 아이디(uk_users_username)와 닉네임(uk_users_nickname_lower, 대소문자 무시) 중 하나라도 이미 있으면 넣지 않는다.
     * 넣었으면 1, 넣지 않았으면 0이다. 자기 트랜잭션에서 바로 커밋한다.
     *
     * <p>같은 아이디나 닉네임을 넣은 다른 트랜잭션이 아직 커밋하지 않았으면 그쪽이 끝날 때까지 기다린다. 그쪽이 커밋하면 0이고(그 뒤의 조회로
     * 어느 쪽이 겹쳤는지 본다), 되돌려지면 이 요청이 넣어 1이다. 그래서 동시에 와도 한 명만 넣고, 나머지는 유니크 위반 예외(500) 없이 0을 받는다.
     */
    @Transactional
    @Modifying
    @Query(value = """
            INSERT INTO users (username, password_hash, nickname)
            VALUES (:username, :passwordHash, :nickname)
            ON CONFLICT DO NOTHING""", nativeQuery = true)
    int insertIfAbsent(String username, String passwordHash, String nickname);

    boolean existsByUsername(String username);

    /** 대소문자를 무시하고 같은 닉네임이 있는지(R8). 유니크 인덱스와 같은 식(lower)으로 비교한다. */
    @Query("select count(u) > 0 from User u where lower(u.nickname) = lower(:nickname)")
    boolean existsByNicknameIgnoringCase(String nickname);

    /**
     * 같은 닉네임(spec 2.2, R8)의 사용자. 닉네임은 NFC로 바꾼 값({@link Nickname#parse})을 넘기고, 대소문자는 유니크 인덱스와 같은 식(lower)으로 무시한다.
     * 그 인덱스가 있으므로 많아야 한 명이다. 잠그지 않는다(예매 선물이 받는 사람을 찾을 때 쓴다, 결정 0401: 닉네임은 바뀌지 않고 사용자는 지워지지 않는다).
     */
    @Query("select u from User u where lower(u.nickname) = lower(:nickname)")
    Optional<User> findByNicknameIgnoringCase(String nickname);
}

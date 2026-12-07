package com.curtaincall.auth.application;

import org.jspecify.annotations.Nullable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.curtaincall.auth.domain.NewAccount;
import com.curtaincall.auth.domain.User;
import com.curtaincall.auth.domain.UserRepository;
import com.curtaincall.common.api.ApiException;
import com.curtaincall.common.api.ErrorCode;

/**
 * 회원가입(spec 6.11, R8, 결정 0270·0271). 가입하면 곧바로 로그인된 상태가 되도록 액세스 토큰을 함께 발급한다.
 *
 * <p>오류는 이 순서로 검사해 처음 걸린 하나만 낸다.
 * <ol>
 *   <li>400 INVALID_INPUT: 항목이 없거나 규칙({@link NewAccount})에 맞지 않음, 비밀번호가 아이디와 같음</li>
 *   <li>409 USERNAME_TAKEN: 이미 있는 아이디(아이디와 닉네임이 둘 다 겹쳐도 이것)</li>
 *   <li>409 NICKNAME_TAKEN: 이미 있는 닉네임(NFC로 바꾸고 대소문자를 무시해 같은 것)</li>
 * </ol>
 *
 * <p>중복은 미리 조회하지 않고 DB 유니크 제약으로 판정한다({@link UserRepository#insertIfAbsent}). 조회한 뒤 넣으면 그 사이에 같은 아이디가
 * 들어올 수 있기 때문이다(R8). 넣지 못했을 때만 어느 쪽이 겹쳤는지 조회해 code를 정한다. 아이디를 먼저 보므로 둘 다 겹치면 USERNAME_TAKEN이다.
 * JVM 안의 락은 쓰지 않는다(backend/CLAUDE.md).
 *
 * <p>비밀번호 해시(BCrypt)는 DB 트랜잭션 밖에서 만든다. 해시에 드는 시간 동안 DB 연결을 잡지 않는다.
 */
@Service
public class SignupService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenIssuer tokenIssuer;

    public SignupService(UserRepository userRepository, PasswordEncoder passwordEncoder, AccessTokenIssuer tokenIssuer) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenIssuer = tokenIssuer;
    }

    public SignedIn signup(@Nullable String username, @Nullable String password, @Nullable String nickname) {
        NewAccount account = NewAccount.parse(username, password, nickname)
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_INPUT));
        String passwordHash = passwordEncoder.encode(account.password());
        if (userRepository.insertIfAbsent(account.username(), passwordHash, account.nickname()) == 0) {
            throw new ApiException(conflictOf(account));
        }
        User user = userRepository.findByUsername(account.username())
                .orElseThrow(() -> new IllegalStateException("넣은 계정을 찾지 못했다"));
        // 회원가입으로는 직원 계정을 만들 수 없다(spec 3.4, 6.11).
        return new SignedIn(tokenIssuer.issue(user.getId()), user.getNickname(), false);
    }

    /**
     * 넣지 못한 까닭. 넣기를 막은 행은 커밋된 뒤이므로(되돌려졌으면 넣었을 것이다) 지금 조회하면 보인다. 둘 다 보이지 않으면 그 사이에 행이 지워진
     * 것인데, 계정을 지우는 기능이 없으므로 일어나지 않는다. 일어나면 서버 오류(500)로 둔다.
     */
    private ErrorCode conflictOf(NewAccount account) {
        if (userRepository.existsByUsername(account.username())) {
            return ErrorCode.USERNAME_TAKEN;
        }
        if (userRepository.existsByNicknameIgnoringCase(account.nickname())) {
            return ErrorCode.NICKNAME_TAKEN;
        }
        throw new IllegalStateException("가입이 막혔지만 겹치는 아이디·닉네임이 없다");
    }
}

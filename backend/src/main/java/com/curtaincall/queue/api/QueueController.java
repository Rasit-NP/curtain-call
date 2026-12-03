package com.curtaincall.queue.api;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.curtaincall.auth.api.CurrentUserId;
import com.curtaincall.queue.application.QueueService;

/**
 * 대기열(spec 6.17, R12). 세 요청 모두 로그인이 필요하다(R6). GET도 공개 경로 GET /api/performances/**에서 빠진다(SecurityConfig).
 * 본문과 쿼리가 없고 사용자는 토큰으로 정한다. 오류 순서의 401은 보안 설정, 400(공연 id가 정수가 아님)은 경로 값 해석이 낸다.
 */
@RestController
@RequestMapping("/api/performances/{performanceId}/queue")
public class QueueController {

    private final QueueService queueService;

    public QueueController(QueueService queueService) {
        this.queueService = queueService;
    }

    /** 줄 서기. 오류 순서: 401 → 400 → 404(공연 없음) → 409 PERFORMANCE_STARTED → 503 QUEUE_UNAVAILABLE. */
    @PostMapping
    public QueueStatusResponse enter(@CurrentUserId long userId, @PathVariable long performanceId) {
        return QueueStatusResponse.from(queueService.enter(userId, performanceId));
    }

    /** 내 순서 확인. 오류 순서: 401 → 400 → 404(공연 없음) → 409 PERFORMANCE_STARTED → 503 QUEUE_UNAVAILABLE → 404(줄에 없음). */
    @GetMapping
    public QueueStatusResponse check(@CurrentUserId long userId, @PathVariable long performanceId) {
        return QueueStatusResponse.from(queueService.check(userId, performanceId));
    }

    /** 줄에서 나가기·입장 반납. 줄에 없어도, 시작한 공연이어도 204다. 오류 순서: 401 → 400 → 404(공연 없음) → 503 QUEUE_UNAVAILABLE. */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@CurrentUserId long userId, @PathVariable long performanceId) {
        queueService.leave(userId, performanceId);
    }
}

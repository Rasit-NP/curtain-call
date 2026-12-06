package com.curtaincall.checkin.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.curtaincall.checkin.domain.CheckInWindow;
import com.curtaincall.checkin.domain.TicketCheck;
import com.curtaincall.common.api.ApiException;
import com.curtaincall.common.api.ErrorCode;
import com.curtaincall.performance.api.PerformanceSummaryResponse;
import com.curtaincall.performance.domain.Performance;
import com.curtaincall.performance.domain.PerformanceRepository;
import com.curtaincall.performance.domain.Seat;
import com.curtaincall.performance.domain.SeatOrder;
import com.curtaincall.performance.domain.SeatRepository;
import com.curtaincall.reservation.domain.Reservation;
import com.curtaincall.reservation.domain.ReservationRepository;
import com.curtaincall.staff.domain.StaffMember;
import com.curtaincall.staff.domain.StaffMemberRepository;

/**
 * 직원의 입장 처리(spec 6.18, R15, 2.7). 직원인지(403)는 보안 설정이 먼저 본다(StaffAuthorization). 한 트랜잭션(READ COMMITTED)에서 처리한다.
 *
 * <p>동시성(spec 2.4, 결정 0703): 예매 행 하나만 잠근다. 입장 코드(또는 예매번호)로 예매 id를 잠그지 않고 찾은 뒤 예매 행을 잠그고 다시 읽어 판정하고,
 * 잠근 뒤 읽은 현재 시각을 입장 시각으로 기록한다. 같은 예매의 입장 처리·취소·선물(나눠 선물 포함)이 이 행에서 한 줄로 선다. 잠근 뒤 다른 잠금을 기다리지 않으므로
 * 교착 상태의 고리에 들지 않는다. 사용자·결제·선점 행과 좌석은 잠그지도 바꾸지도 않고, 좌석 알림·대기열(Redis)도 쓰지 않는다.
 *
 * <p>입장 코드는 들고 있으면 입장할 수 있는 값이라 로그·예외 메시지에 남기지 않는다(spec 2.7).
 */
@Service
public class CheckInService {

    private final Clock clock;
    private final PerformanceRepository performanceRepository;
    private final ReservationRepository reservationRepository;
    private final SeatRepository seatRepository;
    private final StaffMemberRepository staffMembers;

    public CheckInService(Clock clock, PerformanceRepository performanceRepository, ReservationRepository reservationRepository,
            SeatRepository seatRepository, StaffMemberRepository staffMembers) {
        this.clock = clock;
        this.performanceRepository = performanceRepository;
        this.reservationRepository = reservationRepository;
        this.seatRepository = seatRepository;
        this.staffMembers = staffMembers;
    }

    /**
     * 입장 처리할 회차(spec 6.18): 맡은 공연장(모든 공연장을 맡으면 모두)의 회차 중 지금이 입장 가능 시간인 회차를 startsAt 오름차순(같으면 id 오름차순)으로.
     * 시작한 회차도 넣는다. 없으면 빈 목록. 직원이 아니면(보안 설정을 지난 뒤 직원 행이 지워진 경우) 빈 목록이다.
     */
    @Transactional(readOnly = true)
    public List<Performance> performancesToday(long staffUserId) {
        StaffMember staff = staffMembers.findById(staffUserId).orElse(null);
        if (staff == null) {
            return List.of();
        }
        Instant now = clock.instant();
        List<Performance> today = performanceRepository.findStartingBetweenWithVenueAndWork(CheckInWindow.dayStart(now), CheckInWindow.nextDayStart(now));
        if (staff.isAllVenues()) {
            return today;
        }
        Set<Long> venues = Set.copyOf(staffMembers.findVenueIds(staffUserId));
        return today.stream().filter(performance -> venues.contains(performance.getVenue().getId())).toList();
    }

    /**
     * 입장 처리(spec 6.18). 오류 순서(401·403은 보안 설정, 400은 컨트롤러): 404 NOT_FOUND(회차가 없음, 맡지 않은 공연장의 회차) → 409 CHECK_IN_CLOSED(입장 가능 시간이 아님)
     * → 404 TICKET_NOT_FOUND → 409 TICKET_REPLACED → 409 TICKET_CANCELED → 409 WRONG_PERFORMANCE(덧붙임 performance) → 409 ALREADY_CHECKED_IN(덧붙임 checkedInAt).
     * 회차의 조건은 표를 찾기 전에 읽은 현재 시각으로, 표의 조건은 예매 행을 잠근 뒤 읽은 값으로 판정한다. 거절은 아무것도 바꾸지 않는다.
     *
     * @param entryCode 찍은 입장 코드. reservationNumber와 정확히 하나만 있다(컨트롤러가 확인)
     * @param reservationNumber 예매번호
     */
    @Transactional
    public CheckInResult checkIn(long staffUserId, long performanceId, @Nullable String entryCode, @Nullable String reservationNumber) {
        Performance performance = performanceRepository.findWithVenueAndWorkById(performanceId)
                .filter(found -> staffMembers.coversVenue(staffUserId, found.getVenue().getId()))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "회차를 찾을 수 없습니다."));
        if (!CheckInWindow.isOpen(performance.getStartsAt(), clock.instant())) {
            throw new ApiException(ErrorCode.CHECK_IN_CLOSED);
        }

        // 잠그지 않고 예매 id만 찾는다(엔티티를 읽지 않아 뒤에 잠그며 읽는 값이 이전 값이 아니다).
        long reservationId = findTicket(entryCode, reservationNumber);
        // 예매는 지우지 않으므로 찾은 예매는 늘 있다.
        Reservation locked = reservationRepository.lockById(reservationId).orElseThrow();

        switch (TicketCheck.judge(locked, entryCode, performanceId)) {
            case REPLACED -> throw new ApiException(ErrorCode.TICKET_REPLACED);
            case CANCELED -> throw new ApiException(ErrorCode.TICKET_CANCELED);
            case WRONG_PERFORMANCE -> {
                Performance ticketPerformance = performanceRepository.findWithVenueAndWorkById(locked.getPerformanceId()).orElseThrow();
                throw new ApiException(ErrorCode.WRONG_PERFORMANCE).withProperty("performance", PerformanceSummaryResponse.from(ticketPerformance));
            }
            case ALREADY_CHECKED_IN -> throw new ApiException(ErrorCode.ALREADY_CHECKED_IN)
                    .withProperty("checkedInAt", Objects.requireNonNull(locked.getCheckedInAt()));
            case ADMIT -> {
                // 아래에서 기록한다.
            }
        }

        // 잠금을 기다리는 동안 자정이 지나도 입장 가능 시간 판정을 통과한 입장 처리는 끝낸다(spec 6.18).
        // DB(TIMESTAMPTZ)가 마이크로초까지 담으므로 같은 정밀도로 잘라 기록한다. 자르지 않으면 나노초 시계(Linux의 JDK)에서 200의 checkedInAt과
        // 그 뒤 DB에서 읽은 시각(다시 찍은 409 ALREADY_CHECKED_IN, 예매 상세)이 달라진다.
        Instant checkedInAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        locked.checkIn(staffUserId, checkedInAt);
        List<Seat> seats = seatRepository.findAllById(locked.getSeatIds()).stream().sorted(SeatOrder.BY_ROW_AND_NUMBER).toList();
        return new CheckInResult(locked.getReservationNumber(), performance, seats, checkedInAt);
    }

    /** 입장 코드나 예매번호가 가리키는 예매 id. 입장 코드가 지난 입장 코드면 409 TICKET_REPLACED, 어디에도 없으면 404 TICKET_NOT_FOUND. */
    private long findTicket(@Nullable String entryCode, @Nullable String reservationNumber) {
        if (entryCode != null) {
            return reservationRepository.findIdByEntryCode(entryCode).orElseThrow(() -> reservationRepository.isRetiredEntryCode(entryCode)
                    ? new ApiException(ErrorCode.TICKET_REPLACED)
                    : new ApiException(ErrorCode.TICKET_NOT_FOUND));
        }
        return reservationRepository.findIdByReservationNumber(Objects.requireNonNull(reservationNumber))
                .orElseThrow(() -> new ApiException(ErrorCode.TICKET_NOT_FOUND));
    }
}

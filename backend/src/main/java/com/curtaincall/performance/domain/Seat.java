package com.curtaincall.performance.domain;

import org.jspecify.annotations.Nullable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * 공연 좌석(spec 2.1). 공연마다 있고, 공연을 만들 때 공연장 배치({@link VenueSeat})의 값을 복사해 가진다(결정 0048).
 *
 * <ul>
 *   <li>{@code row}·{@code number}: 표시 이름({@code A3}, 결정 0080). 같은 공연에서 고유하다.</li>
 *   <li>{@code gridRow}·{@code gridColumn}: 배치 격자의 줄·칸(1부터). 같은 공연에서 겹치지 않는다. 좌석이 없는 칸이 통로나 빈자리다.</li>
 *   <li>{@code status}: 저장 상태. 응답의 status는 API 상태다(만료 반영, spec 2.2, hold.domain.SeatAvailability).</li>
 *   <li>{@code holdId}: 좌석을 지금 잡은 선점(spec 2.1, 결정 0009). 저장 상태가 HELD일 때만 있다(DB 제약).
 *       선점과는 id로만 이어지고, 좌석을 잡은 선점이 유효한지는 선점 쪽에서 판정한다.</li>
 * </ul>
 */
@Entity
@Table(name = "seats")
public class Seat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "performance_id", nullable = false)
    private Performance performance;

    @Column(name = "seat_row", nullable = false, length = 10)
    private String row;

    @Column(name = "seat_number", nullable = false)
    private int number;

    @Column(name = "grid_row", nullable = false)
    private int gridRow;

    @Column(name = "grid_column", nullable = false)
    private int gridColumn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SeatStatus status;

    @Column(name = "hold_id")
    private @Nullable Long holdId;

    protected Seat() {
    }

    /**
     * 선점 성공(spec 2.3): 이 좌석을 선점 holdId가 잡는다. 만료된 선점이 잡고 있던 좌석이면 holdId를 새 선점으로 덮어쓴다.
     * 선점할 수 있는지는 호출하는 쪽이 좌석을 잠근 뒤 판정한다(R1).
     */
    public void holdBy(long holdId) {
        this.status = SeatStatus.HELD;
        this.holdId = holdId;
    }

    /**
     * 선점 해제(spec 2.3): 선점이 잡은 좌석을 AVAILABLE로 되돌리고 holdId를 비운다. 이 좌석을 잡은 선점이 해제하는 선점인지는
     * 호출하는 쪽이 좌석을 잠근 뒤 holdId로 확인한다.
     */
    public void release() {
        if (status != SeatStatus.HELD) {
            throw new IllegalStateException("HELD 좌석만 해제한다: " + status);
        }
        this.status = SeatStatus.AVAILABLE;
        this.holdId = null;
    }

    /**
     * 결제 승인(spec 2.3): 결제하는 선점이 잡은 좌석을 SOLD로 바꾸고 holdId를 비운다. 판매한 좌석은 예매를 취소할 때만 바뀐다({@link #cancelSale}, R9).
     * 호출하는 쪽은 좌석을 잠근 뒤, 판정 시각에 유효한 선점의 좌석만 판다. 유효한 선점의 좌석은 언제나 그 선점이 잡고 있다.
     *
     * @throws IllegalStateException 저장 상태가 HELD가 아니거나 다른 선점이 잡은 좌석이면
     */
    public void sell(long holdId) {
        if (status != SeatStatus.HELD || this.holdId == null || this.holdId != holdId) {
            throw new IllegalStateException("결제하는 선점(" + holdId + ")이 잡은 좌석만 판다: " + status + ", holdId " + this.holdId);
        }
        this.status = SeatStatus.SOLD;
        this.holdId = null;
    }

    /**
     * 예매 취소 승인(R9, spec 2.3): 판매한 좌석을 AVAILABLE로 되돌린다. 곧바로 다른 사용자가 선점할 수 있다. holdId는 판매할 때 이미 비웠다.
     * 예매의 좌석은 예매가 취소되기 전까지 늘 SOLD이고, SOLD 좌석을 바꾸는 일은 이것뿐이다. 호출하는 쪽은 좌석을 잠근 뒤 부른다.
     *
     * @throws IllegalStateException 저장 상태가 SOLD가 아니면
     */
    public void cancelSale() {
        if (status != SeatStatus.SOLD) {
            throw new IllegalStateException("판매한 좌석만 판매를 취소한다: " + status);
        }
        this.status = SeatStatus.AVAILABLE;
        this.holdId = null;
    }

    public Long getId() {
        return id;
    }

    public Performance getPerformance() {
        return performance;
    }

    public String getRow() {
        return row;
    }

    public int getNumber() {
        return number;
    }

    public int getGridRow() {
        return gridRow;
    }

    public int getGridColumn() {
        return gridColumn;
    }

    public SeatStatus getStatus() {
        return status;
    }

    public @Nullable Long getHoldId() {
        return holdId;
    }
}

package com.curtaincall.staff.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 직원(R6·R15, spec 2.1·3.4, 결정 0702의 5번). 이 표에 행이 있는 사용자가 직원이다. {@code allVenues}면 모든 공연장(나중에 더한 공연장 포함)을,
 * 아니면 맡은 공연장 표({@code staff_venues})의 공연장을 맡는다. 직원을 만들거나 바꾸는 API는 없고 마이그레이션(시드, 운영 시연 데이터)으로만 넣는다.
 * 앱은 이 표를 읽기만 한다(요청마다 판정하고 잠그지 않는다, 결정 0702의 6번).
 */
@Entity
@Table(name = "staff_members")
public class StaffMember {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "all_venues", nullable = false)
    private boolean allVenues;

    protected StaffMember() {
    }

    public Long getUserId() {
        return userId;
    }

    public boolean isAllVenues() {
        return allVenues;
    }
}

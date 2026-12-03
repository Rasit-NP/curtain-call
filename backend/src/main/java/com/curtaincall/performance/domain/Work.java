package com.curtaincall.performance.domain;

import org.jspecify.annotations.Nullable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 작품(spec 2.1, Issue #96). 공연(회차)이 가리키는 제목과 포스터다. 제목은 작품마다 다르다(DB 유니크 제약).
 * 작품 정보는 제목과 포스터뿐이고, 장소와 가격은 회차({@link Performance})에 있다(사람이 정함, 결정 0330).
 * 작품을 만들거나 바꾸는 API는 없다(공연 등록은 범위 밖, 결정 0182). 공연 주기 생성과 마이그레이션·시드가 만든다.
 */
@Entity
@Table(name = "works")
public class Work {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 200)
    private String title;

    /** 포스터의 같은 출처 경로(예: /posters/small-room-hamlet.svg). 없으면 null이고 화면이 기본 이미지를 보여 준다(spec 5). */
    @Column(name = "poster_url", length = 200)
    private @Nullable String posterUrl;

    /** 이 작품의 회차마다의 입장 인원(R12, 1 이상). 응답에 나오지 않는다(spec 2.1, 결정 0613). */
    @Column(name = "admission_capacity", nullable = false)
    private int admissionCapacity;

    protected Work() {
    }

    /** 작품은 SQL(공연 주기 생성, 마이그레이션, 시드)로 만들고, 이 생성자는 단위 테스트가 쓴다. 입장 인원은 DB 기본값과 같은 50이다. */
    public Work(String title, @Nullable String posterUrl) {
        this(title, posterUrl, 50);
    }

    /** 단위 테스트용. */
    public Work(String title, @Nullable String posterUrl, int admissionCapacity) {
        this.title = title;
        this.posterUrl = posterUrl;
        this.admissionCapacity = admissionCapacity;
    }

    public Long getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public @Nullable String getPosterUrl() {
        return posterUrl;
    }

    public int getAdmissionCapacity() {
        return admissionCapacity;
    }
}

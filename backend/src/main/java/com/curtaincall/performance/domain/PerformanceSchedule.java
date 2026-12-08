package com.curtaincall.performance.domain;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * 공연 주기 생성(Issue #73, 결정 0234)의 일정. 현재 시각과 공연장 목록을 받아 앞으로 만들 공연을 정하는 순수 함수다.
 *
 * <ul>
 *   <li>날짜는 한국 시간으로 센다. 내일부터 {@link #DAYS_AHEAD}일 동안 공연장마다 하루 두 회차다(평일 19:30·23:55, 토·일 15:00·23:55, Issue #186).
 *       오늘 공연은 만들지 않는다(오늘 23:55 회차도): 만들자마자 곧 시작하는 공연(R7)이 목록 맨 앞에 오지 않게 한다. 그래서 만드는 공연은 모두 지금보다 적어도 몇 시간 뒤에 시작한다.</li>
 *   <li>같은 날이면 언제 정해도 같은 공연(공연장·시작 시각)이 나온다. 생성기는 이미 있는 공연장·시작 시각을 건너뛰므로 다시 돌려도 중복이 생기지 않는다.</li>
 *   <li>제목·가격·시각은 시연용 시드 값이다(spec 2.5). 공연장 이름이나 id를 가정하지 않고, 받은 순서(id 오름차순)대로 작품을 돌려 쓴다.
 *       공연장이 작품 수만큼 있으면 공연장마다 다른 작품이다(Issue #96, 결정 0333). 포스터 경로는 작품마다 정해져 있다(Issue #83).</li>
 * </ul>
 */
public final class PerformanceSchedule {

    /** 날짜를 세는 시간대의 id. 화면도 한국 시간으로 보여 준다(spec 3). 애노테이션(매일 실행 시각)에도 쓰려고 문자열로 둔다. */
    public static final String ZONE_ID = "Asia/Seoul";

    /** 날짜를 세는 시간대. */
    public static final ZoneId ZONE = ZoneId.of(ZONE_ID);

    /** 며칠 앞까지 만드는지. 내일부터 센다. */
    public static final int DAYS_AHEAD = 7;

    private static final LocalTime WEEKDAY_SHOW = LocalTime.of(19, 30);
    private static final LocalTime WEEKEND_SHOW = LocalTime.of(15, 0);
    /** 매일 마지막 회차(Issue #186). 그날 저녁에도 그날 공연을 예매하고 입장 처리(R15, 공연 당일 자정 전까지)해 볼 수 있게 둔다. */
    private static final LocalTime LATE_SHOW = LocalTime.of(23, 55);

    /** 작품의 입장 인원(R12) 처음 값. 인기 공연 한 작품만 작다(결정 0613). 새 마이그레이션이 이미 있는 작품을 같은 값으로 바꾼다(V13, 시드 V1007). */
    private static final int ADMISSION_CAPACITY = 50;
    private static final int POPULAR_ADMISSION_CAPACITY = 2;

    /**
     * 작품. 앞의 두 작품의 포스터 경로는 사람이 정한 값이다(Issue #83). 뒤의 두 작품은 #96이 더했다(결정 0333).
     * 포스터 파일은 frontend/public/posters/에 같은 이름으로 있다(PosterFilesTest). 이미 있는 공연장의 작품이 바뀌지 않게 새 작품은 뒤에 더한다.
     */
    private static final List<Production> PRODUCTIONS = List.of(
            new Production("작은 방의 햄릿", 30000, "/posters/small-room-hamlet.svg", ADMISSION_CAPACITY),
            new Production("다락방의 갈매기", 25000, "/posters/attic-seagull.svg", POPULAR_ADMISSION_CAPACITY),
            new Production("옥상의 세 자매", 20000, "/posters/rooftop-three-sisters.svg", ADMISSION_CAPACITY),
            new Production("지하실의 한여름 밤의 꿈", 35000, "/posters/basement-midsummer-dream.svg", ADMISSION_CAPACITY));

    private PerformanceSchedule() {
    }

    /**
     * @param now 현재 시각(주입한 시계)
     * @param venueIds 공연을 만들 공연장. 이 순서대로 작품을 돌려 쓴다.
     * @return 시작 시각 순, 같은 시각이면 공연장 순서. 같은 공연장의 회차는 모두 같은 작품·가격이다
     */
    public static List<PlannedPerformance> plan(Instant now, List<Long> venueIds) {
        LocalDate today = LocalDate.ofInstant(now, ZONE);
        List<PlannedPerformance> plan = new ArrayList<>();
        for (int day = 1; day <= DAYS_AHEAD; day++) {
            LocalDate date = today.plusDays(day);
            for (LocalTime showTime : showTimesOf(date)) {
                Instant startsAt = date.atTime(showTime).atZone(ZONE).toInstant();
                for (int index = 0; index < venueIds.size(); index++) {
                    Production production = PRODUCTIONS.get(index % PRODUCTIONS.size());
                    plan.add(new PlannedPerformance(venueIds.get(index), production.title(), startsAt, production.price(),
                            production.posterUrl(), production.admissionCapacity()));
                }
            }
        }
        return plan;
    }

    /** 입장 처리 시험 회차의 시작 시각(한국 시간, spec 6.9). */
    private static final LocalTime CHECK_IN_TRIAL_SHOW = LocalTime.of(23, 59);

    /**
     * 입장 처리 시험 회차(e2e 프로필의 시험 장치, spec 6.9, 결정 0705의 9번): 오늘(한국 날짜) 23:59에 id가 가장 작은 공연장에서 여는 회차.
     * 작품·가격은 {@link #plan}이 그 공연장(목록의 첫 공연장)에 만드는 회차와 같다. 공연 주기 생성과 초기화는 이 회차를 만들지 않는다.
     *
     * @param venueIds 공연장 id(오름차순). 첫 공연장을 쓴다
     * @throws IllegalArgumentException 공연장이 없으면
     */
    public static PlannedPerformance checkInTrial(Instant now, List<Long> venueIds) {
        if (venueIds.isEmpty()) {
            throw new IllegalArgumentException("공연장이 없다");
        }
        Production production = PRODUCTIONS.getFirst();
        Instant startsAt = LocalDate.ofInstant(now, ZONE).atTime(CHECK_IN_TRIAL_SHOW).atZone(ZONE).toInstant();
        return new PlannedPerformance(venueIds.getFirst(), production.title(), startsAt, production.price(), production.posterUrl(),
                production.admissionCapacity());
    }

    /** 그날의 회차 시각(이른 순서). */
    private static List<LocalTime> showTimesOf(LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        LocalTime first = day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY ? WEEKEND_SHOW : WEEKDAY_SHOW;
        return List.of(first, LATE_SHOW);
    }

    /** 만들 공연 하나. 좌석은 생성기가 공연장 배치를 복사한다. posterUrl·admissionCapacity는 작품의 포스터 경로(같은 출처)·입장 인원이다. */
    public record PlannedPerformance(long venueId, String title, Instant startsAt, int price, String posterUrl, int admissionCapacity) {
    }

    /** 작품 목록(공연장 순서대로 돌려 쓰는 순서). */
    public static List<Production> productions() {
        return PRODUCTIONS;
    }

    /** 작품. 제목·가격·포스터 경로(같은 출처)·입장 인원(R12)은 시드 값이다. 입장 인원은 공연 주기 생성이 작품을 새로 만들 때만 쓴다. */
    public record Production(String title, int price, String posterUrl, int admissionCapacity) {
    }
}

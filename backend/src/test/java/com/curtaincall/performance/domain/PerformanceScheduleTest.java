package com.curtaincall.performance.domain;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toSet;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.curtaincall.performance.domain.PerformanceSchedule.PlannedPerformance;

/**
 * 공연 주기 생성의 일정(Issue #73). 시각을 받아 만들 공연을 정하는 순수 함수다. 제목·가격·시각 같은 값은 시드 값이라 보지 않고(spec 2.5),
 * 성질만 본다: 날짜는 한국 시간으로 내일부터 {@link PerformanceSchedule#DAYS_AHEAD}일, 공연장마다 하루 한 회차, 모두 지금보다 뒤.
 */
class PerformanceScheduleTest {

    /** 한국 시간 2026-12-01(화) 19:00. */
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final List<Long> VENUES = List.of(11L, 7L);
    /** 날짜는 한국 시간으로 센다. 구현의 상수를 쓰지 않는다. */
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    @Test
    @DisplayName("공연장마다 한국 시간 내일부터 DAYS_AHEAD일 동안 하루 한 회차를 만든다(오늘 공연은 만들지 않는다)")
    void oneShowPerVenuePerDayFromTomorrow() {
        List<PlannedPerformance> plan = PerformanceSchedule.plan(NOW, VENUES);

        Set<LocalDate> expectedDates = Stream.iterate(LocalDate.of(2026, 12, 2), date -> date.plusDays(1))
                .limit(PerformanceSchedule.DAYS_AHEAD)
                .collect(toSet());
        assertThat(plan).hasSize(PerformanceSchedule.DAYS_AHEAD * VENUES.size());
        Map<Long, List<PlannedPerformance>> byVenue = plan.stream().collect(groupingBy(PlannedPerformance::venueId));
        assertThat(byVenue).containsOnlyKeys(VENUES);
        for (List<PlannedPerformance> shows : byVenue.values()) {
            assertThat(shows.stream().map(show -> koreanDate(show.startsAt())).toList())
                    .doesNotHaveDuplicates()
                    .containsExactlyInAnyOrderElementsOf(expectedDates);
        }
    }

    @Test
    @DisplayName("만드는 공연은 모두 지금보다 뒤에 시작하고, 제목은 비어 있지 않고 가격은 0 이상이다")
    void plannedShowsAreUpcomingAndValid() {
        List<PlannedPerformance> plan = PerformanceSchedule.plan(NOW, VENUES);

        assertThat(plan).isNotEmpty().allSatisfy(show -> {
            assertThat(show.startsAt()).isAfter(NOW);
            assertThat(show.title()).isNotBlank();
            assertThat(show.price()).isNotNegative();
        });
    }

    @Test
    @DisplayName("날짜는 UTC가 아니라 한국 시간으로 센다: 한국 시간 23:59:59에는 다음 날부터, 자정이 지나면 그다음 날부터 만든다")
    void datesAreCountedInKoreanTime() {
        // 2026-12-01T14:59:59Z는 한국 시간 12월 1일 23:59:59, 15:00:00Z는 12월 2일 00:00이다. UTC로는 둘 다 12월 1일이다.
        Instant beforeMidnight = Instant.parse("2026-12-01T14:59:59Z");
        Instant atMidnight = Instant.parse("2026-12-01T15:00:00Z");

        assertThat(firstDate(PerformanceSchedule.plan(beforeMidnight, VENUES))).isEqualTo(LocalDate.of(2026, 12, 2));
        assertThat(firstDate(PerformanceSchedule.plan(atMidnight, VENUES))).isEqualTo(LocalDate.of(2026, 12, 3));
        assertThat(lastDate(PerformanceSchedule.plan(atMidnight, VENUES)))
                .isEqualTo(LocalDate.of(2026, 12, 2).plusDays(PerformanceSchedule.DAYS_AHEAD));
    }

    @Test
    @DisplayName("같은 날 다른 시각에 다시 정해도 같은 공연(공연장·시작 시각)을 만든다. 그래서 다시 돌려도 이미 만든 공연과 겹친다")
    void sameDayGivesSamePlan() {
        Instant morning = Instant.parse("2026-12-01T00:00:00Z");
        Instant night = Instant.parse("2026-12-01T14:00:00Z");

        assertThat(PerformanceSchedule.plan(night, VENUES)).isEqualTo(PerformanceSchedule.plan(morning, VENUES));
    }

    @Test
    @DisplayName("다음 날에 정하면 맨 앞 날짜가 빠지고 맨 뒤에 하루가 더해지며, 겹치는 날짜의 공연은 같다")
    void nextDayShiftsByOneDay() {
        List<PlannedPerformance> today = PerformanceSchedule.plan(NOW, VENUES);
        List<PlannedPerformance> tomorrow = PerformanceSchedule.plan(NOW.plusSeconds(86_400), VENUES);

        LocalDate dropped = LocalDate.of(2026, 12, 2);
        LocalDate added = dropped.plusDays(PerformanceSchedule.DAYS_AHEAD);
        assertThat(tomorrow.stream().filter(show -> !koreanDate(show.startsAt()).equals(added)).toList())
                .containsExactlyInAnyOrderElementsOf(
                        today.stream().filter(show -> !koreanDate(show.startsAt()).equals(dropped)).toList());
    }

    @Test
    @DisplayName("공연장 순서(id 오름차순으로 받은 순서)대로 작품을 돌려 쓴다: 앞의 두 공연장은 작품이 다르다")
    void venuesGetDifferentProductions() {
        List<PlannedPerformance> plan = PerformanceSchedule.plan(NOW, VENUES);

        Set<String> first = titlesOf(plan, VENUES.get(0));
        Set<String> second = titlesOf(plan, VENUES.get(1));
        assertThat(first).hasSize(1);
        assertThat(second).hasSize(1).doesNotContainAnyElementsOf(first);
    }

    @Test
    @DisplayName("작품마다 정한 포스터 경로를 쓴다: '작은 방의 햄릿'은 /posters/small-room-hamlet.svg, '다락방의 갈매기'는 /posters/attic-seagull.svg(Issue #83)")
    void productionsHavePosters() {
        List<PlannedPerformance> plan = PerformanceSchedule.plan(NOW, VENUES);

        assertThat(plan).isNotEmpty().allSatisfy(show -> assertThat(show.posterUrl()).isEqualTo(switch (show.title()) {
            case "작은 방의 햄릿" -> "/posters/small-room-hamlet.svg";
            case "다락방의 갈매기" -> "/posters/attic-seagull.svg";
            default -> throw new AssertionError("포스터를 정하지 않은 작품: " + show.title());
        }));
        assertThat(plan).extracting(PlannedPerformance::title).contains("작은 방의 햄릿", "다락방의 갈매기");
    }

    @Test
    @DisplayName("작품은 둘보다 많고 제목이 서로 다르며, 공연장이 작품 수만큼 있으면 공연장마다 다른 작품을 하고 모든 작품이 쓰인다(Issue #96)")
    void everyProductionIsUsedWhenVenuesSuffice() {
        List<PerformanceSchedule.Production> productions = PerformanceSchedule.productions();
        List<Long> venues = Stream.iterate(1L, id -> id + 1).limit(productions.size()).toList();

        List<PlannedPerformance> plan = PerformanceSchedule.plan(NOW, venues);

        assertThat(productions).hasSizeGreaterThan(2)
                .extracting(PerformanceSchedule.Production::title).doesNotHaveDuplicates();
        List<Set<String>> titlesByVenue = venues.stream().map(venue -> titlesOf(plan, venue)).toList();
        assertThat(titlesByVenue).allSatisfy(titles -> assertThat(titles).hasSize(1));
        assertThat(titlesByVenue.stream().map(titles -> titles.iterator().next()).toList())
                .containsExactlyElementsOf(productions.stream().map(PerformanceSchedule.Production::title).toList());
        assertThat(plan).allSatisfy(show -> assertThat(show.posterUrl())
                .isEqualTo(productions.stream().filter(production -> production.title().equals(show.title())).findFirst().orElseThrow().posterUrl()));
    }

    @Test
    @DisplayName("작품마다 포스터 경로가 있고 서로 다르며, 같은 출처의 /posters/ 아래 SVG다(Issue #96)")
    void productionPostersAreDistinctSvgPaths() {
        assertThat(PerformanceSchedule.productions()).extracting(PerformanceSchedule.Production::posterUrl)
                .doesNotHaveDuplicates()
                .allSatisfy(posterUrl -> assertThat(posterUrl).matches("/posters/[a-z0-9-]+\\.svg"));
    }

    @Test
    @DisplayName("공연장이 없으면 만들 공연이 없다")
    void noVenuesNoShows() {
        assertThat(PerformanceSchedule.plan(NOW, List.of())).isEmpty();
    }

    @Test
    @DisplayName("입장 처리 시험 회차(spec 6.9)는 지금의 한국 날짜 23:59에 id가 가장 작은 공연장(목록의 첫 공연장)에 공연 주기 생성과 같은 작품·가격으로 만든다")
    void checkInTrialIsTodayAt2359() {
        List<PlannedPerformance> plan = PerformanceSchedule.plan(NOW, VENUES);
        PlannedPerformance trial = PerformanceSchedule.checkInTrial(NOW, List.of(3L, 7L, 11L));

        assertThat(trial.venueId()).isEqualTo(3L);
        assertThat(trial.startsAt()).isEqualTo(Instant.parse("2026-12-01T14:59:00Z"));
        assertThat(plan).anySatisfy(show -> {
            assertThat(show.title()).isEqualTo(trial.title());
            assertThat(show.price()).isEqualTo(trial.price());
            assertThat(show.posterUrl()).isEqualTo(trial.posterUrl());
            assertThat(show.admissionCapacity()).isEqualTo(trial.admissionCapacity());
        });
    }

    @Test
    @DisplayName("입장 처리 시험 회차의 날짜는 UTC 날짜가 아니라 한국 날짜다(한국 0시 5분 = UTC 전날 15시 5분이면 한국 날짜의 23:59)")
    void checkInTrialUsesKoreanDate() {
        Instant justAfterKoreanMidnight = Instant.parse("2026-12-01T15:05:00Z");
        assertThat(PerformanceSchedule.checkInTrial(justAfterKoreanMidnight, List.of(3L)).startsAt())
                .isEqualTo(Instant.parse("2026-12-02T14:59:00Z"));
        assertThat(PerformanceSchedule.checkInTrial(Instant.parse("2026-12-01T14:58:59Z"), List.of(3L)).startsAt())
                .isEqualTo(Instant.parse("2026-12-01T14:59:00Z"));
    }

    @Test
    @DisplayName("공연장이 없으면 입장 처리 시험 회차를 만들 수 없다")
    void checkInTrialNeedsVenue() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> PerformanceSchedule.checkInTrial(NOW, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Set<String> titlesOf(List<PlannedPerformance> plan, long venueId) {
        return plan.stream().filter(show -> show.venueId() == venueId).map(PlannedPerformance::title).collect(toSet());
    }

    private static LocalDate firstDate(List<PlannedPerformance> plan) {
        return plan.stream().map(show -> koreanDate(show.startsAt())).min(LocalDate::compareTo).orElseThrow();
    }

    private static LocalDate lastDate(List<PlannedPerformance> plan) {
        return plan.stream().map(show -> koreanDate(show.startsAt())).max(LocalDate::compareTo).orElseThrow();
    }

    private static LocalDate koreanDate(Instant instant) {
        return LocalDate.ofInstant(instant, KOREA);
    }
}

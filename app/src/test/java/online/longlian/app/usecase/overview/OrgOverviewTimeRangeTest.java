package online.longlian.app.usecase.overview;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.CompletedTaskRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.ItemPeriodRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.TrendPointResultBO;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrgOverviewTimeRangeTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);

    @Test
    void shouldDefaultToCurrentYearWhenNoDatesProvided() {
        OrgOverviewTimeRange range = OrgOverviewTimeRange.resolve(null, null, TODAY);
        assertThat(range.startDate()).isEqualTo(LocalDate.of(2026, 1, 1));
        assertThat(range.endDate()).isEqualTo(TODAY);
        assertThat(range.days()).isEqualTo(166);
        assertThat(range.startDateTime()).isEqualTo(LocalDateTime.of(2026, 1, 1, 0, 0));
        assertThat(range.endExclusive()).isEqualTo(LocalDateTime.of(2026, 6, 16, 0, 0));
    }

    @Test
    void shouldResolveSingleDayWhenOnlyEndProvided() {
        LocalDate day = LocalDate.of(2026, 6, 10);
        OrgOverviewTimeRange range = OrgOverviewTimeRange.resolve(null, day, TODAY);
        assertThat(range.startDate()).isEqualTo(day);
        assertThat(range.endDate()).isEqualTo(day);
        assertThat(range.days()).isEqualTo(1);
    }

    @Test
    void shouldRejectInvalidDateRanges() {
        assertThatThrownBy(() -> OrgOverviewTimeRange.resolve(
                LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 9), TODAY))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getCode())
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        assertThatThrownBy(() -> OrgOverviewTimeRange.resolve(
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 16), TODAY))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("不能晚于今天");

        assertThatThrownBy(() -> OrgOverviewTimeRange.resolve(
                LocalDate.of(2020, 1, 1), TODAY, TODAY))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("5 年");
    }

    @Test
    void shouldBuildFourHourBucketsForSingleDay() {
        LocalDate day = LocalDate.of(2026, 6, 15);
        OrgOverviewTimeRange range = OrgOverviewTimeRange.resolve(day, day, TODAY);

        CompletedTaskRowBO morning = completedTask(1L, LocalDateTime.of(2026, 6, 15, 9, 30));
        CompletedTaskRowBO lateNight = completedTask(2L, LocalDateTime.of(2026, 6, 15, 23, 59));
        ItemPeriodRowBO item = new ItemPeriodRowBO(
                10L, 100L, 2,
                LocalDateTime.of(2026, 6, 15, 1, 0),
                LocalDateTime.of(2026, 6, 15, 13, 0));

        List<TrendPointResultBO> trend = range.buildTrend(List.of(morning, lateNight), List.of(item), TODAY);
        assertThat(trend).hasSize(6);
        assertThat(trend).extracting(TrendPointResultBO::label)
                .containsExactly("00–04", "04–08", "08–12", "12–16", "16–20", "20–24");
        assertThat(trend.get(0).createdItemCount()).isEqualTo(1);
        assertThat(trend.get(2).completedTaskCount()).isEqualTo(1);
        assertThat(trend.get(3).completedItemCount()).isEqualTo(1);
        assertThat(trend.get(5).completedTaskCount()).isEqualTo(1);
    }

    @Test
    void shouldBuildDailyBucketsForSevenDaysWithTodayLabel() {
        OrgOverviewTimeRange range = OrgOverviewTimeRange.resolve(TODAY.minusDays(6), TODAY, TODAY);
        List<TrendPointResultBO> trend = range.buildTrend(List.of(), List.of(), TODAY);
        assertThat(trend).hasSize(7);
        assertThat(trend.get(0).label()).isEqualTo("06/09");
        assertThat(trend.get(6).label()).isEqualTo("今天");
    }

    @Test
    void shouldBuildMultiDayBucketsFor30And180Days() {
        OrgOverviewTimeRange range30 = OrgOverviewTimeRange.resolve(TODAY.minusDays(29), TODAY, TODAY);
        List<TrendPointResultBO> trend30 = range30.buildTrend(List.of(), List.of(), TODAY);
        assertThat(trend30).hasSize(10);
        assertThat(trend30.get(0).startDate()).isEqualTo(TODAY.minusDays(29));
        assertThat(trend30.get(trend30.size() - 1).endDate()).isEqualTo(TODAY);

        OrgOverviewTimeRange range180 = OrgOverviewTimeRange.resolve(TODAY.minusDays(179), TODAY, TODAY);
        List<TrendPointResultBO> trend180 = range180.buildTrend(List.of(), List.of(), TODAY);
        assertThat(trend180).hasSize(9);
        assertThat(trend180.get(0).startDate()).isEqualTo(TODAY.minusDays(179));
        assertThat(trend180.get(trend180.size() - 1).endDate()).isEqualTo(TODAY);
    }

    @Test
    void shouldBuildMonthlyBucketsForFullYearAndMultiYearRanges() {
        OrgOverviewTimeRange singleYear = OrgOverviewTimeRange.resolve(
                LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31), TODAY);
        List<TrendPointResultBO> singleYearTrend = singleYear.buildTrend(List.of(), List.of(), TODAY);
        assertThat(singleYearTrend).hasSize(12);
        assertThat(singleYearTrend.get(0).label()).isEqualTo("1 月");
        assertThat(singleYearTrend.get(11).label()).isEqualTo("12 月");

        OrgOverviewTimeRange multiYear = OrgOverviewTimeRange.resolve(
                LocalDate.of(2025, 10, 1), LocalDate.of(2026, 6, 15), TODAY);
        List<TrendPointResultBO> multiYearTrend = multiYear.buildTrend(List.of(), List.of(), TODAY);
        assertThat(multiYearTrend).hasSize(9);
        assertThat(multiYearTrend.get(0).label()).isEqualTo("25/10月");
        assertThat(multiYearTrend.get(8).label()).isEqualTo("26/6月");
    }

    @Test
    void shouldHandle90DayTailClampingAndIgnoreOutOfRangeOrNullTimestamps() {
        OrgOverviewTimeRange range90 = OrgOverviewTimeRange.resolve(TODAY.minusDays(88), TODAY, TODAY); // 89 days
        CompletedTaskRowBO inRange = completedTask(1L, LocalDateTime.of(2026, 6, 10, 10, 0));
        CompletedTaskRowBO outOfRange = completedTask(2L, LocalDateTime.of(2025, 1, 1, 10, 0));
        CompletedTaskRowBO nullTime = new CompletedTaskRowBO(3L, 1L, 10L, 100L, "翻译", 1, 5L, null, null, null);

        ItemPeriodRowBO notCompleted = new ItemPeriodRowBO(1L, 10L, 1,
                LocalDateTime.of(2026, 6, 1, 9, 0), LocalDateTime.of(2026, 6, 2, 9, 0));
        ItemPeriodRowBO completedOutOfRange = new ItemPeriodRowBO(2L, 10L, 2,
                LocalDateTime.of(2025, 1, 1, 9, 0), LocalDateTime.of(2025, 1, 5, 9, 0));
        ItemPeriodRowBO nullItem = new ItemPeriodRowBO(3L, 10L, 2, null, null);

        List<TrendPointResultBO> trend = range90.buildTrend(
                List.of(inRange, outOfRange, nullTime),
                List.of(notCompleted, completedOutOfRange, nullItem),
                TODAY);
        assertThat(trend).hasSize(6);
        assertThat(trend.get(trend.size() - 1).endDate()).isEqualTo(TODAY);
        assertThat(trend.stream().mapToInt(TrendPointResultBO::completedTaskCount).sum()).isEqualTo(1);
        assertThat(trend.stream().mapToInt(TrendPointResultBO::createdItemCount).sum()).isEqualTo(1);
        assertThat(trend.stream().mapToInt(TrendPointResultBO::completedItemCount).sum()).isEqualTo(0);
    }

    private static CompletedTaskRowBO completedTask(Long id, LocalDateTime completedAt) {
        return new CompletedTaskRowBO(id, 1L, 10L, 100L, "翻译", 1, 5L,
                completedAt.minusHours(2), completedAt, completedAt.minusHours(3));
    }
}

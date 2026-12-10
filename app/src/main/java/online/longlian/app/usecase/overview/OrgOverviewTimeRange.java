package online.longlian.app.usecase.overview;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.CompletedTaskRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.ItemPeriodRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.TrendPointResultBO;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * 协作概况时间范围解析、校验与趋势分桶算法。
 * 未指定起止日期时默认取当年（1月1日至今）。
 */
record OrgOverviewTimeRange(
        LocalDate startDate,
        LocalDate endDate,
        LocalDateTime startDateTime,
        LocalDateTime endExclusive,
        int days
) {

    private static final int MAX_SPAN_DAYS = 1830;
    private static final DateTimeFormatter MD_FORMAT = DateTimeFormatter.ofPattern("MM/dd");

    static OrgOverviewTimeRange resolve(LocalDate rawStart, LocalDate rawEnd, LocalDate today) {
        LocalDate end = rawEnd == null ? today : rawEnd;
        LocalDate start = rawStart == null
                ? (rawEnd == null ? today.withDayOfYear(1) : end)
                : rawStart;
        if (start.isAfter(end)) {
            throw new AppException(ResultCode.PARAM_ERROR, "开始日期不能晚于结束日期");
        }
        if (end.isAfter(today)) {
            throw new AppException(ResultCode.PARAM_ERROR, "结束日期不能晚于今天");
        }
        long span = ChronoUnit.DAYS.between(start, end) + 1;
        if (span > MAX_SPAN_DAYS) {
            throw new AppException(ResultCode.PARAM_ERROR, "查询时间跨度不能超过 5 年");
        }
        return new OrgOverviewTimeRange(
                start,
                end,
                start.atStartOfDay(),
                end.plusDays(1).atStartOfDay(),
                (int) span);
    }

    List<TrendPointResultBO> buildTrend(
            List<CompletedTaskRowBO> completedTasks,
            List<ItemPeriodRowBO> items,
            LocalDate today) {
        List<Bucket> buckets = createBuckets(today);
        int[] taskCounts = new int[buckets.size()];
        int[] createdCounts = new int[buckets.size()];
        int[] completedCounts = new int[buckets.size()];

        for (CompletedTaskRowBO task : completedTasks) {
            int idx = locateBucket(buckets, task.getCompletedAt());
            if (idx >= 0) {
                taskCounts[idx]++;
            }
        }
        for (ItemPeriodRowBO item : items) {
            if (isInRange(item.getCreatedAt())) {
                int idx = locateBucket(buckets, item.getCreatedAt());
                if (idx >= 0) {
                    createdCounts[idx]++;
                }
            }
            if (Integer.valueOf(2).equals(item.getStatus()) && isInRange(item.getCompletedAt())) {
                int idx = locateBucket(buckets, item.getCompletedAt());
                if (idx >= 0) {
                    completedCounts[idx]++;
                }
            }
        }

        List<TrendPointResultBO> result = new ArrayList<>(buckets.size());
        for (int i = 0; i < buckets.size(); i++) {
            Bucket bucket = buckets.get(i);
            result.add(new TrendPointResultBO(
                    bucket.label(),
                    bucket.startDate(),
                    bucket.endDate(),
                    taskCounts[i],
                    createdCounts[i],
                    completedCounts[i]));
        }
        return result;
    }

    boolean isInRange(LocalDateTime time) {
        return time != null && !time.isBefore(startDateTime) && time.isBefore(endExclusive);
    }

    private List<Bucket> createBuckets(LocalDate today) {
        if (days == 1) {
            return createSingleDayBuckets();
        }
        if (days <= 14) {
            return createDailyBuckets(today);
        }
        if (days <= 45) {
            return createFixedSpanBuckets(Math.max(3, (int) Math.ceil(days / 10.0)));
        }
        if (days <= 190) {
            int targetBuckets = days <= 100 ? 6 : 9;
            return createFixedSpanBuckets(Math.max(7, (int) Math.ceil((double) days / targetBuckets)));
        }
        return createMonthlyBuckets();
    }

    private List<Bucket> createSingleDayBuckets() {
        List<Bucket> list = new ArrayList<>(6);
        for (int hour = 0; hour < 24; hour += 4) {
            String label = String.format("%02d–%02d", hour, hour + 4);
            LocalDateTime bStart = startDate.atTime(hour, 0);
            LocalDateTime bEnd = hour + 4 == 24 ? startDate.plusDays(1).atStartOfDay() : startDate.atTime(hour + 4, 0);
            list.add(new Bucket(label, startDate, startDate, bStart, bEnd));
        }
        return list;
    }

    private List<Bucket> createDailyBuckets(LocalDate today) {
        List<Bucket> list = new ArrayList<>(days);
        for (int i = 0; i < days; i++) {
            LocalDate d = startDate.plusDays(i);
            String label = d.equals(today) ? "今天" : d.format(MD_FORMAT);
            list.add(new Bucket(label, d, d, d.atStartOfDay(), d.plusDays(1).atStartOfDay()));
        }
        return list;
    }

    private List<Bucket> createFixedSpanBuckets(int spanDays) {
        List<Bucket> list = new ArrayList<>();
        LocalDate cursor = startDate;
        while (!cursor.isAfter(endDate)) {
            LocalDate bucketEnd = cursor.plusDays(spanDays - 1L);
            if (bucketEnd.isAfter(endDate)) {
                bucketEnd = endDate;
            }
            list.add(new Bucket(
                    cursor.format(MD_FORMAT),
                    cursor,
                    bucketEnd,
                    cursor.atStartOfDay(),
                    bucketEnd.plusDays(1).atStartOfDay()));
            cursor = bucketEnd.plusDays(1);
        }
        return list;
    }

    private List<Bucket> createMonthlyBuckets() {
        List<Bucket> list = new ArrayList<>();
        YearMonth startYm = YearMonth.from(startDate);
        YearMonth endYm = YearMonth.from(endDate);
        boolean multiYear = startYm.getYear() != endYm.getYear();
        YearMonth cursor = startYm;
        while (!cursor.isAfter(endYm)) {
            LocalDate bStart = cursor.equals(startYm) ? startDate : cursor.atDay(1);
            LocalDate bEnd = cursor.equals(endYm) ? endDate : cursor.atEndOfMonth();
            String label = multiYear
                    ? String.format("%02d/%d月", cursor.getYear() % 100, cursor.getMonthValue())
                    : cursor.getMonthValue() + " 月";
            list.add(new Bucket(label, bStart, bEnd, bStart.atStartOfDay(), bEnd.plusDays(1).atStartOfDay()));
            cursor = cursor.plusMonths(1);
        }
        return list;
    }

    private static int locateBucket(List<Bucket> buckets, LocalDateTime time) {
        if (time == null) {
            return -1;
        }
        for (int i = 0; i < buckets.size(); i++) {
            Bucket bucket = buckets.get(i);
            if (!time.isBefore(bucket.start()) && time.isBefore(bucket.endExcl())) {
                return i;
            }
        }
        return -1;
    }

    private record Bucket(
            String label,
            LocalDate startDate,
            LocalDate endDate,
            LocalDateTime start,
            LocalDateTime endExcl
    ) {
    }
}

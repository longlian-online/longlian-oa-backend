package online.longlian.app.common.util;

import com.baomidou.mybatisplus.core.metadata.IPage;
import online.longlian.app.pojo.bo.common.PageResultBO;

import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * 分页结果构建工具，收敛 Service/UseCase 中重复的空页判断与记录映射样板。
 */
public final class PageResults {

    private PageResults() {
    }

    public static <T> PageResultBO<T> empty() {
        return new PageResultBO<>(Collections.emptyList(), 0L);
    }

    public static <T> PageResultBO<T> empty(long total) {
        return new PageResultBO<>(Collections.emptyList(), total);
    }

    public static <T> PageResultBO<T> of(List<T> list, long total) {
        return new PageResultBO<>(list, total);
    }

    public static <T> PageResultBO<T> from(IPage<T> page) {
        List<T> records = page.getRecords();
        if (records == null || records.isEmpty()) {
            return empty(page.getTotal());
        }
        return new PageResultBO<>(records, page.getTotal());
    }

    public static <E, R> PageResultBO<R> from(IPage<E> page, Function<E, R> mapper) {
        List<E> records = page.getRecords();
        if (records == null || records.isEmpty()) {
            return empty(page.getTotal());
        }
        return new PageResultBO<>(records.stream().map(mapper).toList(), page.getTotal());
    }

    public static <T> List<T> slice(List<T> items, int pageNum, int pageSize) {
        if (items == null || items.isEmpty() || pageNum < 1 || pageSize < 1) {
            return List.of();
        }
        long from = (long) (pageNum - 1) * pageSize;
        if (from >= items.size()) {
            return List.of();
        }
        int to = (int) Math.min(from + pageSize, items.size());
        return List.copyOf(items.subList((int) from, to));
    }

    public static <E, R> PageResultBO<R> fromBatch(IPage<E> page, Function<List<E>, List<R>> batchAssembler) {
        List<E> records = page.getRecords();
        if (records == null || records.isEmpty()) {
            return empty(page.getTotal());
        }
        return new PageResultBO<>(batchAssembler.apply(records), page.getTotal());
    }
}

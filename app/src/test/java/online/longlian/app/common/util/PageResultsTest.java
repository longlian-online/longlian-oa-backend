package online.longlian.app.common.util;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.pojo.bo.common.PageResultBO;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class PageResultsTest {

    @Test
    void empty_returnsZeroTotalAndEmptyList() {
        PageResultBO<String> result = PageResults.empty();
        assertThat(result.getList()).isEmpty();
        assertThat(result.getTotal()).isZero();
    }

    @Test
    void emptyWithTotal_preservesTotal() {
        PageResultBO<String> result = PageResults.empty(42L);
        assertThat(result.getList()).isEmpty();
        assertThat(result.getTotal()).isEqualTo(42L);
    }

    @Test
    void of_wrapsListAndTotal() {
        PageResultBO<String> result = PageResults.of(List.of("a", "b"), 10L);
        assertThat(result.getList()).containsExactly("a", "b");
        assertThat(result.getTotal()).isEqualTo(10L);
    }

    @Test
    void fromPage_emptyOrNullRecords_returnsEmpty() {
        Page<String> emptyPage = new Page<>(1, 10, 5L);
        emptyPage.setRecords(List.of());
        PageResultBO<String> emptyResult = PageResults.from(emptyPage);
        assertThat(emptyResult.getList()).isEmpty();
        assertThat(emptyResult.getTotal()).isEqualTo(5L);

        Page<String> nullPage = new Page<>(1, 10, 3L);
        nullPage.setRecords(null);
        PageResultBO<String> nullResult = PageResults.from(nullPage);
        assertThat(nullResult.getList()).isEmpty();
        assertThat(nullResult.getTotal()).isEqualTo(3L);
    }

    @Test
    void fromPage_mapsRecords() {
        Page<Integer> page = new Page<>(1, 10, 20L);
        page.setRecords(List.of(1, 2, 3));

        PageResultBO<String> result = PageResults.from(page, i -> "v" + i);
        assertThat(result.getList()).containsExactly("v1", "v2", "v3");
        assertThat(result.getTotal()).isEqualTo(20L);
    }

    @Test
    void fromPageMapper_skipsMapperWhenEmpty() {
        Page<Integer> page = new Page<>(1, 10, 7L);
        page.setRecords(List.of());
        AtomicBoolean invoked = new AtomicBoolean(false);

        PageResultBO<String> result = PageResults.from(page, i -> {
            invoked.set(true);
            return String.valueOf(i);
        });
        assertThat(invoked).isFalse();
        assertThat(result.getList()).isEmpty();
        assertThat(result.getTotal()).isEqualTo(7L);
    }

    @Test
    void fromBatch_skipsAssemblerWhenEmptyAndAssemblesWhenPresent() {
        Page<Integer> emptyPage = new Page<>(1, 10, 4L);
        emptyPage.setRecords(List.of());
        AtomicBoolean invoked = new AtomicBoolean(false);

        PageResultBO<String> emptyResult = PageResults.fromBatch(emptyPage, list -> {
            invoked.set(true);
            return List.of("never");
        });
        assertThat(invoked).isFalse();
        assertThat(emptyResult.getList()).isEmpty();
        assertThat(emptyResult.getTotal()).isEqualTo(4L);

        Page<Integer> page = new Page<>(1, 10, 9L);
        page.setRecords(List.of(10, 20));
        PageResultBO<String> result = PageResults.fromBatch(page, list -> list.stream().map(Object::toString).toList());
        assertThat(result.getList()).containsExactly("10", "20");
        assertThat(result.getTotal()).isEqualTo(9L);
    }
}

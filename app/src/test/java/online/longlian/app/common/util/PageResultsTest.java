package online.longlian.app.common.util;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.pojo.bo.common.PageResultBO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PageResultsTest {

    @Test
    void shouldConvertNonEmptyPageViaFrom() {
        Page<String> page = new Page<>(1, 10);
        page.setTotal(5);
        page.setRecords(List.of("a", "b"));
        PageResultBO<String> result = PageResults.from(page);
        assertThat(result.getList()).containsExactly("a", "b");
        assertThat(result.getTotal()).isEqualTo(5);
    }
}

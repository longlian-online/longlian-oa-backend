package online.longlian.app.common.util;

import online.longlian.app.common.enumeration.SortDirection;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class ChineseNameOrderTest {

    private record Entry(Long id, String name, int priority) {
        Entry(Long id, String name) {
            this(id, name, 0);
        }
    }

    @Test
    void shouldSortChineseNamesByPinyinWithLatinBeforeHanziAndNaturalNumbers() {
        List<Entry> entries = new ArrayList<>(List.of(
                new Entry(1L, "黑山羊与剧毒玛德琳"),
                new Entry(2L, "这份恋爱是游戏终局"),
                new Entry(3L, "百合合租屋"),
                new Entry(4L, "傲娇主人与兽耳猫娘"),
                new Entry(5L, "魔王与百合"),
                new Entry(6L, "喵星人"),
                new Entry(7L, "漫畫"),
                new Entry(8L, "HAPPY百合时光"),
                new Entry(9L, "Happy Storm Birthday!"),
                new Entry(10L, "[少年畫報社] [月石]"),
                new Entry(11L, "第10话"),
                new Entry(12L, "第2话"),
                new Entry(13L, null)));

        ChineseNameOrder.sort(entries, Entry::name, Entry::id, SortDirection.ASC);
        assertThat(entries).extracting(Entry::name).containsExactly(
                "[少年畫報社] [月石]",
                "Happy Storm Birthday!",
                "HAPPY百合时光",
                "傲娇主人与兽耳猫娘",
                "百合合租屋",
                "第2话",
                "第10话",
                "黑山羊与剧毒玛德琳",
                "漫畫",
                "喵星人",
                "魔王与百合",
                "这份恋爱是游戏终局",
                null);

        ChineseNameOrder.sort(entries, Entry::name, Entry::id, SortDirection.DESC);
        assertThat(entries).extracting(Entry::name).containsExactly(
                "这份恋爱是游戏终局",
                "魔王与百合",
                "喵星人",
                "漫畫",
                "黑山羊与剧毒玛德琳",
                "第10话",
                "第2话",
                "百合合租屋",
                "傲娇主人与兽耳猫娘",
                "HAPPY百合时光",
                "Happy Storm Birthday!",
                "[少年畫報社] [月石]",
                null);
    }

    @Test
    void shouldBreakCaseInsensitiveAndDuplicateNameTiesDeterministically() {
        List<Entry> entries = new ArrayList<>(List.of(
                new Entry(3L, "alpha"),
                new Entry(2L, "Alpha"),
                new Entry(1L, "Alpha")));

        ChineseNameOrder.sort(entries, Entry::name, Entry::id, SortDirection.ASC);
        assertThat(entries).extracting(Entry::id).containsExactly(1L, 2L, 3L);

        ChineseNameOrder.sort(entries, Entry::name, Entry::id, SortDirection.DESC);
        assertThat(entries).extracting(Entry::id).containsExactly(3L, 1L, 2L);
    }

    @Test
    void shouldSupportPrimaryOrderAndSkipTrivialLists() {
        assertThatCode(() -> ChineseNameOrder.sort((List<Entry>) null, Entry::name, Entry::id, SortDirection.ASC))
                .doesNotThrowAnyException();

        List<Entry> empty = new ArrayList<>();
        ChineseNameOrder.sort(empty, Entry::name, Entry::id, SortDirection.ASC);
        assertThat(empty).isEmpty();

        List<Entry> single = new ArrayList<>(List.of(new Entry(1L, "漫画", 1)));
        ChineseNameOrder.sort(single, Entry::name, Entry::id, SortDirection.ASC);
        assertThat(single).extracting(Entry::id).containsExactly(1L);

        List<Entry> prioritized = new ArrayList<>(List.of(
                new Entry(1L, "停用类型", 5),
                new Entry(2L, "漫画", 5),
                new Entry(3L, "小说", 1)));
        ChineseNameOrder.sort(prioritized,
                Comparator.comparingInt(Entry::priority).reversed(),
                Entry::name, Entry::id, SortDirection.ASC);
        assertThat(prioritized).extracting(Entry::name).containsExactly("漫画", "停用类型", "小说");
    }

    @Test
    void shouldSlicePagesSafelyAndDecoupleFromBackingList() {
        List<String> items = new ArrayList<>(List.of("a", "b", "c", "d", "e"));

        List<String> page1 = PageResults.slice(items, 1, 2);
        assertThat(page1).containsExactly("a", "b");
        items.add("f");
        assertThat(page1).containsExactly("a", "b");

        assertThat(PageResults.slice(items, 3, 2)).containsExactly("e", "f");
        assertThat(PageResults.slice(items, 4, 2)).isEmpty();
        assertThat(PageResults.slice(items, Integer.MAX_VALUE, 50)).isEmpty();
        assertThat(PageResults.slice(null, 1, 2)).isEmpty();
        assertThat(PageResults.slice(List.of(), 1, 2)).isEmpty();
        assertThat(PageResults.slice(items, 0, 2)).isEmpty();
        assertThat(PageResults.slice(items, 1, 0)).isEmpty();
    }
}

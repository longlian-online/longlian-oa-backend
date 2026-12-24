package online.longlian.app.common.util;

import com.ibm.icu.text.CollationKey;
import com.ibm.icu.text.Collator;
import com.ibm.icu.text.RuleBasedCollator;
import com.ibm.icu.util.ULocale;
import online.longlian.app.common.enumeration.SortDirection;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

/**
 * 中文名称自然排序：按 CLDR 拼音序排列汉字（兼容简繁体与生僻字），拉丁字母不区分大小写且排在汉字之前，数字按数值大小比较。
 */
public final class ChineseNameOrder {

    private static final Collator PINYIN_COLLATOR = createCollator();

    private ChineseNameOrder() {
    }

    private static Collator createCollator() {
        RuleBasedCollator collator = (RuleBasedCollator) Collator.getInstance(
                ULocale.forLanguageTag("zh-u-co-pinyin-kr-latn-hani"));
        collator.setStrength(Collator.SECONDARY);
        collator.setNumericCollation(true);
        collator.freeze();
        return collator;
    }

    private record NameKey(CollationKey collationKey, String raw) implements Comparable<NameKey> {
        @Override
        public int compareTo(NameKey other) {
            int primary = this.collationKey.compareTo(other.collationKey);
            if (primary != 0) {
                return primary;
            }
            return this.raw.compareTo(other.raw);
        }
    }

    private record Keyed<T>(T item, NameKey key, Long id) {
    }

    private static NameKey nameKey(String name) {
        if (name == null) {
            return null;
        }
        return new NameKey(PINYIN_COLLATOR.getCollationKey(name), name);
    }

    public static <T> void sort(
            List<T> items,
            Function<T, String> nameExtractor,
            Function<T, Long> idExtractor,
            SortDirection orderDir) {
        sort(items, null, nameExtractor, idExtractor, orderDir);
    }

    public static <T> void sort(
            List<T> items,
            Comparator<T> primaryOrder,
            Function<T, String> nameExtractor,
            Function<T, Long> idExtractor,
            SortDirection orderDir) {
        if (items == null || items.size() < 2) {
            return;
        }
        List<Keyed<T>> keyed = new ArrayList<>(items.size());
        for (T item : items) {
            keyed.add(new Keyed<>(item, nameKey(nameExtractor.apply(item)), idExtractor.apply(item)));
        }
        Comparator<NameKey> keyOrder = orderDir == SortDirection.DESC
                ? Comparator.reverseOrder()
                : Comparator.naturalOrder();
        Comparator<Keyed<T>> comparator = Comparator
                .comparing(Keyed<T>::key, Comparator.nullsLast(keyOrder))
                .thenComparing(Keyed<T>::id, Comparator.nullsLast(Long::compareTo));
        if (primaryOrder != null) {
            comparator = Comparator.comparing(Keyed<T>::item, primaryOrder).thenComparing(comparator);
        }
        keyed.sort(comparator);
        for (int i = 0; i < keyed.size(); i++) {
            items.set(i, keyed.get(i).item());
        }
    }
}

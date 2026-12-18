package io.newstoon.rag;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** 문자 조합이 나타나는 차원만 기록하는 이진 희소 벡터. 문서와 질의에 같은 규칙을 쓴다. */
final class LocalEmbedding {
    static final String ENCODER = "char-2-3-v1";
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");

    private LocalEmbedding() {}

    static Set<String> encode(String text) {
        var normalized = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        var words = WORD.matcher(normalized);
        var features = new TreeSet<String>();
        while (words.find()) {
            var word = words.group();
            int[] letters = word.codePoints().toArray();
            if (letters.length == 1) features.add(word);
            for (int i = 0; i + 1 < letters.length; i++) {
                features.add(new String(letters, i, 2));
                if (i + 2 < letters.length) features.add(new String(letters, i, 3));
            }
        }
        return features;
    }

    // 각 차원은 문자와 숫자로만 구성되므로 공백으로 구분해 손실 없이 저장할 수 있다.
    static String serialize(String text) {
        return String.join(" ", encode(text));
    }

    static double cosine(Set<String> query, String stored) {
        if (query.isEmpty() || stored.isEmpty()) return 0;
        String[] features = stored.split(" ");
        int common = 0;
        for (var feature : features) {
            if (query.contains(feature)) common++;
        }
        return common / Math.sqrt((double) query.size() * features.length);
    }
}

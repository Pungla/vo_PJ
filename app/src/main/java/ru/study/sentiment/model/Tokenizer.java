package ru.study.sentiment.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Токенизатор русского и английского текста: нижний регистр, «ё» → «е», удаление стоп-слов
 * и пометка слова после отрицания префиксом {@code not_} («не нравится» → «not_нравится»),
 * чтобы модель различала «нравится» и «не нравится».
 */
public final class Tokenizer {

    private static final Pattern NON_WORD = Pattern.compile("[^\\p{L}\\p{Nd}]+");

    private static final Set<String> NEGATIONS = Set.of("not", "no", "never", "не", "нет", "ни", "никогда");

    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "the", "is", "are", "was", "were", "be", "been", "am", "i", "you", "it", "its",
            "this", "that", "to", "of", "in", "on", "at", "for", "and", "or", "with", "by", "as", "so",
            "me", "my", "we", "our", "do", "does", "did", "all", "very", "too",
            "и", "в", "во", "на", "с", "со", "к", "по", "за", "из", "у", "о", "об", "это", "что", "как",
            "а", "но", "же", "ли", "бы", "я", "мы", "ты", "вы", "он", "она", "они", "мне", "меня",
            "мой", "моя", "все", "очень", "так", "там", "тут", "для", "до", "от", "при");

    private Tokenizer() {
    }

    public static List<String> tokens(String text) {
        String normalized = text.toLowerCase(Locale.ROOT)
                .replace('ё', 'е')
                .replace("n't", " not")
                .replace("n’t", " not")
                .replace(":)", " emopos ")
                .replace(":(", " emoneg ");
        List<String> result = new ArrayList<>();
        boolean negate = false;
        for (String word : NON_WORD.split(normalized)) {
            if (word.isEmpty() || STOP_WORDS.contains(word)) {
                continue;
            }
            if (NEGATIONS.contains(word)) {
                negate = true;
                continue;
            }
            result.add(negate ? "not_" + word : word);
            negate = false;
        }
        return result;
    }
}

package ru.study.sentiment.model;

import java.util.Locale;

/** Классы тональности, которые различает модель. */
public enum Sentiment {
    POSITIVE, NEGATIVE, NEUTRAL;

    /** Метка в нижнем регистре: так класс выводится в JSON и в метках Prometheus. */
    public String label() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Sentiment fromLabel(String label) {
        return valueOf(label.trim().toUpperCase(Locale.ROOT));
    }
}

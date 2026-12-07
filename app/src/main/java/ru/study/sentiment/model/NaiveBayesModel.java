package ru.study.sentiment.model;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Мультиномиальный наивный байесовский классификатор тональности со сглаживанием Лапласа.
 * <pre>
 *   P(c | текст) ∝ P(c) · Π P(w | c),   P(w | c) = (n(w, c) + α) / (N(c) + α · |V|)
 * </pre>
 * Вычисления ведутся в логарифмах; итоговые вероятности классов нормируются (softmax).
 * Слова, которых нет в словаре, пропускаются; если знакомых слов нет, текст считается нейтральным.
 */
public final class NaiveBayesModel {

    public record Sample(Sentiment label, String text) {
    }

    public record Prediction(Sentiment sentiment, double confidence, Map<String, Double> scores, int knownTokens) {
    }

    private static final double ALPHA = 1.0;
    private static final Sentiment[] CLASSES = Sentiment.values();

    private final Map<String, int[]> wordCounts = new HashMap<>();
    private final int[] docCounts = new int[CLASSES.length];
    private final long[] tokenTotals = new long[CLASSES.length];
    private int sampleCount;

    private NaiveBayesModel() {
    }

    /** Обучение: подсчёт частот слов по классам (один проход по корпусу). */
    public static NaiveBayesModel train(Collection<Sample> samples) {
        if (samples.isEmpty()) {
            throw new IllegalArgumentException("Обучающая выборка пуста");
        }
        NaiveBayesModel model = new NaiveBayesModel();
        for (Sample sample : samples) {
            int c = sample.label().ordinal();
            model.docCounts[c]++;
            model.sampleCount++;
            for (String token : Tokenizer.tokens(sample.text())) {
                model.wordCounts.computeIfAbsent(token, k -> new int[CLASSES.length])[c]++;
                model.tokenTotals[c]++;
            }
        }
        return model;
    }

    public Prediction predict(String text) {
        List<String> known = Tokenizer.tokens(text).stream().filter(wordCounts::containsKey).toList();
        int vocabulary = wordCounts.size();

        double[] logProb = new double[CLASSES.length];
        for (int c = 0; c < CLASSES.length; c++) {
            logProb[c] = Math.log((double) docCounts[c] / sampleCount);
            for (String token : known) {
                logProb[c] += Math.log((wordCounts.get(token)[c] + ALPHA) / (tokenTotals[c] + ALPHA * vocabulary));
            }
        }

        double max = Arrays.stream(logProb).max().orElse(0);
        double[] prob = new double[CLASSES.length];
        double sum = 0;
        for (int c = 0; c < CLASSES.length; c++) {
            prob[c] = Math.exp(logProb[c] - max);
            sum += prob[c];
        }

        Map<String, Double> scores = new LinkedHashMap<>();
        int best = Sentiment.NEUTRAL.ordinal();
        for (int c = 0; c < CLASSES.length; c++) {
            prob[c] /= sum;
            scores.put(CLASSES[c].label(), round(prob[c]));
        }
        if (!known.isEmpty()) {
            for (int c = 0; c < CLASSES.length; c++) {
                if (prob[c] > prob[best]) {
                    best = c;
                }
            }
        }
        return new Prediction(CLASSES[best], round(prob[best]), scores, known.size());
    }

    public int vocabularySize() {
        return wordCounts.size();
    }

    public int sampleCount() {
        return sampleCount;
    }

    private static double round(double value) {
        return Math.round(value * 1000) / 1000.0;
    }
}

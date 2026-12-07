package ru.study.sentiment.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Service;
import ru.study.sentiment.model.NaiveBayesModel;
import ru.study.sentiment.model.Sentiment;
import ru.study.sentiment.model.TrainingData;

import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;

/** Обучает модель при старте приложения и публикует её метрики для Prometheus. */
@Service
public class SentimentService {

    public static final String MODEL_NAME = "naive-bayes-ru-en";
    public static final String MODEL_VERSION = "1.0";
    private static final String CORPUS = "model/sentiment-corpus.txt";

    private final NaiveBayesModel model;
    private final long trainingMillis;
    private final Timer inferenceTimer;
    private final Map<Sentiment, Counter> predictions = new EnumMap<>(Sentiment.class);

    public SentimentService(MeterRegistry registry) throws IOException {
        long start = System.nanoTime();
        this.model = NaiveBayesModel.train(TrainingData.load(CORPUS));
        this.trainingMillis = (System.nanoTime() - start) / 1_000_000;

        // sentiment_inference_seconds_* — время инференса (гистограмма для перцентилей)
        this.inferenceTimer = Timer.builder("sentiment.inference")
                .description("Время инференса модели тональности")
                .publishPercentileHistogram()
                .register(registry);
        // sentiment_predictions_total{sentiment="..."} — число предсказаний по классам
        for (Sentiment sentiment : Sentiment.values()) {
            predictions.put(sentiment, Counter.builder("sentiment.predictions")
                    .description("Количество предсказаний по классам тональности")
                    .tag("sentiment", sentiment.label())
                    .register(registry));
        }
        // sentiment_model_vocabulary — размер словаря модели
        Gauge.builder("sentiment.model.vocabulary", model, NaiveBayesModel::vocabularySize)
                .description("Размер словаря модели")
                .register(registry);
    }

    public NaiveBayesModel.Prediction analyze(String text) {
        NaiveBayesModel.Prediction prediction = inferenceTimer.record(() -> model.predict(text));
        predictions.get(prediction.sentiment()).increment();
        return prediction;
    }

    public NaiveBayesModel model() {
        return model;
    }

    public long trainingMillis() {
        return trainingMillis;
    }
}

package ru.study.sentiment.service;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;
import ru.study.sentiment.model.NaiveBayesModel;

/** Состояние модели в /actuator/health; входит в readiness-пробу Kubernetes. */
@Component
public class ModelHealthIndicator implements HealthIndicator {

    private final SentimentService service;

    public ModelHealthIndicator(SentimentService service) {
        this.service = service;
    }

    @Override
    public Health health() {
        NaiveBayesModel model = service.model();
        Health.Builder builder = model.vocabularySize() > 0 ? Health.up() : Health.down();
        return builder
                .withDetail("name", SentimentService.MODEL_NAME)
                .withDetail("vocabulary", model.vocabularySize())
                .withDetail("trainingSamples", model.sampleCount())
                .build();
    }
}

package ru.study.sentiment.api;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import ru.study.sentiment.model.NaiveBayesModel;
import ru.study.sentiment.service.SentimentService;

import java.net.InetAddress;
import java.util.Map;

/**
 * REST API анализа тональности.
 * <ul>
 *   <li>GET  /api/sentiment?text=hello → {"sentiment":"positive", ...}</li>
 *   <li>POST /api/sentiment с телом {"text":"..."}</li>
 *   <li>GET  /api/model — сведения о модели</li>
 * </ul>
 * В ответ добавлены имя пода и узла: по ним видно, как Service распределяет запросы между репликами.
 */
@RestController
@RequestMapping("/api")
public class SentimentController {

    private static final int MAX_LENGTH = 5000;

    public record SentimentRequest(String text) {
    }

    public record SentimentResponse(String sentiment, double confidence, Map<String, Double> scores,
                                    String text, String model, String pod, String node) {
    }

    public record ModelInfo(String name, String version, String algorithm, int vocabulary,
                            int trainingSamples, long trainingMillis) {
    }

    private final SentimentService service;
    private final String pod;
    private final String node;

    public SentimentController(SentimentService service) {
        this.service = service;
        this.pod = env("POD_NAME", hostname());
        this.node = env("NODE_NAME", "local");
    }

    @GetMapping("/sentiment")
    public SentimentResponse analyzeGet(@RequestParam(required = false) String text) {
        return predict(text);
    }

    @PostMapping("/sentiment")
    public SentimentResponse analyzePost(@RequestBody SentimentRequest request) {
        return predict(request.text());
    }

    @GetMapping("/model")
    public ModelInfo model() {
        NaiveBayesModel model = service.model();
        return new ModelInfo(SentimentService.MODEL_NAME, SentimentService.MODEL_VERSION,
                "multinomial naive Bayes, Laplace smoothing", model.vocabularySize(),
                model.sampleCount(), service.trainingMillis());
    }

    private SentimentResponse predict(String text) {
        if (text == null || text.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Параметр text не должен быть пустым");
        }
        if (text.length() > MAX_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Текст длиннее " + MAX_LENGTH + " символов");
        }
        NaiveBayesModel.Prediction p = service.analyze(text);
        return new SentimentResponse(p.sentiment().label(), p.confidence(), p.scores(), text,
                SentimentService.MODEL_NAME, pod, node);
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String hostname() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "unknown";
        }
    }
}

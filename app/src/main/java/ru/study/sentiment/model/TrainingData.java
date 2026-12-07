package ru.study.sentiment.model;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Загрузка размеченного корпуса из ресурса: строки вида «positive | текст», «#» — комментарий. */
public final class TrainingData {

    private TrainingData() {
    }

    public static List<NaiveBayesModel.Sample> load(String resource) throws IOException {
        InputStream in = TrainingData.class.getClassLoader().getResourceAsStream(resource);
        if (in == null) {
            throw new FileNotFoundException("Не найден ресурс " + resource);
        }
        List<NaiveBayesModel.Sample> samples = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] parts = line.split("\\|", 2);
                if (parts.length != 2) {
                    throw new IOException("Неверная строка корпуса: " + line);
                }
                samples.add(new NaiveBayesModel.Sample(Sentiment.fromLabel(parts[0]), parts[1].trim()));
            }
        }
        return samples;
    }
}

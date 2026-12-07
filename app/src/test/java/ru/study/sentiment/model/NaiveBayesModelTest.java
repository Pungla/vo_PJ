package ru.study.sentiment.model;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class NaiveBayesModelTest {

    private static NaiveBayesModel model;

    @BeforeAll
    static void train() throws Exception {
        model = NaiveBayesModel.train(TrainingData.load("model/sentiment-corpus.txt"));
    }

    @ParameterizedTest(name = "\"{0}\" -> {1}")
    @CsvSource(delimiter = '|', value = {
            "hello                        | POSITIVE",
            "I really love it, great work | POSITIVE",
            "terrible, it does not work   | NEGATIVE",
            "отличная работа, спасибо     | POSITIVE",
            "ужасный сервис, верните деньги | NEGATIVE",
            "the meeting is on monday     | NEUTRAL",
            "файл отправлен на сервер     | NEUTRAL"
    })
    void classifiesTypicalPhrases(String text, Sentiment expected) {
        assertThat(model.predict(text).sentiment()).isEqualTo(expected);
    }

    @Test
    void negationChangesTheClass() {
        assertThat(model.predict("мне нравится").sentiment()).isEqualTo(Sentiment.POSITIVE);
        assertThat(model.predict("мне не нравится").sentiment()).isEqualTo(Sentiment.NEGATIVE);
    }

    @Test
    void unknownWordsAreNeutral() {
        NaiveBayesModel.Prediction prediction = model.predict("qwerty zxcv");
        assertThat(prediction.sentiment()).isEqualTo(Sentiment.NEUTRAL);
        assertThat(prediction.knownTokens()).isZero();
    }

    @Test
    void probabilitiesSumToOne() {
        double sum = model.predict("great service").scores().values().stream()
                .mapToDouble(Double::doubleValue).sum();
        assertThat(sum).isCloseTo(1.0, within(0.01));
    }
}

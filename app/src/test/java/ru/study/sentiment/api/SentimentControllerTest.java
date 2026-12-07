package ru.study.sentiment.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SentimentControllerTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void helloIsPositive() throws Exception {
        mvc.perform(get("/api/sentiment").param("text", "hello"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sentiment").value("positive"));
    }

    @Test
    void postAcceptsJson() throws Exception {
        mvc.perform(post("/api/sentiment")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"ужасно, ничего не работает\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sentiment").value("negative"));
    }

    @Test
    void blankTextIsBadRequest() throws Exception {
        mvc.perform(get("/api/sentiment").param("text", " "))
                .andExpect(status().isBadRequest());
    }
}

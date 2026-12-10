package com.communitypulse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.web.servlet.MockMvc;

/** Verifies static dashboard assets are served cleanly and enforce safe DOM rendering (no innerHTML). */
@WebMvcTest(useDefaultFilters = false)
class FrontendAssetsTest {

    @Autowired MockMvc mvc;

    @Test
    void servesIndexStylesAndScript() throws Exception {
        String html = mvc.perform(get("/index.html")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(html).contains("CommunityPulse", "Generate Reports", "Load Demo Report", "Measured A/B Comparison");

        mvc.perform(get("/styles.css")).andExpect(status().isOk());

        String js = mvc.perform(get("/app.js")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(js).doesNotContain("innerHTML");
        assertThat(js).contains("safeHttpUrl", "textContent");
    }
}

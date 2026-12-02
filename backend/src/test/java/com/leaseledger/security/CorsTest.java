package com.leaseledger.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.leaseledger.support.ApiTestBase;
import org.junit.jupiter.api.Test;

/** What a browser sees when the React app calls the API from another origin. */
class CorsTest extends ApiTestBase {

    private static final String APP = "http://localhost:5173";

    @Test
    void preflightFromTheAppIsAllowedWithoutAToken() throws Exception {
        mvc.perform(options("/api/properties")
                        .header("Origin", APP)
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "authorization,content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", APP))
                .andExpect(header().exists("Access-Control-Allow-Methods"));
    }

    @Test
    void preflightFromAnotherSiteIsRefused() throws Exception {
        mvc.perform(options("/api/properties")
                        .header("Origin", "https://evil.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void realResponseCarriesTheAllowHeaderSoTheBrowserCanReadIt() throws Exception {
        mvc.perform(get("/api/users/me")
                        .header("Origin", APP)
                        .header("Authorization", "Bearer " + register("TENANT").token()))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", APP));
    }
}

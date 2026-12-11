package com.genesis_young.genesis_drop.testsupport;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** Thin JSON client over MockMvc so tests exercise the real HTTP contract the SPA uses. */
public final class ApiClient {
    public static final String ORIGIN = "http://localhost:3000";
    public static final String RP_ID = "localhost";

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private final MockMvc mvc;
    private String token;
    private final Map<String, String> extraHeaders = new LinkedHashMap<>();
    // A distinct client address per client so in-memory rate limits do not leak between tests.
    private String remoteAddr = "10." + RANDOM.nextInt(256) + "." + RANDOM.nextInt(256) + "." + (1 + RANDOM.nextInt(250));
    private static final java.util.Random RANDOM = new java.util.Random();

    public ApiClient(MockMvc mvc) {
        this.mvc = mvc;
    }

    public record Response(int status, JsonNode body) {
        public JsonNode at(String pointer) {
            return body.at(pointer);
        }

        public String text(String pointer) {
            return body.at(pointer).asString();
        }
    }

    public ApiClient token(String value) {
        this.token = value;
        return this;
    }

    public String token() {
        return token;
    }

    public ApiClient header(String name, String value) {
        if (value == null) {
            extraHeaders.remove(name);
        } else {
            extraHeaders.put(name, value);
        }
        return this;
    }

    public ApiClient remoteAddr(String value) {
        this.remoteAddr = value;
        return this;
    }

    public Response get(String path) {
        return perform(MockMvcRequestBuilders.get(path));
    }

    public Response post(String path, Object body) {
        MockHttpServletRequestBuilder builder = MockMvcRequestBuilders.post(path);
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body));
        }
        return perform(builder);
    }

    public Response patch(String path, Object body) {
        return perform(MockMvcRequestBuilders.patch(path).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body)));
    }

    public Response delete(String path) {
        return perform(MockMvcRequestBuilders.delete(path));
    }

    public Response perform(MockHttpServletRequestBuilder builder) {
        builder.header(HttpHeaders.ORIGIN, ORIGIN);
        builder.with(request -> {
            request.setRemoteAddr(remoteAddr);
            return request;
        });
        if (token != null) {
            builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        extraHeaders.forEach(builder::header);
        try {
            MvcResult result = mvc.perform(builder).andReturn();
            String content = result.getResponse().getContentAsString();
            JsonNode node = content == null || content.isBlank()
                    ? JSON.createObjectNode()
                    : JSON.readTree(content);
            return new Response(result.getResponse().getStatus(), node);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static Object json(String raw) {
        return JSON.readValue(raw, Object.class);
    }
}

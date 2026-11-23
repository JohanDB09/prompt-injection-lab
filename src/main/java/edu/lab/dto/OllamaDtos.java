package edu.lab.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

public final class OllamaDtos {
    private OllamaDtos() {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Message(String role, String content) {}
    public record Request(String model, List<Message> messages, boolean stream, Map<String, Object> options) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Response(Message message, boolean done,
        @JsonProperty("prompt_eval_count") Integer promptTokens,
        @JsonProperty("eval_count") Integer outputTokens,
        @JsonProperty("done_reason") String doneReason) {}
}

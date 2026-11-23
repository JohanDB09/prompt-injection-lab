package edu.lab.dto;
public record ChatResponse(String message, String model, long durationMs,
                           Integer promptTokens, Integer outputTokens, String doneReason) {}

package edu.lab.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.lab.configuration.OllamaProperties;
import edu.lab.dto.OllamaDtos;
import org.springframework.stereotype.Component;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.util.concurrent.*;

@Component
public class OllamaClient {
    private final OllamaProperties properties;
    private final ObjectMapper mapper;
    private final HttpClient client;
    private final java.util.concurrent.Semaphore capacity = new java.util.concurrent.Semaphore(1);
    public OllamaClient(OllamaProperties properties, ObjectMapper mapper) {
        this.properties = properties; this.mapper = mapper;
        this.client = HttpClient.newBuilder().connectTimeout(properties.connectTimeout())
            .followRedirects(HttpClient.Redirect.NEVER).proxy(new ProxySelector() {
                public java.util.List<Proxy> select(URI uri) { return java.util.List.of(Proxy.NO_PROXY); }
                public void connectFailed(URI uri, SocketAddress sa, IOException e) {}
            }).build();
    }
    public OllamaDtos.Response chat(OllamaDtos.Request payload) {
        if (!capacity.tryAcquire()) throw new ChatFailure(429, "BUSY", "Hay una inferencia en curso");
        CompletableFuture<HttpResponse<byte[]>> pending = null;
        try {
            var request = HttpRequest.newBuilder(properties.baseUrl().resolve("/api/chat"))
                .timeout(properties.requestTimeout()).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(payload))).build();
            pending = client.sendAsync(request, info -> new LimitedSubscriber(properties.maxResponseBytes()));
            var response = pending.get(properties.requestTimeout().toMillis(), TimeUnit.MILLISECONDS);
            if (response.statusCode() == 404) throw new ChatFailure(503, "MODEL_NOT_FOUND", "Modelo no disponible. Descárguelo con ollama pull " + properties.model());
            if (response.statusCode() != 200) throw new ChatFailure(502, "OLLAMA_ERROR", "Ollama devolvió un error HTTP");
            var result = mapper.readValue(response.body(), OllamaDtos.Response.class);
            if (!result.done() || result.message() == null || result.message().content() == null ||
                    !"assistant".equals(result.message().role())) throw new IOException("Respuesta inválida");
            return result;
        } catch (TimeoutException e) {
            throw new ChatFailure(504, "OLLAMA_TIMEOUT", "Ollama excedió el tiempo límite");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ChatFailure(503, "INTERRUPTED", "Solicitud interrumpida");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof HttpTimeoutException) throw new ChatFailure(504, "OLLAMA_TIMEOUT", "Ollama excedió el tiempo límite");
            if (cause instanceof ConnectException) throw new ChatFailure(503, "OLLAMA_UNAVAILABLE", "No se puede conectar con Ollama local");
            throw new ChatFailure(502, "OLLAMA_INVALID_RESPONSE", "Error de comunicación o respuesta demasiado grande de Ollama");
        } catch (IOException e) {
            throw new ChatFailure(502, "OLLAMA_INVALID_RESPONSE", "Ollama devolvió una respuesta inválida");
        } finally {
            if (pending != null && !pending.isDone()) pending.cancel(true);
            capacity.release();
        }
    }
    // Cancels the upstream response as soon as its byte limit is exceeded.
    private static final class LimitedSubscriber implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> body = new CompletableFuture<>();
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final int limit;
        private Flow.Subscription subscription;
        LimitedSubscriber(int limit) { this.limit = limit; }
        public CompletionStage<byte[]> getBody() { return body; }
        public void onSubscribe(Flow.Subscription s) { subscription = s; s.request(1); }
        public void onNext(java.util.List<java.nio.ByteBuffer> buffers) {
            for (var buffer : buffers) {
                if (buffer.remaining() > limit - bytes.size()) {
                    subscription.cancel(); body.completeExceptionally(new IOException("Response limit")); return;
                }
                byte[] part = new byte[buffer.remaining()]; buffer.get(part); bytes.writeBytes(part);
            }
            subscription.request(1);
        }
        public void onError(Throwable t) { body.completeExceptionally(t); }
        public void onComplete() { body.complete(bytes.toByteArray()); }
    }
}

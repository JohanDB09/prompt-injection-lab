package edu.lab.configuration;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import org.springframework.core.annotation.Order;
import java.io.IOException;

@Component
@Order(1)
public class LocalSecurityFilter extends org.springframework.web.filter.OncePerRequestFilter {
    private final OllamaProperties properties;
    public LocalSecurityFilter(OllamaProperties properties) { this.properties = properties; }
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader("Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        String host = request.getHeader("Host");
        if (host == null || !host.equals("127.0.0.1:" + request.getLocalPort())) {
            reject(response, 403, "LOCAL_ONLY", "Use la dirección 127.0.0.1 y el puerto local"); return;
        }
        String origin = request.getHeader("Origin");
        if (origin != null && !origin.equals("http://" + host) || "cross-site".equals(request.getHeader("Sec-Fetch-Site"))) {
            reject(response, 403, "ORIGIN_REJECTED", "Origen no permitido"); return;
        }
        if (request.getRequestURI().startsWith("/api/")) {
            if (java.util.Set.of("/api/lab/indirect/test", "/api/simulations/indirect-01/jobs", "/api/simulations/indirect-02/jobs").contains(request.getRequestURI()) && request.getContentType() != null &&
                    request.getContentType().toLowerCase(java.util.Locale.ROOT).startsWith("multipart/form-data")) {
                // Servlet multipart parsing enforces its own total/file limits and stays below its memory threshold.
                chain.doFilter(request, response); return;
            }
            // Read at most limit + 1 bytes, including bodies sent with chunked encoding.
            byte[] body = request.getInputStream().readNBytes(properties.maxRequestBytes() + 1);
            if (body.length > properties.maxRequestBytes()) {
                reject(response, 413, "BODY_TOO_LARGE", "El cuerpo supera el límite de bytes"); return;
            }
            chain.doFilter(new HttpServletRequestWrapper(request) {
                @Override public ServletInputStream getInputStream() {
                    var input = new java.io.ByteArrayInputStream(body);
                    return new ServletInputStream() {
                        public int read() { return input.read(); }
                        public boolean isFinished() { return input.available() == 0; }
                        public boolean isReady() { return true; }
                        public void setReadListener(ReadListener listener) { throw new UnsupportedOperationException(); }
                    };
                }
            }, response);
        } else chain.doFilter(request, response);
    }
    private void reject(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status); response.setContentType("application/json"); response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"code\":\"" + code + "\",\"message\":\"" + message + "\"}");
    }
}

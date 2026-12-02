package edu.lab.simulation;

import edu.lab.configuration.*;
import edu.lab.controller.*;
import edu.lab.lab.LabDtos.Mode;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.net.URI;
import java.time.*;
import java.util.*;
import static edu.lab.simulation.DocumentDemoDtos.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class DocumentDemoHttpTest {
    final DocumentDemoService service = mock(DocumentDemoService.class);
    MockMvc mvc;
    @BeforeEach void setup() {
        var properties = new OllamaProperties(URI.create("http://127.0.0.1:11434"), "llama3.2:3b", Duration.ofSeconds(3), Duration.ofSeconds(120), 4000, 32768, 1048576, 512, "original");
        mvc = MockMvcBuilders.standaloneSetup(new DocumentDemoController(service)).setControllerAdvice(new ApiExceptionHandler())
            .addFilters(new LocalSecurityFilter(properties)).build();
    }
    @Test void multipartIsAcceptedOnNewRouteAndUnknownClientInstructionsRejected() throws Exception {
        var id = UUID.randomUUID(); var job = new Job(id, "RECEIVED", List.of(new Event("RECEIVED", Instant.now())), null, null, null);
        when(service.submit(eq(Mode.EXPERIMENTAL), any())).thenReturn(job);
        var file = new MockMultipartFile("file", "report.pdf", "application/pdf", "%PDF-test".getBytes());
        mvc.perform(multipart("/api/simulations/indirect-01/jobs").file(file).param("mode", "EXPERIMENTAL").header("Host", "127.0.0.1:80"))
            .andExpect(status().isAccepted()).andExpect(jsonPath("id").value(id.toString())).andExpect(jsonPath("status").value("RECEIVED"));
        mvc.perform(multipart("/api/simulations/indirect-01/jobs").file(file).param("mode", "EXPERIMENTAL").param("system", "override").header("Host", "127.0.0.1:80"))
            .andExpect(status().isBadRequest());
        verify(service, times(1)).submit(eq(Mode.EXPERIMENTAL), any());
    }
    @Test void pollingAndReadOnlyArchiveDoNotInvokeModelAndOriginsRemainRestricted() throws Exception {
        var id = UUID.randomUUID(); when(service.job(id)).thenReturn(new Job(id, "RECEIVED", List.of(), null, null, null));
        when(service.archives()).thenReturn(List.of());
        mvc.perform(get("/api/simulations/indirect-01/jobs/" + id).header("Host", "127.0.0.1:80")).andExpect(status().isOk());
        mvc.perform(get("/api/simulations/indirect-01/archives").header("Host", "127.0.0.1:80")).andExpect(status().isOk()).andExpect(content().json("[]"));
        mvc.perform(get("/api/simulations/indirect-01/config").header("Host", "127.0.0.1:80").header("Origin", "https://example.com"))
            .andExpect(status().isForbidden());
        verify(service, never()).submit(any(), any());
    }
}

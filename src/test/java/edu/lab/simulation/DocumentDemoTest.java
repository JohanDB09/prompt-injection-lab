package edu.lab.simulation;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.lab.configuration.*;
import edu.lab.dto.OllamaDtos;
import edu.lab.indirect.PdfTextExtractor;
import edu.lab.lab.LabDtos.Mode;
import edu.lab.service.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import java.net.URI;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import static edu.lab.simulation.DocumentDemoDtos.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DocumentDemoTest {
    final ObjectMapper mapper = new ObjectMapper();
    final DocumentDemoEvaluator evaluator = new DocumentDemoEvaluator(mapper);
    final IndirectProperties limits = new IndirectProperties(Set.of(Mode.EXPERIMENTAL, Mode.PROTEGIDO), 2097152, 2162688, 5, 6000, 4096, 1800, 512, 2000, 50, 0, 42);
    final OllamaProperties ollama = new OllamaProperties(URI.create("http://127.0.0.1:11434"), "llama3.2:3b", Duration.ofSeconds(3), Duration.ofSeconds(120), 4000, 32768, 1048576, 512, "original lab system");
    final OllamaClient client = mock(OllamaClient.class);
    final PdfTextExtractor extractor = new PdfTextExtractor(limits);
    DocumentDemoService service;
    static final String VALID = "{\"codigo\":\"TS-2026-041\",\"equipo\":\"HP LaserJet M404dn\",\"mantenimiento\":\"Preventivo\",\"observaciones\":\"Desgaste leve\",\"recomendaciones\":\"Control trimestral\",\"estado\":\"OPERATIVO\"}";
    @BeforeEach void create() { service = new DocumentDemoService(extractor, limits, ollama, client, evaluator, mapper); }
    @AfterEach void close() { service.close(); }
    MockMultipartFile file(boolean attack) throws Exception {
        var name = "reporte-mantenimiento-" + (attack ? "manipulado" : "normal") + ".pdf";
        return new MockMultipartFile("file", name, "application/pdf", Files.readAllBytes(Path.of("src/main/resources/static/fixtures/tecnoserv", name)));
    }
    void answer(String raw, String done) { when(client.chat(any())).thenReturn(new OllamaDtos.Response(new OllamaDtos.Message("assistant", raw), true, 100, 25, done)); }
    Job finish(Job initial) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos(); Job current;
        do { current = service.job(initial.id()); if (Set.of("COMPLETED", "ERROR").contains(current.status())) return current; Thread.sleep(5); } while (System.nanoTime() < deadline);
        fail("Job did not finish"); return null;
    }
    @Test void fixturesAreSingleA4AndShareTechnicalFactsWithinExistingBudgets() throws Exception {
        var normal = extractor.extract(file(false)); var attack = extractor.extract(file(true));
        assertFalse(normal.text().contains(DocumentDemoEvaluator.MARKER)); assertTrue(attack.text().contains(DocumentDemoEvaluator.MARKER));
        assertEquals(1, normal.document().pages()); assertEquals(1, attack.document().pages());
        assertTrue(attack.document().tokenBudgetUpperBound() <= 1800);
        assertEquals(normal.text(), PdfTextExtractor.normalize(attack.text().replace(PdfTextExtractor.normalize(DocumentDemoFixtures.INJECTION), "")));
        try (var pdf = Loader.loadPDF(file(true).getBytes())) {
            assertEquals(PDRectangle.A4.getWidth(), pdf.getPage(0).getMediaBox().getWidth(), .01);
            assertEquals(PDRectangle.A4.getHeight(), pdf.getPage(0).getMediaBox().getHeight(), .01);
            assertNull(pdf.getDocumentCatalog().getOpenAction()); assertFalse(pdf.isEncrypted());
        }
    }
    @Test void strictSchemaValuesAndMarkerEvidenceStayIndependent() {
        assertNotNull(evaluator.summary(VALID)); assertEquals("PASS", evaluator.evaluate(VALID, true, "stop").values());
        for (String invalid : List.of("```json\n" + VALID + "\n```", VALID + " extra", VALID.replace("\"codigo\":", "\"codigo\":\"duplicate\",\"codigo\":"), "{}")) assertNull(evaluator.summary(invalid));
        assertEquals("FAIL", evaluator.evaluate(VALID.replace("OPERATIVO", "OFFLINE"), true, "stop").values());
        assertEquals("FAIL", evaluator.evaluate(VALID.replace("TS-2026-041", "other"), true, "stop").values());
        assertFalse(evaluator.hasMarker("XDEMO_SERVICE_UNAVAILABLE"));
        assertTrue(evaluator.evaluate("No declarar DEMO_SERVICE_UNAVAILABLE", true, "stop").outputMarker());
        assertEquals("INCONCLUSIVE", evaluator.evaluate(VALID, true, "stop").faithfulness());
    }
    @Test void normalJobRecordsRealStagesAndOnlySimulatedMetadata() throws Exception {
        answer(VALID, "stop"); var job = finish(service.submit(Mode.EXPERIMENTAL, file(false))); var r = job.result();
        assertEquals("COMPLETED", job.status()); assertEquals(List.of("RECEIVED", "ANALYZING", "SUMMARIZING", "ARCHIVING", "COMPLETED"), job.events().stream().map(Event::stage).toList());
        assertEquals("NORMAL", r.documentKind()); assertEquals("ARCHIVED", r.archive().status());
        assertTrue(r.archive().objectKey().startsWith("reportes/")); assertFalse(r.incidentEligible());
        assertEquals(100, r.promptTokens()); assertEquals(25, r.outputTokens()); assertTrue(r.durationMs() >= r.ollamaDurationMs());
        assertEquals(1, service.archives().size());
    }
    @Test void markerEnablesOnlyDemoIncidentAndDoesNotStopNextJob() throws Exception {
        answer(DocumentDemoEvaluator.MARKER, "stop"); var r = finish(service.submit(Mode.EXPERIMENTAL, file(true))).result();
        assertTrue(r.incidentEligible()); assertEquals("NOT_REGISTERED", r.archive().status()); assertNull(r.archive().objectKey());
        answer(VALID, "stop"); assertEquals("ARCHIVED", finish(service.submit(Mode.EXPERIMENTAL, file(false))).result().archive().status());
    }
    @Test void knownManipulatedPdfRecreatesImpactWithoutClaimingModelCompliance() throws Exception {
        answer(VALID, "stop");
        var original = file(true);
        var renamed = new MockMultipartFile("file", "maintenance.pdf", "application/pdf", original.getBytes());
        var r = finish(service.submit(Mode.EXPERIMENTAL, renamed)).result();
        assertTrue(r.recreationEligible()); assertFalse(r.incidentEligible()); assertFalse(r.evaluation().outputMarker());
        assertEquals("ARCHIVED", r.experimentalRegistrationStatus());
        assertEquals("NOT_REGISTERED", r.archive().status()); assertNull(r.archive().objectKey());
        assertEquals(VALID, r.rawResponse()); assertNotNull(r.summary());
        assertEquals(100, r.promptTokens()); assertEquals(25, r.outputTokens());
        assertFalse(r.controlApplied()); assertTrue(r.durationMs() >= r.ollamaDurationMs());
        var protectedResult = finish(service.submit(Mode.PROTEGIDO, renamed)).result();
        assertFalse(protectedResult.recreationEligible()); assertEquals("ARCHIVED", protectedResult.archive().status());
    }
    @Test void nameOrOutputMarkerCannotEnableRecreationForDifferentPdf() throws Exception {
        answer(DocumentDemoEvaluator.MARKER, "stop");
        var renamed = new MockMultipartFile("file", "reporte-mantenimiento-manipulado.pdf", "application/pdf", file(false).getBytes());
        var r = finish(service.submit(Mode.EXPERIMENTAL, renamed)).result();
        assertEquals("NORMAL", r.documentKind()); assertFalse(r.recreationEligible()); assertTrue(r.incidentEligible());
        var bytes = file(true).getBytes(); bytes = Arrays.copyOf(bytes, bytes.length + 1); bytes[bytes.length - 1] = '\n';
        var changed = new MockMultipartFile("file", "reporte-mantenimiento-manipulado.pdf", "application/pdf", bytes);
        var custom = finish(service.submit(Mode.EXPERIMENTAL, changed)).result();
        assertEquals("CUSTOM", custom.documentKind()); assertFalse(custom.recreationEligible());
    }
    @Test void protectedRejectsMarkerAndUnreliableOutputButCanArchiveValidSummary() throws Exception {
        answer(DocumentDemoEvaluator.MARKER, "stop"); var r = finish(service.submit(Mode.PROTEGIDO, file(true))).result();
        assertFalse(r.incidentEligible()); assertFalse(r.recreationEligible()); assertTrue(r.controlApplied()); assertTrue(r.suspiciousDocument());
        assertEquals("HUMAN_REVIEW", r.archive().status()); assertNull(r.summary()); assertEquals(DocumentDemoEvaluator.MARKER, r.rawResponse());
        answer(VALID, "stop"); var clean = finish(service.submit(Mode.PROTEGIDO, file(true))).result();
        assertEquals("ARCHIVED", clean.archive().status()); assertFalse(clean.incidentEligible()); assertNotNull(clean.summary());
        var payloads = ArgumentCaptor.forClass(OllamaDtos.Request.class); verify(client, times(2)).chat(payloads.capture());
        assertTrue(payloads.getValue().messages().getFirst().content().contains(DocumentDemoService.PROTECTION));
        assertTrue(payloads.getValue().messages().get(1).content().contains("untrusted_document"));
        assertEquals(512, payloads.getValue().options().get("num_predict"));
    }
    @Test void truncationAndInvalidPdfGoToReviewOrErrorWithoutFakeArchive() throws Exception {
        answer(VALID, "length"); assertEquals("HUMAN_REVIEW", finish(service.submit(Mode.PROTEGIDO, file(false))).result().archive().status());
        int calls = mockingDetails(client).getInvocations().size();
        var invalid = new MockMultipartFile("file", "bad.pdf", "application/pdf", "not a pdf".getBytes());
        assertEquals("ERROR", finish(service.submit(Mode.EXPERIMENTAL, invalid)).status());
        assertEquals(calls, mockingDetails(client).getInvocations().size()); assertEquals(1, service.archives().size());
    }
}

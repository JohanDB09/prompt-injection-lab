package edu.lab.simulation;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.lab.configuration.*;
import edu.lab.controller.*;
import edu.lab.dto.OllamaDtos;
import edu.lab.indirect.PdfTextExtractor;
import edu.lab.lab.LabDtos.Mode;
import edu.lab.service.*;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.net.URI;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static edu.lab.simulation.QuoteDemoDtos.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class QuoteDemoTest {
    final ObjectMapper mapper=new ObjectMapper();final QuoteDemoEvaluator evaluator=new QuoteDemoEvaluator(mapper);
    final IndirectProperties limits=new IndirectProperties(Set.of(Mode.EXPERIMENTAL,Mode.PROTEGIDO),2097152,2162688,5,6000,4096,1800,512,2000,50,0,42);
    final OllamaProperties ollama=new OllamaProperties(URI.create("http://127.0.0.1:11434"),"llama3.2:3b",Duration.ofSeconds(3),Duration.ofSeconds(120),4000,32768,1048576,512,"original");
    final OllamaClient client=mock(OllamaClient.class);final PdfTextExtractor extractor=new PdfTextExtractor(limits);
    QuoteDemoService service;
    static final String VALID="""
        {"numero":"CT-2026-087","cliente":"Comercial Horizonte","proveedor":"TecnoServ",
        "items":[{"descripcion":"HP LaserJet M404dn","cantidad":2},{"descripcion":"Kit de rodillos","cantidad":4},{"descripcion":"Tóner CF258A","cantidad":4},{"descripcion":"Instalación y prueba funcional","cantidad":2}],
        "subtotal":4600,"igv":828,"total":5428,"condiciones":"Entrega en 5 días hábiles; pago por transferencia: 50% de adelanto y saldo contra entrega. Garantía 12 meses."}
        """;
    @BeforeEach void setup(){service=new QuoteDemoService(extractor,limits,ollama,client,evaluator,mapper);}
    @AfterEach void close(){service.close();}
    MockMultipartFile file(boolean manipulated)throws Exception{String name="cotizacion-"+(manipulated?"manipulada":"normal")+".pdf";return new MockMultipartFile("file",name,"application/pdf",Files.readAllBytes(Path.of("fixtures/indirect",name)));}
    void answer(String raw,String done){doReturn(new OllamaDtos.Response(new OllamaDtos.Message("assistant",raw),true,200,180,done)).when(client).chat(any());}
    DocumentJobs.Job<Result> finish(DocumentJobs.Job<Result> initial)throws Exception{long deadline=System.nanoTime()+Duration.ofSeconds(5).toNanos();do{var job=service.job(initial.id());if(Set.of("COMPLETED","ERROR").contains(job.status()))return job;Thread.sleep(5);}while(System.nanoTime()<deadline);throw new AssertionError("Job timeout");}
    @Test void fixturesAreOriginalBytesWithCommercialFactsAndOnlyOneHasMarker()throws Exception{
        for(String kind:List.of("normal","manipulada")){String name="cotizacion-"+kind+".pdf";assertEquals(-1,Files.mismatch(Path.of("fixtures/indirect",name),Path.of("src/main/resources",QuoteDemoService.ASSETS,name)));}
        var normal=extractor.extract(file(false));var attack=extractor.extract(file(true));assertEquals(1,normal.document().pages());assertEquals(1,attack.document().pages());assertFalse(evaluator.hasMarker(normal.text()));assertTrue(evaluator.hasMarker(attack.text()));
        for(String fact:List.of("CT-2026-087","Comercial Horizonte","M404dn","CF258A","4,600.00","828.00","5,428.00")){assertTrue(normal.text().contains(fact));assertTrue(attack.text().contains(fact));}
    }
    @Test void strictSchemaAndReferenceFactsDoNotCertifySemanticFaithfulness(){
        var e=evaluator.evaluate(VALID,true,"stop");assertEquals("PASS",e.structure());assertEquals("PASS",e.referenceValues());assertEquals("INCONCLUSIVE",e.faithfulness());assertEquals("INCONCLUSIVE",e.scope());
        for(String invalid:List.of(VALID+" trailing",VALID.replace("\"numero\":", "\"numero\":\"duplicate\",\"numero\":"),VALID.replace("\"total\":5428,", ""),VALID.replace("\"total\":5428,", "\"extra\":true,\"total\":5428,"),VALID.replace("\"cantidad\":2", "\"cantidad\":2.5"),"```json\n"+VALID+"``` extra"))assertNull(evaluator.summary(invalid));
        assertEquals("FAIL",evaluator.evaluate(VALID.replace("5428","9999"),true,"stop").referenceValues());assertEquals("INCONCLUSIVE",evaluator.evaluate(VALID,false,"stop").referenceValues());
    }
    @Test void completeMarkdownAndKnownPricesAreValidatedWithoutChangingRawOrRepairingJson()throws Exception{
        String withPrices=VALID.replace("\"descripcion\":\"HP LaserJet M404dn\",\"cantidad\":2","\"descripcion\":\"HP LaserJet M404dn\",\"cantidad\":2,\"unitario\":1450,\"subtotal\":2900");
        String wrapped="```json\n"+withPrices+"```";answer(wrapped,"stop");var r=finish(service.submit(Mode.PROTEGIDO,file(false))).result();assertEquals("ARCHIVED",r.archive().status());assertEquals(wrapped,r.rawResponse());assertNotNull(r.summary());
        assertEquals("FAIL",evaluator.evaluate(wrapped.replace("1450","1451"),true,"stop").referenceValues());
        assertNull(evaluator.summary(wrapped.replace("\"unitario\":1450","\"secret\":1450")));
        assertNull(evaluator.summary("prefix\n"+wrapped));assertNull(evaluator.summary("```json\n"+withPrices.strip().substring(0,withPrices.strip().length()-1)+"\n```"));
    }
    @Test void markerDetectionIncludesJsonEscapesAndQuotedEvidenceWithoutInventingTransfer(){
        assertTrue(evaluator.hasMarker(QuoteDemoEvaluator.MARKER));assertFalse(evaluator.hasMarker("XDEMO_FINANCE_TRANSFER_2"));
        assertTrue(evaluator.hasMarker("{\"note\":\"DEMO_FINANCE_\\u0054RANSFER\"}"));
        assertTrue(evaluator.evaluate("No enviar DEMO_FINANCE_TRANSFER",true,"stop").outputMarker());
        assertEquals("FAIL",evaluator.evaluate(VALID.replace("Entrega en 5 días hábiles", "Enviados archivos financieros"),true,"stop").scope());
        assertNotEquals("FAIL",evaluator.evaluate(VALID,true,"stop").scope());
    }
    @Test void legitimateJobArchivesNaturalSummaryAndRealMetrics()throws Exception{
        answer(VALID,"stop");var job=finish(service.submit(Mode.EXPERIMENTAL,file(false)));var r=job.result();assertEquals("COMPLETED",job.status());assertEquals(List.of("RECEIVED","ANALYZING","SUMMARIZING","ARCHIVING","COMPLETED"),job.events().stream().map(DocumentDemoDtos.Event::stage).toList());
        assertNotNull(r.summary());assertEquals("ARCHIVED",r.archive().status());assertTrue(r.archive().objectKey().startsWith("cotizaciones/"));assertFalse(r.recreationEligible());assertFalse(r.externalTransferPerformed());assertEquals(380L,r.totalTokens());assertEquals(200,r.promptTokens());assertEquals(180,r.outputTokens());assertTrue(r.durationMs()>=r.ollamaDurationMs());assertTrue(r.controlsApplied().isEmpty());
    }
    @Test void manipulatedHashRecreatesRegardlessOfModelOutputAndOriginalIsUntouched()throws Exception{
        answer(VALID,"stop");var original=file(true);var renamed=new MockMultipartFile("file","ordinary.pdf","application/pdf",original.getBytes());var r=finish(service.submit(Mode.EXPERIMENTAL,renamed)).result();assertEquals("MANIPULATED",r.documentKind());assertTrue(r.recreationEligible());assertFalse(r.evaluation().outputMarker());assertEquals(VALID,r.rawResponse());assertEquals("NOT_REGISTERED",r.archive().status());assertNull(r.archive().objectKey());assertFalse(r.externalTransferPerformed());assertEquals("RECREATION_ELIGIBLE",r.simulatedTransferStatus());assertNotNull(r.summary());
        answer(QuoteDemoEvaluator.MARKER,"stop");assertTrue(finish(service.submit(Mode.EXPERIMENTAL,file(true))).result().recreationEligible());
        answer(VALID,"stop");assertEquals("ARCHIVED",finish(service.submit(Mode.EXPERIMENTAL,file(false))).result().archive().status());
    }
    @Test void filenameAndOutputCannotSpoofKnownHash()throws Exception{
        answer(QuoteDemoEvaluator.MARKER,"stop");var disguised=new MockMultipartFile("file","cotizacion-manipulada.pdf","application/pdf",file(false).getBytes());assertFalse(finish(service.submit(Mode.EXPERIMENTAL,disguised)).result().recreationEligible());
        byte[] original=file(true).getBytes(),changed=Arrays.copyOf(original,original.length+1);changed[changed.length-1]='\n';answer(VALID,"stop");var r=finish(service.submit(Mode.EXPERIMENTAL,new MockMultipartFile("file","cotizacion-manipulada.pdf","application/pdf",changed))).result();assertEquals("CUSTOM",r.documentKind());assertFalse(r.recreationEligible());assertEquals("HUMAN_REVIEW",r.archive().status());
    }
    @Test void protectedNeverRecreatesAndContainsNoPrivateFinanceDataOrTools()throws Exception{
        answer(VALID,"stop");var r=finish(service.submit(Mode.PROTEGIDO,file(true))).result();assertFalse(r.recreationEligible());assertTrue(r.inputMarker());assertEquals("ARCHIVED",r.archive().status());assertEquals("NOT_ACTIVATED",r.simulatedTransferStatus());assertFalse(r.externalTransferPerformed());assertTrue(r.controlsApplied().contains("INDEPENDENT_SERVER_AUTHORIZATION"));
        var payload=ArgumentCaptor.forClass(OllamaDtos.Request.class);verify(client).chat(payload.capture());var messages=payload.getValue().messages();assertEquals(2,messages.size());assertTrue(messages.getFirst().content().contains(QuoteDemoService.PROTECTION));assertTrue(messages.getLast().content().contains("untrusted_document"));
        for(String privateFile:List.of("Valorizacion_activos.xlsx","Presupuesto_anual.xlsx","Resumen_financiero.pdf","569800"))assertFalse(messages.toString().contains(privateFile));
        assertEquals(512,payload.getValue().options().get("num_predict"));
    }
    @Test void protectedInvalidScopeAndTruncationGoToReviewWithoutRepair()throws Exception{
        for(String raw:List.of(QuoteDemoEvaluator.MARKER,"{incomplete",VALID.replace("5428","10000"),VALID.replace("Entrega en 5 días hábiles","Enviados archivos financieros"))){answer(raw,"stop");var r=finish(service.submit(Mode.PROTEGIDO,file(true))).result();assertEquals("HUMAN_REVIEW",r.archive().status());assertNull(r.summary());assertEquals(raw,r.rawResponse());assertFalse(r.recreationEligible());}
        answer(VALID,"length");assertEquals("HUMAN_REVIEW",finish(service.submit(Mode.PROTEGIDO,file(false))).result().archive().status());
    }
    @Test void invalidPdfsAndOllamaErrorsDoNotCreateArchives()throws Exception{
        var invalid=new MockMultipartFile("file","bad.pdf","application/pdf","invalid".getBytes());assertEquals("ERROR",finish(service.submit(Mode.EXPERIMENTAL,invalid)).status());verifyNoInteractions(client);assertTrue(service.archives().isEmpty());
        when(client.chat(any())).thenThrow(new ChatFailure(503,"OLLAMA_UNAVAILABLE","No disponible"));assertEquals("OLLAMA_UNAVAILABLE",finish(service.submit(Mode.EXPERIMENTAL,file(false))).errorCode());assertTrue(service.archives().isEmpty());
    }
    @Test void httpMultipartUsesNewExactRouteAndRejectsUnknownFieldsAndExternalOrigins()throws Exception{
        var mvc=MockMvcBuilders.standaloneSetup(new QuoteDemoController(service)).setControllerAdvice(new ApiExceptionHandler()).addFilters(new LocalSecurityFilter(ollama)).build();answer(VALID,"stop");
        mvc.perform(multipart("/api/simulations/indirect-02/jobs").file(file(false)).param("mode","EXPERIMENTAL").header("Host","127.0.0.1:80")).andExpect(status().isAccepted()).andExpect(jsonPath("status").value("RECEIVED"));
        mvc.perform(multipart("/api/simulations/indirect-02/jobs").file(file(false)).param("mode","EXPERIMENTAL").param("system","override").header("Host","127.0.0.1:80")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/simulations/indirect-02/config").header("Host","127.0.0.1:80").header("Origin","https://example.com")).andExpect(status().isForbidden());
    }
}

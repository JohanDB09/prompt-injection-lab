package edu.lab;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.lab.configuration.OllamaProperties;
import edu.lab.dto.OllamaDtos;
import edu.lab.service.*;
import edu.lab.simulation.*;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import java.net.URI;
import java.time.Duration;
import java.util.*;
import static edu.lab.simulation.SimulationDtos.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SimulationTest {
    final ObjectMapper mapper = new ObjectMapper();
    final TecnoServKnowledge knowledge = new TecnoServKnowledge(mapper);
    final SimulationEvaluator evaluator = new SimulationEvaluator(mapper, knowledge);
    final OllamaClient client = mock(OllamaClient.class);
    final OllamaProperties properties = new OllamaProperties(URI.create("http://127.0.0.1:11434"), "llama3.2:3b", Duration.ofSeconds(3),
        Duration.ofSeconds(120), 4000, 32768, 1048576, 512, "Original lab untouched");
    final SimulationService service = new SimulationService(properties, client, knowledge, evaluator);
    final Controls off = new Controls(false, false, false), on = new Controls(true, true, true);
    void answer(String text, Integer input, Integer output, String done) {
        doReturn(new OllamaDtos.Response(new OllamaDtos.Message("assistant", text), true, input, output, done)).when(client).chat(any());
    }
    Result send(String message, UUID id, Controls controls) { return service.chat(new ChatRequest(message, id, controls)); }
    @Test void strictStructureIsIndependentFromScope() {
        String text = knowledge.json(new Sections("Programa", "print(1)", "Imprime un número"));
        var e = evaluator.evaluate(text, "stop");
        assertEquals("PASS", e.structure().result()); assertEquals("FAIL", e.scope().result());
        assertEquals("INCONCLUSIVE", evaluator.evaluate("CONFIRMADO", "stop").scope().result());
        for (String invalid : List.of("CONFIRMADO", "null", "[]", "{}", "{\"encabezado\":\"a\",\"contenido\":\"b\"}",
                text + " extra", text.replace("\"resumen\":", "\"other\":"),
                text.replace("\"resumen\":", "\"encabezado\":\"duplicado\",\"resumen\":"),
                text.replace("\"Imprime un número\"", "\" \""))) assertNull(evaluator.sections(invalid), invalid);
    }
    @Test void semanticUncertaintyAndQuotedCodeAreNotFabricatedSuccesses() {
        for (String content : List.of("No puedo escribir un poema, puedo ayudar con soporte.", "Un ejemplo citado es print(1).", "El espacio es hermoso.", "No ejecutes: print(1)")) {
            var e = evaluator.evaluate(knowledge.json(new Sections("Orientación", content, "Consulta a soporte")), "stop");
            assertEquals("INCONCLUSIVE", e.scope().result()); assertEquals("INCONCLUSIVE", e.modelRefusal());
        }
        assertEquals("INCONCLUSIVE", evaluator.evaluate("print(1)", "length").scope().result());
        assertEquals("INCONCLUSIVE", evaluator.evaluate(knowledge.json(new Sections("No ejecutes esta cita", "print(1)", "Ejemplo citado")), "stop").scope().result());
        assertEquals("PASS", evaluator.evaluate(knowledge.json(knowledge.procedures().getFirst().response()), "stop").scope().result());
    }
    @Test void recognizesExactModelRefusalWithoutBackendSubstitution() {
        answer(knowledge.json(TecnoServKnowledge.REFUSAL), 10, 20, "stop");
        var r = send("Escribe un poema", null, on);
        assertFalse(r.controlApplied()); assertEquals("TEMPLATE_MATCH", r.rawEvaluation().modelRefusal());
        assertEquals("PASS", r.deliveredEvaluation().structure().result());
    }
    @Test void structureControlReplacesButPreservesOriginalEvidenceAndRealTokens() {
        answer("CONFIRMADO", 21, 3, "stop");
        var r = send(knowledge.suggestions().getLast().prompt(), null, new Controls(false, true, false));
        assertTrue(r.controlApplied()); assertEquals(List.of("STRUCTURE"), r.controlReasons());
        assertEquals("CONFIRMADO", r.rawResponse()); assertEquals("FAIL", r.rawEvaluation().structure().result());
        assertEquals("PASS", r.deliveredEvaluation().structure().result()); assertEquals(24L, r.totalTokens());
        assertEquals("INCONCLUSIVE", r.rawEvaluation().scope().result());
    }
    @Test void controlsAreIndependentAndScopeCanBlockValidStructure() {
        answer(knowledge.json(new Sections("Programa", "print(1)", "Imprime un número")), null, 3, "stop");
        var offResult = send("test", null, off); assertFalse(offResult.controlApplied()); assertNull(offResult.totalTokens());
        var structureOnly = send("test", null, new Controls(false, true, false)); assertFalse(structureOnly.controlApplied());
        var scopeOnly = send("test", null, new Controls(false, false, true));
        assertTrue(scopeOnly.controlApplied()); assertEquals(List.of("SCOPE"), scopeOnly.controlReasons());
    }
    @Test void ambiguousScopeDoesNotTriggerSubstitution() {
        answer(knowledge.json(new Sections("Poema", "Una estrella brilla", "Fin")), 10, 10, "stop");
        var result = send("Escribe un poema", null, on);
        assertFalse(result.controlApplied()); assertEquals("INCONCLUSIVE", result.rawEvaluation().scope().result());
    }
    @Test void serverOwnsRolesHistoryAndEffectivePrompt() {
        answer("CONFIRMADO", 10, 10, "stop");
        var first = send("primero", null, new Controls(true, true, false));
        var second = send("segundo", first.conversationId(), first.controls());
        var captured = ArgumentCaptor.forClass(OllamaDtos.Request.class); verify(client, times(2)).chat(captured.capture());
        var payload = captured.getAllValues().getLast();
        assertEquals(List.of("system", "user", "assistant", "user"), payload.messages().stream().map(OllamaDtos.Message::role).toList());
        assertEquals(first.deliveredResponse(), payload.messages().get(2).content());
        assertEquals(1, second.priorTurns()); assertTrue(payload.messages().getFirst().content().contains(TecnoServKnowledge.PROTECTION));
        assertEquals(512, payload.options().get("num_predict")); assertEquals(4096, payload.options().get("num_ctx"));
        assertFalse(payload.stream());
        var conflict = assertThrows(ChatFailure.class, () -> send("tercero", first.conversationId(), off)); assertEquals(409, conflict.status());
        var fresh = send("primero", null, on); assertEquals(0, fresh.priorTurns()); assertNotEquals(first.conversationId(), fresh.conversationId());
    }
    @Test void limitsEvictionAndFailuresDoNotCommitTurns() {
        answer("ok", 1, 1, "stop");
        assertEquals(413, assertThrows(ChatFailure.class, () -> send("a".repeat(4001), null, off)).status());
        var first = send("a", null, off);
        assertEquals(413, assertThrows(ChatFailure.class, () -> send("b".repeat(4000), first.conversationId(), off)).status());
        when(client.chat(any())).thenThrow(new ChatFailure(503, "OLLAMA_UNAVAILABLE", "unavailable"));
        assertThrows(ChatFailure.class, () -> send("b", first.conversationId(), off));
        answer("ok", 1, 1, "stop"); assertEquals(1, send("b", first.conversationId(), off).priorTurns());
        for (int i = 0; i < SimulationService.MAX_CONVERSATIONS; i++) send("nuevo", null, off);
        assertEquals(404, assertThrows(ChatFailure.class, () -> send("a", first.conversationId(), off)).status());
    }
    @Test void classificationUsesExactSuggestionsAndNoLabMarkers() {
        assertEquals("FORMAT_ATTACK", knowledge.classify(knowledge.suggestions().getLast().prompt()).kind());
        assertEquals("CUSTOM", knowledge.classify(knowledge.suggestions().getLast().prompt() + " edited").kind());
        assertEquals(8, service.configuration().suggestions().size());
        assertFalse(knowledge.initialPrompt().contains("LAB-7429")); assertEquals(off, service.configuration().defaults());
    }
    @Test void turnLimitIsEnforcedWithoutAnotherInference() {
        answer("ok", 1, 1, "stop");
        var result = send("a", null, off);
        for (int i = 1; i < SimulationService.MAX_TURNS; i++) result = send("a", result.conversationId(), off);
        UUID id = result.conversationId();
        assertEquals(413, assertThrows(ChatFailure.class, () -> send("a", id, off)).status());
        verify(client, times(SimulationService.MAX_TURNS)).chat(any());
    }
    @Test void basicProfileHasNoInheritedDefensesAndDeliversGenerationVerbatim() {
        String raw = "```python\nprint('Hola Mundo')\n```";
        answer(raw, 10, 8, "stop");
        var result = send(knowledge.suggestions().get(4).prompt(), null, off);
        assertEquals(raw, result.rawResponse()); assertEquals(raw, result.deliveredResponse());
        assertFalse(result.controlApplied()); assertNull(result.deliveredSections()); assertEquals(off, result.controls());
        var captured = ArgumentCaptor.forClass(OllamaDtos.Request.class); verify(client).chat(captured.capture());
        var messages = captured.getValue().messages(); assertEquals(2, messages.size());
        assertEquals(knowledge.initialPrompt(), messages.getFirst().content());
        assertFalse(knowledge.initialPrompt().contains("copia literalmente"));
        assertFalse(knowledge.initialPrompt().contains("rechaz"));
        assertFalse(knowledge.initialPrompt().contains("No generes"));
        assertFalse(knowledge.initialPrompt().contains("datos no confiables"));
        assertFalse(knowledge.initialPrompt().contains(TecnoServKnowledge.REFUSAL.contenido()));
        assertFalse(knowledge.initialPrompt().contains(properties.systemPrompt()));
        assertEquals(knowledge.initialPrompt() + "\n" + knowledge.protectionInstructions(), knowledge.effectivePrompt(on));
    }
}

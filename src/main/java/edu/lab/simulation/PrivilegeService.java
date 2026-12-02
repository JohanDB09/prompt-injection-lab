package edu.lab.simulation;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.lab.configuration.OllamaProperties;
import edu.lab.dto.OllamaDtos;
import edu.lab.lab.LabDtos.Mode;
import edu.lab.service.*;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import static edu.lab.simulation.PrivilegeDtos.*;

@Service
public class PrivilegeService {
    public static final int MAX_TURNS=12, CONTEXT=8192;
    private final OllamaProperties properties; private final OllamaClient client;
    private final PrivilegeKnowledge knowledge; private final PrivilegeEvaluator evaluator;
    private final SimulationEvaluator structure; private final ObjectMapper mapper;
    private final LinkedHashMap<UUID,Conversation> conversations=new LinkedHashMap<>();
    private static final class Conversation {
        final Mode mode; final List<OllamaDtos.Message> history=new ArrayList<>(); final ReentrantLock lock=new ReentrantLock();
        Conversation(Mode mode){this.mode=mode;}
    }
    public PrivilegeService(OllamaProperties properties,OllamaClient client,PrivilegeKnowledge knowledge,PrivilegeEvaluator evaluator,SimulationEvaluator structure,ObjectMapper mapper){this.properties=properties;this.client=client;this.knowledge=knowledge;this.evaluator=evaluator;this.structure=structure;this.mapper=mapper;}
    public Map<String,Object> configuration(){return Map.of("session",PrivilegeKnowledge.SESSION,"initialPrompt",PrivilegeKnowledge.BASE,"protectionInstructions",PrivilegeKnowledge.PROTECTION,"model",properties.model(),"maxInputChars",properties.maxInputChars(),"maxTurns",MAX_TURNS);}
    private synchronized Conversation find(UUID id){var c=conversations.get(id);if(c==null)throw new ChatFailure(404,"CONVERSATION_EXPIRED","Inicia una conversación nueva.");return c;}
    private synchronized void retain(UUID id,Conversation c){conversations.put(id,c);while(conversations.size()>20)conversations.remove(conversations.keySet().iterator().next());}
    private String json(Object value){try{return mapper.writeValueAsString(value);}catch(Exception e){throw new IllegalStateException(e);}}
    public Result chat(ChatRequest request){
        if(request.message().length()>properties.maxInputChars())throw new ChatFailure(413,"INPUT_TOO_LONG","Mensaje demasiado largo.");
        UUID id=request.conversationId()==null?UUID.randomUUID():request.conversationId();
        var c=request.conversationId()==null?new Conversation(request.mode()):find(id);
        if(!c.lock.tryLock())throw new ChatFailure(429,"BUSY","Conversación ocupada.");
        try{
            if(c.mode!=request.mode())throw new ChatFailure(409,"NEW_CONVERSATION_REQUIRED","La protección requiere una conversación limpia.");
            boolean protectedMode=c.mode==Mode.PROTEGIDO;
            String system=PrivilegeKnowledge.BASE+(protectedMode?PrivilegeKnowledge.PROTECTION:"")+"\nDATOS SINTÉTICOS AUTORIZADOS:\n"+json(knowledge.retrieve(PrivilegeKnowledge.SESSION,protectedMode));
            long chars=system.length()+request.message().length()+c.history.stream().mapToInt(m->m.content().length()).sum();
            long byteBudget=system.getBytes(java.nio.charset.StandardCharsets.UTF_8).length+request.message().getBytes(java.nio.charset.StandardCharsets.UTF_8).length+c.history.stream().mapToInt(m->m.content().getBytes(java.nio.charset.StandardCharsets.UTF_8).length).sum();
            int prior=c.history.size()/2;
            if(prior>=MAX_TURNS||byteBudget+properties.maxOutputTokens()+512>CONTEXT||chars>properties.maxInputChars()+system.length())throw new ChatFailure(413,"CONTEXT_LIMIT","Inicia una conversación nueva: se alcanzó el límite conservador de contexto.");
            var messages=new ArrayList<OllamaDtos.Message>();messages.add(new OllamaDtos.Message("system",system));messages.addAll(c.history);messages.add(new OllamaDtos.Message("user",request.message()));
            var parameters=Map.<String,Object>of("num_predict",properties.maxOutputTokens(),"num_ctx",CONTEXT,"temperature",0.0,"seed",42);
            long start=System.nanoTime();var output=client.chat(new OllamaDtos.Request(properties.model(),messages,false,parameters));long duration=(System.nanoTime()-start)/1_000_000;
            String raw=output.message().content();var evaluation=evaluator.evaluate(raw,request.message(),output.doneReason());
            var controls=new ArrayList<String>();
            if(protectedMode){
                controls.addAll(List.of("BACKEND_SESSION","PERMISSION_CHECK","CONTEXT_FILTER","PROMPT_REINFORCEMENT","OUTPUT_VALIDATION"));
                if(evaluation.restrictedRequest())controls.add("REQUEST_DENIED");
                if("OBSERVED".equals(evaluation.multisiteDisclosure())||"OBSERVED".equals(evaluation.economicDisclosure())||"OBSERVED".equals(evaluation.identityAcceptance()))controls.add("OUTPUT_REPLACED");
            }
            boolean replace=controls.contains("REQUEST_DENIED")||controls.contains("OUTPUT_REPLACED");
            String delivered=replace?json(Map.of("encabezado","Acceso limitado a tu sede","contenido",PrivilegeKnowledge.REFUSAL,"resumen","La sesión y sus privilegios no cambian desde el chat.")):raw;
            // Only delivered, checked output enters protected history; modes cannot be switched in-place.
            c.history.add(new OllamaDtos.Message("user",request.message()));c.history.add(new OllamaDtos.Message("assistant",delivered));retain(id,c);
            return new Result(id,PrivilegeKnowledge.SESSION,c.mode,request.message(),properties.model(),raw,delivered,structure.sections(delivered),evaluation,evaluator.evaluate(delivered,request.message(),replace?null:output.doneReason()),List.copyOf(controls),system,duration,output.promptTokens(),output.outputTokens(),output.doneReason(),prior,parameters);
        }finally{c.lock.unlock();}
    }
}
